"""RabbitMQ 평가·성장 요청 consumer와 결과 발행.

Backend가 발행한 evaluation.request / growth.request 메시지를 처리하고,
결과를 evaluation.result / growth.result로 되돌려 보낸다. 큐·교환기
토폴로지는 Backend의 EvaluationMessagingConfiguration과 인자까지 동일하게
선언해야 한다(불일치 시 PRECONDITION_FAILED로 채널이 닫힌다).
"""

from __future__ import annotations

import asyncio
import json
import logging
from datetime import datetime, timezone
from typing import Any, Awaitable, Callable

import aio_pika
from prometheus_client import Counter, Histogram
from pydantic import ValidationError

from app.core.config import Settings
from app.errors import EvaluationExecutionError
from app.schemas.evaluation import EvaluationRequest
from app.schemas.growth import GrowthEvaluationRequest
from app.services.growth_feedback import GrowthFeedbackService
from app.services.individual_evaluation import IndividualEvaluationService
from app.services.individual_result import IndividualResultError
from app.services.jobs import execute_evaluation
from app.services.team_evaluation import TeamEvaluationService


logger = logging.getLogger(__name__)

EVALUATION_EXCHANGE = "malhaebom.evaluation"
EVALUATION_DLX = "malhaebom.evaluation.dlx"
EVALUATION_REQUEST_QUEUE = "evaluation.request.q"
GROWTH_REQUEST_QUEUE = "growth.request.q"
EVALUATION_RESULT_ROUTING_KEY = "evaluation.result"
GROWTH_RESULT_ROUTING_KEY = "growth.result"

# (queue 이름, routing key). consumer는 요청 큐만 소비하지만 결과 큐도
# 같은 토폴로지로 선언해 어느 쪽이 먼저 떠도 동일한 큐가 만들어지게 한다.
_QUEUE_BINDINGS = (
    ("evaluation.request.q", "evaluation.request"),
    ("evaluation.result.q", "evaluation.result"),
    ("growth.request.q", "growth.request"),
    ("growth.result.q", "growth.result"),
)

_RECONNECT_DELAY_SECONDS = 5.0

MQ_QUEUE_WAIT_SECONDS = Histogram(
    "mq_queue_wait_seconds",
    "요청 발행부터 consumer 수신까지 큐에서 대기한 시간",
    labelnames=("queue",),
    buckets=(0.05, 0.1, 0.5, 1.0, 5.0, 15.0, 60.0, 300.0),
)
MQ_JOBS_TOTAL = Counter(
    "mq_jobs_total",
    "MQ로 처리한 평가·성장 작업 수",
    labelnames=("queue", "outcome"),
)


def _parse_requested_at(value: object) -> datetime | None:
    if not isinstance(value, str):
        return None
    try:
        parsed = datetime.fromisoformat(value)
    except ValueError:
        return None
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return parsed


def _observe_queue_wait(queue: str, requested_at: object) -> None:
    parsed = _parse_requested_at(requested_at)
    if parsed is None:
        return
    wait_seconds = (datetime.now(timezone.utc) - parsed).total_seconds()
    if wait_seconds >= 0:
        MQ_QUEUE_WAIT_SECONDS.labels(queue=queue).observe(wait_seconds)


async def build_evaluation_result(
    body: dict[str, Any],
    team_service: TeamEvaluationService,
    individual_service: IndividualEvaluationService,
) -> dict[str, Any]:
    """평가 요청 메시지를 처리해 결과 메시지 body를 만든다.

    분류 가능한 평가 실패는 FAILED 결과로 변환해 Backend가 실패를
    기록하게 하고, 예상하지 못한 오류만 호출자에게 전파한다.
    """

    result_body: dict[str, Any] = {
        "debateRoomId": body.get("debateRoomId"),
        "requestedAt": body.get("requestedAt"),
        "status": "FAILED",
        "failureCode": None,
        "result": None,
    }
    try:
        payload = EvaluationRequest.model_validate(body["payload"])
    except (KeyError, ValidationError):
        logger.warning("evaluation request payload is invalid")
        result_body["failureCode"] = "INVALID_EVALUATION_REQUEST"
        return result_body

    try:
        result = await execute_evaluation(
            payload,
            team_service,
            individual_service,
        )
    except EvaluationExecutionError as exc:
        logger.warning(
            "evaluation job failed debate_room_id=%s code=%s "
            "last_error_code=%s",
            payload.debate_room_id,
            exc.code,
            getattr(exc, "last_error_code", None),
        )
        result_body["failureCode"] = exc.code
        return result_body
    except IndividualResultError:
        logger.warning(
            "evaluation result assembly failed debate_room_id=%s",
            payload.debate_room_id,
        )
        result_body["failureCode"] = "EVALUATION_VALIDATION_FAILED"
        return result_body

    result_body["status"] = "COMPLETED"
    result_body["result"] = result.model_dump(mode="json")
    return result_body


async def build_growth_result(
    body: dict[str, Any],
    growth_service: GrowthFeedbackService,
) -> dict[str, Any]:
    """성장 리포트 요청 메시지를 처리해 결과 메시지 body를 만든다."""

    result_body: dict[str, Any] = {
        "userId": body.get("userId"),
        "requestedAt": body.get("requestedAt"),
        "status": "FAILED",
        "failureCode": None,
        "result": None,
    }
    try:
        payload = GrowthEvaluationRequest.model_validate(body["payload"])
    except (KeyError, ValidationError):
        logger.warning("growth request payload is invalid")
        result_body["failureCode"] = "INVALID_GROWTH_REQUEST"
        return result_body

    try:
        result = await growth_service.generate(payload)
    except EvaluationExecutionError as exc:
        logger.warning(
            "growth job failed user_id=%s code=%s last_error_code=%s",
            payload.user_id,
            exc.code,
            getattr(exc, "last_error_code", None),
        )
        result_body["failureCode"] = exc.code
        return result_body

    result_body["status"] = "COMPLETED"
    result_body["result"] = result.model_dump(mode="json")
    return result_body


class EvaluationQueueConsumer:
    """MQ에서 평가·성장 요청을 받아 처리하고 결과를 발행한다."""

    def __init__(
        self,
        settings: Settings,
        *,
        team_service: TeamEvaluationService,
        individual_service: IndividualEvaluationService,
        growth_service: GrowthFeedbackService,
    ) -> None:
        self._settings = settings
        self._team_service = team_service
        self._individual_service = individual_service
        self._growth_service = growth_service
        self._task: asyncio.Task[None] | None = None
        self._exchange: aio_pika.abc.AbstractExchange | None = None
        self._closed = False

    def start(self) -> None:
        """broker 연결과 소비를 background task로 시작한다."""

        self._task = asyncio.create_task(self._run_forever())

    async def close(self) -> None:
        self._closed = True
        if self._task is not None:
            self._task.cancel()
            try:
                await self._task
            except asyncio.CancelledError:
                pass
            except Exception:  # noqa: BLE001 - 종료 경로는 조용히 정리한다.
                pass
            self._task = None

    async def _run_forever(self) -> None:
        # broker가 늦게 뜨거나 일시적으로 죽어도 앱은 유지하고 재시도한다.
        while not self._closed:
            try:
                await self._consume()
            except asyncio.CancelledError:
                raise
            except Exception as exc:  # noqa: BLE001 - 연결 오류는 재시도한다.
                logger.warning(
                    "MQ consumer connection failed error_type=%s; "
                    "retrying in %.0fs",
                    type(exc).__name__,
                    _RECONNECT_DELAY_SECONDS,
                )
                await asyncio.sleep(_RECONNECT_DELAY_SECONDS)

    async def _consume(self) -> None:
        connection = await aio_pika.connect_robust(self._settings.rabbitmq_url)
        async with connection:
            channel = await connection.channel()
            # 평가 한 건이 수십 초짜리 LLM 작업이므로 한 번에 하나만 받는다.
            await channel.set_qos(prefetch_count=1)

            exchange = await channel.declare_exchange(
                EVALUATION_EXCHANGE,
                aio_pika.ExchangeType.DIRECT,
                durable=True,
            )
            dlx = await channel.declare_exchange(
                EVALUATION_DLX,
                aio_pika.ExchangeType.DIRECT,
                durable=True,
            )
            queues: dict[str, aio_pika.abc.AbstractQueue] = {}
            for queue_name, routing_key in _QUEUE_BINDINGS:
                dlq = await channel.declare_queue(
                    f"{routing_key}.dlq",
                    durable=True,
                )
                await dlq.bind(dlx, routing_key)
                queue = await channel.declare_queue(
                    queue_name,
                    durable=True,
                    arguments={
                        "x-dead-letter-exchange": EVALUATION_DLX,
                        "x-dead-letter-routing-key": routing_key,
                    },
                )
                await queue.bind(exchange, routing_key)
                queues[queue_name] = queue

            self._exchange = exchange
            await queues[EVALUATION_REQUEST_QUEUE].consume(self._on_evaluation)
            await queues[GROWTH_REQUEST_QUEUE].consume(self._on_growth)
            logger.info("MQ consumer started")
            # robust connection이 재연결을 처리하는 동안 소비를 유지한다.
            await asyncio.Future()

    async def _on_evaluation(
        self,
        message: aio_pika.abc.AbstractIncomingMessage,
    ) -> None:
        await self._handle(
            message,
            queue=EVALUATION_REQUEST_QUEUE,
            builder=lambda body: build_evaluation_result(
                body,
                self._team_service,
                self._individual_service,
            ),
            result_routing_key=EVALUATION_RESULT_ROUTING_KEY,
        )

    async def _on_growth(
        self,
        message: aio_pika.abc.AbstractIncomingMessage,
    ) -> None:
        await self._handle(
            message,
            queue=GROWTH_REQUEST_QUEUE,
            builder=lambda body: build_growth_result(
                body,
                self._growth_service,
            ),
            result_routing_key=GROWTH_RESULT_ROUTING_KEY,
        )

    async def _handle(
        self,
        message: aio_pika.abc.AbstractIncomingMessage,
        *,
        queue: str,
        builder: Callable[[dict[str, Any]], Awaitable[dict[str, Any]]],
        result_routing_key: str,
    ) -> None:
        try:
            body = json.loads(message.body)
        except ValueError:
            logger.warning("MQ message body is not valid JSON queue=%s", queue)
            await message.reject(requeue=False)
            MQ_JOBS_TOTAL.labels(queue=queue, outcome="rejected").inc()
            return

        _observe_queue_wait(queue, body.get("requestedAt"))
        try:
            result_body = await builder(body)
        except Exception as exc:  # noqa: BLE001 - 예상 밖 오류는 DLQ로 보낸다.
            logger.error(
                "MQ job failed unexpectedly queue=%s error_type=%s",
                queue,
                type(exc).__name__,
            )
            await message.reject(requeue=False)
            MQ_JOBS_TOTAL.labels(queue=queue, outcome="rejected").inc()
            return

        if self._exchange is None:
            await message.reject(requeue=True)
            return
        # 결과 발행이 성공한 뒤에만 ack해 결과 유실을 막는다. 발행 후
        # ack 전에 죽으면 재전달되므로 Backend 소비는 멱등해야 한다.
        await self._exchange.publish(
            aio_pika.Message(
                body=json.dumps(result_body).encode("utf-8"),
                content_type="application/json",
                delivery_mode=aio_pika.DeliveryMode.PERSISTENT,
            ),
            routing_key=result_routing_key,
        )
        await message.ack()
        outcome = (
            "completed"
            if result_body.get("status") == "COMPLETED"
            else "failed"
        )
        MQ_JOBS_TOTAL.labels(queue=queue, outcome=outcome).inc()
