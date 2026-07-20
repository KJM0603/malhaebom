---
name: bug-fix
description: Diagnose and fix an existing bug, regression, failure, or incorrect behavior in this repository. Use when reproducing a defect and restoring expected behavior is the primary task.
---

# Bug Fix

오류를 재현하고 원인을 확인한 뒤 최소 수정과 회귀 검증을 수행한다.

## 시작

- 루트 `AGENTS.md`와 작업 경로의 하위 `AGENTS.md`를 읽는다.
- 증상, 기대 동작, 재현 조건, 영향 범위, 완료 조건을 명확히 한다.
- 이슈번호와 해당 이슈에서의 작업순서를 확인한다. 값이 없으면 작업 기록 생성 전에 사용자에게 요청한다.
- `docs/agent-results/bug-fix/YYYYMMDD-HHmm-<issue>-<task_order>-<title>.md`를 `planned` 상태로 생성하고 목표·범위·완료 조건·작업 계획을 작성한다.
- 관련 로그·테스트·호출 관계·최근 변경을 확인한다. 로그에 개인정보나 토큰이 포함되지 않도록 한다.

## 진단과 수정

- 가능한 경우 수정 전에 실패를 재현하거나 실패를 보여주는 테스트를 만든다.
- 증상과 원인을 구분해 기록한다.
- 원인에 직접 대응하는 최소 변경을 적용한다.
- 관련 없는 리팩터링이나 기능 추가를 함께 수행하지 않는다.
- 재현 데이터는 합성·비식별 데이터만 사용한다.

## 검증

- 원래 실패 조건이 해결됐는지 확인한다.
- 회귀 테스트를 추가하거나 기존 테스트를 실행한다.
- 저장소 표준 검증을 실행한다.

```text
python scripts/harness/verify.py --area <ai|backend|all>
```

- 환경 부족으로 재현하지 못하면 성공으로 보고하지 않고 `blocked` 또는 미검증으로 기록한다.

## 작업 기록 갱신

진단 시작 전에 작업 기록을 `in_progress`로 변경하고, 수정·검증이 끝나면 같은 파일에 최종 결과를 갱신한다.

- `base.md`의 공통 계획·결과 섹션과 `bug-fix.md` 추가 섹션을 사용한다.
- 재현 방법, 실제 원인, 수정 내용, 회귀 방지 검증을 반드시 작성한다.
- 최종 상태는 `completed`, `partial`, `blocked` 중 하나로 기록한다.
- 결과를 검증한다.

```text
python scripts/harness/validate_report.py --file <result-file> --type bug-fix
```
