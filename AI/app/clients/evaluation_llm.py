"""팀 평가 모델을 provider 구현과 분리하는 내부 client 계약."""

from typing import Protocol


class EvaluationLlmClient(Protocol):
    """프롬프트를 받아 provider의 JSON 문자열을 반환한다."""

    async def generate_team_evaluation(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        """양 팀 전략 요약과 T1~T4 평가 JSON을 생성한다."""

        ...

    async def generate_individual_evaluation(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        """대상 사용자 한 명의 P1~P4 평가 JSON을 생성한다."""

        ...

    async def generate_growth_feedback(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
    ) -> str:
        """계산이 끝난 P1~P4 누적 상태를 학생용 문장으로 표현한다."""

        ...
