---
skill: documentation
status: completed
date: 2026-07-20
scope: repository harness
issue: 3
task_order: 02
---

# 작업 기록: refine skill application

## 작업 목표

루트 `AGENTS.md`의 Skill 운영 규칙을 사용자가 명시한 Skill을 우선 적용하는 방식으로 정리한다.

## 변경 범위

- 루트 `AGENTS.md`의 Skill 적용 원칙과 작업 워크플로우를 수정한다.

## 제외 범위

- 하위 `AGENTS.md`, Skill 파일, 런타임 코드, API, 테스트 코드는 변경하지 않는다.

## 관련 파일과 기존 동작

루트 문서에는 작업 유형별 Primary Skill 선택 표가 있었고, 사용자 지정 Skill 우선 적용 원칙은 별도로 정리되어 있지 않았다.

## 완료 조건

- [x] 작업 유형별 선택 표를 제거한다.
- [x] 사용자 지정 Skill 우선 원칙을 추가한다.
- [x] 단순 질의와 작업 Skill의 적용 범위를 구분한다.

## 작업 계획

1. 기존 Primary Skill 선택 표와 관련 문장을 확인한다.
2. 사용자 지정 우선·미지정 시 자동 선택 원칙으로 교체한다.
3. 워크플로우의 Skill 확인 단계를 새 원칙에 맞게 수정한다.
4. 문서 구조와 diff를 점검한다.

## 요약

루트 `AGENTS.md`의 Skill 운영 규칙을 사용자가 명시한 Skill을 우선 적용하는 방식으로 정리했다.

## 변경 사항

- 기존 작업 유형별 Primary Skill 선택 표를 제거했다.
- 사용자가 `$skill-name`으로 지정한 Skill을 최우선 적용하도록 규정했다.
- Skill 미지정 시 작업 목적에 따라 Primary Skill 하나를 선택하도록 정리했다.
- 단순 질의·설명·계획 요청에는 작업 Skill과 결과 문서를 적용하지 않도록 명시했다.
- 도메인별 `AGENTS.md`는 Primary Skill과 함께 적용하도록 유지했다.
- 작업 워크플로우의 Skill 확인 단계도 변경된 원칙에 맞게 수정했다.

## 수정·추가 파일

- `AGENTS.md`
- `docs/agent-results/documentation/20260720-1452-3-02-refine-skill-application.md`

## 실행한 검증 명령과 결과

- `git diff --check`: 통과
- `rg -n "Primary|Skill|작업 워크플로우|결과 문서" AGENTS.md`: 변경된 Skill 적용 원칙과 워크플로우 확인

## 실패·미검증·환경 제한

- Python 실행 환경을 확인하지 않았으므로 `validate_report.py` 실행 검증은 수행하지 않았다.

## 남은 문제와 다음 작업

- 없음.

## 데이터·권한·외부 접근 여부

- 실제 학생 데이터, 개인정보, 비밀정보를 사용하지 않았다.
- 프로젝트 내부 문서만 수정했다.
- 외부 네트워크와 외부 API를 사용하지 않았다.

## 대상 독자와 문서 목적

프로젝트에서 작업하는 AI agent가 사용자가 선택한 Skill과 자동 선택되는 Primary Skill의 우선순위를 일관되게 이해하도록 안내한다.

## 변경된 규칙

사용자 지정 Skill을 우선 적용하고, Skill이 지정되지 않은 구현·수정 작업만 작업 목적에 따라 Primary Skill을 정한다. 단순 질의·설명·계획 요청에는 작업 Skill과 결과 문서를 적용하지 않는다.

## 링크·참조 점검

`.agents/skills/<작업유형>/SKILL.md`, 도메인별 `AGENTS.md`, `validate_report.py` 참조 경로가 저장소 내 기존 구조와 일치하는지 확인했다.
