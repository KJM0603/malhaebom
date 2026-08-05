# RabbitMQ 기반 평가·성장 리포트 파이프라인 전환

- 상태: `제안`
- Jira 티켓: `S15P11A605-294`
- 관련 브랜치: `feat/S15P11A605-294-be-mq`
- 관련 이슈: `확인 필요`
- 관련 PR: `확인 필요`
- 결정일: `2026-08-05`
- 대체된 결정: `없음` (기존 HTTP job polling 방식은 코드 기준)
- 대체하는 결정: `없음`

## 배경

기존 평가 파이프라인은 Backend가 `POST /internal/ai/v1/evaluations`로 job을
생성하고 250ms 간격 HTTP polling으로 결과를 기다리는 구조였다. AI job store가
프로세스 메모리 기반이라 AI 재시작 시 진행 중 작업이 유실되고, Backend의
단일 평가 executor 스레드가 최대 5분까지 polling에 묶였다. S15P11A605-287
계측에서 평가 1건 62초(팀 25.7초 + 개인 2건 순차 36.4초), 성장 리포트 실패가
파이프라인 전체 실패로 기록되는 것을 수치로 확인했다.

## 고려한 선택지

### 선택지 1: RabbitMQ (Spring AMQP + aio-pika)

- 장점: durable queue·manual ack·DLQ로 작업 유실 방지, 작업 큐 시맨틱이 목적과 일치, 관리 UI 제공
- 단점: 컨테이너 1개 추가, 양쪽 서비스에 client 계층 추가
- 영향: Backend·AI 사이 평가 경로가 비동기 메시지로 바뀜

### 선택지 2: Kafka

- 장점: 대규모 스트림 처리와 재생(replay) 지원
- 단점: 동시 20명 규모에 운영 부담 과대, 작업 큐 시맨틱(개별 ack·DLQ)이 부자연스러움
- 영향: 학습·운영 비용 대비 이득 없음

### 선택지 3: Redis Streams

- 장점: 기존 Redis 재사용으로 인프라 추가 없음
- 단점: DLQ·재전달 정책을 직접 구현해야 하고 관리 도구 부족
- 영향: 신뢰성 로직의 자체 구현 부담

## 결정

평가·성장 리포트 생성 경로를 RabbitMQ로 전환한다. recorder lifecycle
(prepare/activate/transition/cancel)과 STT 결과 callback은 동기 검증이 필요한
실시간 제어 경계이므로 기존 HTTP를 유지한다.

- Exchange `malhaebom.evaluation`(direct, durable), DLX `malhaebom.evaluation.dlx`
- 큐: `evaluation.request.q`, `evaluation.result.q`, `growth.request.q`,
  `growth.result.q` (모두 durable, 같은 routing key의 `*.dlq`로 dead-letter)
- Backend는 전사 전체 종결 확인 후 요청을 발행하고, 결과 리스너가 리포트를
  저장한다. 소비 실패는 3회 재시도 후 DLQ로 보낸다.
- AI는 lifespan에서 aio-pika consumer(prefetch 1)를 시작하고, 분류 가능한 평가
  실패는 FAILED 결과 메시지로, 예상 밖 오류는 DLQ로 보낸다. 결과 발행 성공
  후에만 ack하므로 Backend 소비는 존재 검사 기반으로 멱등해야 한다.
- 메시지 `payload`는 기존 HTTP 본문(snake_case, ISO 날짜)과 동일한 계약을
  유지하고, `requestedAt`(Instant)을 결과에 그대로 되돌려 파이프라인 소요
  시간을 계측한다.
- 개인 평가는 사용자별로 독립이므로 AI에서 `asyncio.gather`로 병렬화한다.

## 근거

- S15P11A605-287 계측으로 평가 62.2초가 순차 합(25.7 + 18.2×2)임을 확인했다.
  개인 평가 병렬화로 참가자 수와 무관하게 팀+개인 1건 수준으로 단축된다.
- durable queue + persistent 메시지 + manual ack로 AI 재시작 시 미처리 요청이
  큐에 남아 재처리된다. 기존 문서의 "durable 작업 큐 미도입" 공백을 해소한다.
- 작업량(토론당 요청 1건 + 사용자별 성장 요청)이 작아 RabbitMQ classic queue로
  충분하다.

## 영향

- Backend: `EvaluationAiClient`(HTTP polling)와 `EvaluationExecutionService`를
  제거하고 `EvaluationRequestPublisher`·`EvaluationResultListener`로 대체했다.
  `POST /internal/backend/v1/evaluations/debate-rooms/{id}`는 202 발행 응답으로
  바뀌었다.
- AI: `app/mq/consumer.py`가 추가되고 REST `/evaluations`·`/growth-evaluations`
  endpoint는 수동·테스트 경로로 유지된다.
- 인프라: 로컬·dev Compose에 `rabbitmq`(3.13-management) 서비스와 연결
  환경변수가 추가됐다. 관리 UI는 서버 내부 포트 15672로만 노출한다.
- 지표: `evaluation.pipeline`·`growth.pipeline`(Backend),
  `mq_queue_wait_seconds`·`mq_jobs_total`(AI)로 대시보드를 갱신했다.

## 구현 시 주의사항

- 큐 선언 인자(durable, DLX 설정)는 Backend와 AI가 완전히 같아야 한다.
  불일치 시 PRECONDITION_FAILED로 채널이 닫힌다.
- 결과 메시지는 재전달될 수 있으므로 저장 전 `final_report`·삭제된 방 존재
  검사를 유지한다.
- 큐에서 대기하는 동안 방이 강제 종료될 수 있으므로 결과 저장 시점에도
  `deleted_at`을 다시 확인한다.
- 테스트 환경에는 broker가 없으므로
  `spring.rabbitmq.listener.simple.auto-startup=false`를 유지한다.

## 재검토 조건

- 다중 Backend replica 도입으로 결과 소비 경쟁이 생기는 경우
- 평가 요청량이 늘어 prefetch·동시 소비 수 조정이 필요한 경우
- DLQ에 쌓인 메시지의 자동 재구동 정책이 필요해지는 경우
