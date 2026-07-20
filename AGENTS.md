# 프로젝트 AI Agent 작업 규칙

이 문서는 저장소 전체에 적용되는 공통 지침이다. 하위 디렉터리에서 작업할 때는 이 문서와 함께 작업 경로에 가장 가까운 하위 `AGENTS.md`를 적용한다.

## 프로젝트 개요

- 초등학생·중학생의 온라인 토론 수업을 지원하는 서비스다.
- 교사는 그룹과 토론을 관리하고, 학생은 화상 토론에 참여한다.
- 토론 기록을 바탕으로 AI 피드백과 학생의 성장 분석을 제공하는 것을 목표로 한다.
- FE, Backend, AI 서버가 분리된 구조를 사용한다.
- 미성년자의 음성·STT·평가 데이터가 포함될 수 있으므로 개인정보 보호를 중요하게 다룬다.

## 문서와 Skill 참조 정책

작업에 필요한 문서만 관련 범위에 맞춰 읽는다.

1. 루트 `AGENTS.md`: 모든 작업에 적용되는 공통 규칙
2. 작업 경로에 가장 가까운 하위 `AGENTS.md`: 해당 도메인의 기술·구현 규칙
3. `.agents/skills/<작업유형>/SKILL.md`: 작업 절차와 결과 형식
4. `docs/agent-results/templates/base.md`: 작업 계획과 결과를 함께 기록하는 공통 템플릿
5. `scripts/harness/verify.py`: 코드 영역 표준 검증
6. `scripts/harness/validate_report.py`: 작업 기록 Markdown 형식 검증
7. 기능과 직접 관련된 설계·API·요구사항 문서: 해당 작업에서만 선택적으로 확인
8. `study/`: 배경 학습자료로만 사용하며 필수 시작 문서나 구현 기준으로 사용하지 않음

문서와 코드가 충돌하면 현재 코드의 동작을 우선 확인한다. 설계·요구사항 문서는 의도와 제약을 파악하는 참고자료로 사용하며, 구현 상태와의 차이는 작업 결과에 보고한다.

## Skill 적용 원칙

- 사용자가 `$feature-development`처럼 Skill을 명시하면 해당 Skill을 최우선으로 적용한다.
- 사용자가 Skill을 지정하지 않은 구현·수정 요청은 작업의 주 목적에 따라 Primary Skill 하나를 선택한다.
- 단순 질의·설명·계획 요청에는 작업 Skill과 결과 문서를 적용하지 않는다.
- 여러 작업 유형이 섞여 있어도 주된 변경 목적에 해당하는 Skill 하나만 Primary Skill로 정한다.
- 작업 경로의 `AI/AGENTS.md`나 `backend/AGENTS.md` 등 도메인 규칙은 Primary Skill과 함께 추가 적용한다.

작업 전에 선택한 `.agents/skills/<작업유형>/SKILL.md`를 읽는다. 기능 구현 중 문서를 함께 수정하는 경우처럼 부수적인 변경은 Primary Skill을 추가로 선택하는 근거가 되지 않는다.

## 작업 워크플로우

1. 루트와 작업 경로의 `AGENTS.md`를 확인하고, 사용자 지정 또는 작업 목적에 따른 Primary Skill을 확인한다.
2. 이슈번호와 작업순서를 확인하고 작업 기록 파일을 생성해 `planned` 상태로 둔다.
3. `git status`, 파일 구조, 관련 구현과 호출 관계를 작업 기록에 정리한다.
4. 목표·변경 범위·제외 범위·완료 조건·작업 계획을 작업 기록에 작성한다.
5. 작업 기록을 `in_progress`로 변경한 뒤 관련 문서와 코드를 확인하고 최소 범위로 구현한다.
6. `verify.py` 또는 도메인별 테스트를 실행하고 같은 작업 기록에 결과를 갱신한다.
7. 최종 상태를 `completed`, `partial`, `blocked` 중 하나로 정하고 `validate_report.py`와 `git diff`로 확인한다.
8. 수정 파일, 핵심 변경 사항, 검증 결과, 실패·미검증 항목, 남은 문제를 작업 기록과 최종 응답에 남긴다.

요구사항이나 API·데이터 정책이 미정인 경우 임의로 결정하지 않는다. 필요한 경우 작업을 중단하고 사용자에게 확인한다.

## 공통 안전 규칙

- 비밀정보·개인정보·실제 학생 데이터를 코드·fixture·로그·결과 문서에 포함하지 않는다.
- 프로젝트 외부 파일을 변경하지 않는다.
- 모델 다운로드·GPU 장시간 실행·외부 API 호출은 별도 승인 없이 수행하지 않는다.
- 대량 삭제, `git reset`, 강제 checkout·push, 원격 저장소 변경을 자동으로 수행하지 않는다.
- 의존성이나 실행 환경이 없으면 검증을 성공으로 간주하지 않고 명확히 보고한다.
- 자동 commit·branch·push를 수행하지 않는다.

## 작업 기록 규칙

구현·버그수정·리팩터링·문서·검증 작업은 작업 시작 시 작업 기록을 생성하고, 계획·진행 상태·최종 결과를 같은 파일에 갱신한다. 단순 질의·설명·계획만 수행한 경우에는 생성하지 않는다.

```text
docs/agent-results/<작업유형>/YYYYMMDD-HHmm-<숫자형이슈번호>-<해당이슈에서의 작업순서>-<간단한-제목>.md
```

예시:

```text
docs/agent-results/feature-development/20260720-1430-3-01-add-agent-skills.md
```

- 이슈번호는 숫자만 사용한다.
- 작업순서는 해당 이슈의 첫 작업을 `01`부터 두 자리 숫자로 작성한다.
- 제목은 영문 소문자와 하이픈을 사용한다.
- `docs/agent-results/templates/base.md`의 공통 계획·결과 섹션과 Primary Skill 템플릿의 추가 섹션을 함께 따른다.
- 작업 기록 생성 시 `planned`, 구현 시작 시 `in_progress`, 종료 시 `completed`·`partial`·`blocked` 상태를 사용한다.
- 이슈번호와 작업순서가 제공되지 않았다면 작업 기록을 만들기 전에 사용자에게 확인한다.

## 검증 명령

코드 검증:

```text
python scripts/harness/verify.py --area ai
python scripts/harness/verify.py --area backend
python scripts/harness/verify.py --area all
```

작업 기록 검증:

```text
python scripts/harness/validate_report.py --file <result-file> --type <skill-type>
python scripts/harness/validate_report.py --all
```

기본 코드 검증은 GPU, 실제 음성, 외부 네트워크를 사용하지 않는다. Docker 검증이 필요한 경우에만 `--docker`를 추가한다.

## 작업 결과 보고

- 수정·추가 파일
- 핵심 변경 사항
- 실행한 검증 명령과 결과
- 실패했거나 실행하지 못한 검증과 이유
- 남은 문제와 다음 작업
