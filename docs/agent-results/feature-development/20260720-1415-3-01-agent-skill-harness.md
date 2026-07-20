---
skill: feature-development
status: partial
date: 2026-07-20
scope: common
issue: 3
task_order: 01
---

# 작업 기록: agent skill harness

## 작업 목표

작업 유형별 Agent Skill과 결과 Markdown 문서 체계를 저장소에 추가한다.

## 변경 범위

- 저장소형 다섯 Skill, 결과 템플릿, 결과 검증기를 추가한다.
- 루트 규칙과 작업 요청 템플릿에 Skill·결과 문서 규칙을 반영한다.

## 제외 범위

- 런타임 AI·Backend 코드와 공개 API는 변경하지 않는다.
- 독립적인 LLM 실행 CLI는 추가하지 않는다.

## 관련 파일과 기존 동작

기존 저장소에는 루트 `AGENTS.md`와 도메인별 규칙만 있었으며, 작업 유형별 Skill과 결과 문서 검증 체계는 없었다.

## 완료 조건

- [x] 다섯 작업 유형의 Skill을 제공한다.
- [x] 결과 템플릿과 검증기를 제공한다.
- [x] 숫자형 이슈번호와 두 자리 작업순서를 검증한다.

## 작업 계획

1. 작업 유형별 Skill을 추가한다.
2. 공통·유형별 결과 템플릿을 추가한다.
3. 루트 규칙과 작업 요청 템플릿을 갱신한다.
4. 결과 문서 검증기를 추가하고 저장소 구조를 점검한다.

## 요약

작업 유형별 Agent Skill과 결과 Markdown 문서 체계를 저장소에 추가했다. 코드 작업은 완료했으며, 현재 환경에 Python이 없어 자동 결과 검증 실행은 제한됐다.

## 변경 사항

- 다섯 작업 유형의 저장소형 `SKILL.md`를 추가했다.
- 루트 `AGENTS.md`에 Primary Skill 라우팅과 결과 문서 규칙을 추가했다.
- 작업 요청 템플릿에 작업 유형·이슈번호·작업순서·결과 경로를 추가했다.
- 공통 및 작업 유형별 결과 Markdown 템플릿을 추가했다.
- 숫자형 이슈번호와 두 자리 작업순서, 결과 섹션을 검사하는 `validate_report.py`를 추가했다.

## 수정·추가 파일

- `AGENTS.md`
- `docs/agent-task-template.md`
- `.agents/skills/feature-development/SKILL.md`
- `.agents/skills/bug-fix/SKILL.md`
- `.agents/skills/refactor/SKILL.md`
- `.agents/skills/documentation/SKILL.md`
- `.agents/skills/verification/SKILL.md`
- `docs/agent-results/templates/`
- `scripts/harness/validate_report.py`
- `docs/agent-results/feature-development/20260720-1415-3-01-agent-skill-harness.md`

## 실행한 검증 명령과 결과

- `rg --files skills docs/agent-results scripts/harness`: 다섯 Skill, 템플릿, 검증기 확인
- Skill frontmatter 및 파일별 줄 수 확인: 통과
- Skill 파일의 placeholder 및 임시 컨텍스트 참조 검색: 통과
- 템플릿의 공통·유형별 필수 섹션 검색: 통과
- `git diff --check`: 오류 없음
- `python scripts/harness/validate_report.py --all`: 실행 차단

## 실패·미검증·환경 제한

- 현재 환경에 `python`과 `py` 실행 파일이 설치되어 있지 않다.
- 따라서 `validate_report.py` 실행과 Python 기반 Skill validator 실행을 완료하지 못했다.
- Docker 데몬과 Java 환경도 별도 확인이 필요하지만 이번 변경의 기본 검증에는 포함하지 않았다.

## 남은 문제와 다음 작업

- Python 설치 후 `python scripts/harness/validate_report.py --all`을 실행한다.
- 정상·오류 결과 파일을 임시로 만들어 파일명, frontmatter, 필수 섹션 검증을 확인한다.
- 실제 작업에서 다섯 Skill의 라우팅과 결과 템플릿을 사용한 뒤 필요한 규칙만 조정한다.

## 데이터·권한·외부 접근 여부

- 개인정보 또는 실제 음성 사용: 없음
- 외부 네트워크 사용: 없음
- GPU·모델 다운로드 사용: 없음
- 원격 저장소 또는 Git 변경: 없음

## 동작/API 변경

저장소 에이전트 작업 방식과 결과 검증 명령을 추가했다. 애플리케이션 런타임 API는 변경하지 않았다.

## 호환성 영향

기존 AI·Backend 런타임 코드와 테스트에는 영향을 주지 않는다. 새 결과 문서는 Git에서 작업 이력으로 관리한다.
