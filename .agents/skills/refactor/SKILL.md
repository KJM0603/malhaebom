---
name: refactor
description: Improve code structure, naming, duplication, or module boundaries while preserving externally observable behavior. Use when the primary goal is cleanup or restructuring without a feature change.
---

# Refactor

외부 동작을 보존하면서 구조를 개선하고 변경 범위를 통제한다.

## 시작

- 루트 `AGENTS.md`와 작업 경로의 하위 `AGENTS.md`를 읽는다.
- 리팩터링 전 보존해야 할 동작, 공개 인터페이스, 데이터 형식, 테스트를 확인한다.
- 이슈번호와 해당 이슈에서의 작업순서를 확인한다. 값이 없으면 작업 기록 생성 전에 사용자에게 요청한다.
- `docs/agent-results/refactor/YYYYMMDD-HHmm-<issue>-<task_order>-<title>.md`를 `planned` 상태로 생성하고 목표·범위·완료 조건·작업 계획을 작성한다.
- 호출 관계와 의존 방향을 검색해 영향 범위를 파악한다.

## 구현

- 기능 변경과 리팩터링을 한 작업에 섞지 않는다.
- 작은 단위로 구조를 변경하고 각 단계의 테스트 가능성을 유지한다.
- 공개 API·설정 키·저장 데이터 형식을 바꾸면 호환성 영향을 먼저 확인한다.
- 사용하지 않는 코드를 삭제할 때는 참조 검색으로 실제 미사용 여부를 확인한다.
- 동작 보존을 검증할 수 없는 범위로 확장하지 않는다.

## 검증

- 리팩터링 전후의 관련 테스트를 실행한다.
- 정적 검사와 저장소 표준 검증을 실행한다.

```text
python scripts/harness/verify.py --area <ai|backend|all>
```

- 테스트가 부족하면 보존해야 할 동작과 검증 한계를 결과 문서에 명시한다.

## 작업 기록 갱신

리팩터링 시작 전에 작업 기록을 `in_progress`로 변경하고, 변경·검증이 끝나면 같은 파일에 최종 결과를 갱신한다.

- `base.md`의 공통 계획·결과 섹션과 `refactor.md` 추가 섹션을 사용한다.
- 보존한 동작, 구조 변경, 영향 범위, 검증 결과를 작성한다.
- 최종 상태는 `completed`, `partial`, `blocked` 중 하나로 기록한다.
- 결과를 검증한다.

```text
python scripts/harness/validate_report.py --file <result-file> --type refactor
```
