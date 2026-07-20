---
name: verification
description: Run tests, static checks, diagnostics, or code reviews and report repository health without making unrelated implementation changes. Use when validation is the primary task.
---

# Verification

검증 범위와 환경을 명확히 하고, 명령별 결과를 통합해 보고한다.

## 시작

- 루트 `AGENTS.md`와 작업 경로의 하위 `AGENTS.md`를 읽는다.
- 검사 대상, 성공 조건, 실행 가능한 환경, 변경 금지 범위를 확인한다.
- 이슈번호와 해당 이슈에서의 작업순서를 확인한다. 값이 없으면 작업 기록 생성 전에 사용자에게 요청한다.
- `docs/agent-results/verification/YYYYMMDD-HHmm-<issue>-<task_order>-<title>.md`를 `planned` 상태로 생성하고 목표·범위·완료 조건·작업 계획을 작성한다.
- 테스트·정적검사 명령과 관련 설정을 확인한다.

## 실행

- 기본적으로 코드를 수정하지 않고 검증한다.
- 관련 영역의 표준 검증과 도메인별 테스트를 실행한다.
- 결과를 `passed`, `failed`, `blocked`, `skipped`로 구분한다.
- 도구·의존성·권한이 부족하면 우회하지 말고 `blocked`로 기록한다.
- GPU·모델 다운로드·외부 API·실제 학생 데이터를 사용하는 검증은 별도 승인 없이는 실행하지 않는다.
- 테스트 출력에 토큰·개인정보·음성 데이터가 노출되지 않도록 한다.

## 결과 분석

- 실패한 명령, 종료 코드, 핵심 오류, 영향 범위를 기록한다.
- 검증하지 못한 범위와 필요한 환경을 구분한다.
- 검증만으로 원인을 확정할 수 없으면 추정과 확인된 사실을 구분한다.

## 작업 기록 갱신

검증 시작 전에 작업 기록을 `in_progress`로 변경하고, 모든 명령 실행이 끝나면 같은 파일에 최종 결과를 갱신한다.

- `base.md`의 공통 계획·결과 섹션과 `verification.md` 추가 섹션을 사용한다.
- 검사 범위, 명령별 결과, 환경 제약을 작성한다.
- 최종 상태는 `completed`, `partial`, `blocked` 중 하나로 기록한다.
- 결과를 검증한다.

```text
python scripts/harness/validate_report.py --file <result-file> --type verification
```
