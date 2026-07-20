---
name: documentation
description: Create or update repository documentation, AGENTS rules, design notes, task templates, or other Markdown guidance. Use when documentation is the primary deliverable.
---

# Documentation

문서의 대상 독자와 목적을 확인하고, 관련 문서와 코드의 일관성을 유지한다.

## 시작

- 루트 `AGENTS.md`와 작업 경로의 하위 `AGENTS.md`를 읽는다.
- 문서의 대상 독자, 목적, 영속성, 참조해야 할 문서를 확인한다.
- 이슈번호와 해당 이슈에서의 작업순서를 확인한다. 값이 없으면 작업 기록 생성 전에 사용자에게 요청한다.
- `docs/agent-results/documentation/YYYYMMDD-HHmm-<issue>-<task_order>-<title>.md`를 `planned` 상태로 생성하고 목표·범위·완료 조건·작업 계획을 작성한다.
- 관련 코드·설정·문서 링크가 현재 저장소에 존재하는지 확인한다.

## 작성과 수정

- 문서에 현재 코드와 다른 구현 상태를 사실처럼 기록하지 않는다.
- 삭제 예정이거나 임시인 문서를 영구 규칙의 필수 의존성으로 만들지 않는다.
- 루트 규칙에는 범용 지침만 두고, 도메인별 세부사항은 하위 규칙 문서에 둔다.
- 중복 설명 대신 가장 적절한 문서에 규칙을 두고 다른 문서에서는 링크로 참조한다.
- 예시·placeholder·임시 값은 실제 문서에 남기지 않는다.
- 문서 수정 작업에서 런타임 코드를 임의로 변경하지 않는다.

## 검증

- 내부 경로와 명령이 실제로 존재하는지 확인한다.
- 관련 문서 간 용어와 규칙이 일치하는지 확인한다.
- Markdown 구조와 링크를 점검한다.

```text
python scripts/harness/validate_report.py --all
git diff --check
```

## 작업 기록 갱신

문서 수정 전에 작업 기록을 `in_progress`로 변경하고, 문서 검토가 끝나면 같은 파일에 최종 결과를 갱신한다.

- `base.md`의 공통 계획·결과 섹션과 `documentation.md` 추가 섹션을 사용한다.
- 대상 독자, 변경된 규칙, 링크·참조 점검 결과를 작성한다.
- 최종 상태는 `completed`, `partial`, `blocked` 중 하나로 기록한다.
- 결과를 검증한다.

```text
python scripts/harness/validate_report.py --file <result-file> --type documentation
```
