---
name: feature-development
description: Implement a new feature, API, or user-visible behavior in this repository. Use when the primary request is to add functionality rather than fix an existing defect, refactor without behavior change, or only update documentation.
---

# Feature Development

새 기능을 최소 범위로 구현하고, 관련 동작을 검증하며 작업 기록을 갱신한다.

## 시작

- 루트 `AGENTS.md`와 작업 경로의 하위 `AGENTS.md`를 읽는다.
- 기능 요청의 목표, 사용자 동작, 수정 허용 경로, 제외 범위, 완료 조건을 확인한다.
- 이슈번호와 해당 이슈에서의 작업순서를 확인한다. 값이 없으면 작업 기록 생성 전에 사용자에게 요청한다.
- `docs/agent-results/feature-development/YYYYMMDD-HHmm-<issue>-<task_order>-<title>.md`를 `planned` 상태로 생성하고 목표·범위·완료 조건·작업 계획을 작성한다.
- 기존 API, 호출 관계, 설정, 테스트 패턴을 검색한다.

## 구현

- 기존 코드의 명명·구조·오류 처리 패턴을 우선 따른다.
- 기능에 필요한 최소한의 파일만 수정한다.
- 미정인 API 계약, DBMS, 권한 정책, 외부 서비스 동작을 임의로 확정하지 않는다.
- 실제 개인정보·학생 음성·토큰을 코드와 fixture에 넣지 않는다.
- 구현 중 발견한 범위 밖 문제는 임의로 확장하지 말고 작업 기록의 남은 문제에 기록한다.

## 검증

- 변경된 도메인의 단위·통합 테스트를 실행한다.
- 저장소 표준 검증을 실행한다.

```text
python scripts/harness/verify.py --area <ai|backend|all>
```

- GPU·모델 다운로드·외부 API·실제 음성은 명시적 승인 없이는 실행하지 않는다.

## 작업 기록 갱신

구현 시작 전에 작업 기록을 `in_progress`로 변경하고, 구현·검증이 끝나면 같은 파일에 최종 결과를 갱신한다.

- `docs/agent-results/templates/base.md`의 공통 계획·결과 섹션을 사용한다.
- `docs/agent-results/templates/feature-development.md`의 추가 섹션을 작성한다.
- frontmatter의 `skill`은 `feature-development`, `issue`는 숫자, `task_order`는 두 자리 숫자로 작성한다.
- 동작/API 변경과 호환성 영향을 명시한다.
- 최종 상태는 `completed`, `partial`, `blocked` 중 하나로 기록한다.
- 다음 명령으로 결과를 확인한다.

```text
python scripts/harness/validate_report.py --file <result-file> --type feature-development
```
