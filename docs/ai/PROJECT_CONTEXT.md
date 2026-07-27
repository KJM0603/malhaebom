# 프로젝트 맥락

## 프로젝트 목적

현재 저장소의 공통 설명에 따르면 초등학생·중학생의 온라인 토론 수업을 지원하는 서비스를 목표로 한다. 교사는 그룹과 토론을 관리하고, 학생은 화상 토론에 참여하며, 토론 기록을 바탕으로 AI 피드백과 성장 분석을 제공하는 방향이다.

이 설명은 현재 코드에 완성된 기능이 있다는 뜻이 아니다. 현재 저장소는 초기 골격에 가깝다.

## 주요 사용자와 문제

- 주요 사용자: 토론 수업을 운영하는 교사와 토론에 참여하는 학생
- 해결하려는 문제: 온라인 토론 운영, 토론 기록 활용, 토론에 대한 피드백과 성장 분석 지원
- 미성년자의 음성·STT·평가 데이터가 포함될 수 있으므로 개인정보 보호가 중요하다.

## 핵심 기능 범위

공통 프로젝트 설명에서 확인되는 목표 범위는 다음과 같다.

- 교사의 그룹·토론 관리
- 학생의 화상 토론 참여
- 토론 기록 기반 AI 피드백
- 학생 성장 분석

현재 코드에서 위 기능의 구현 여부는 아래 현재 상태와 같이 구분한다.

## 현재 구현된 기능

- `AI/main.py`: FastAPI 애플리케이션과 `/`, `/health` 엔드포인트
- `backend`: Spring Boot 애플리케이션 엔트리포인트와 기본 context load 테스트
- `backend`: 공통 API 응답 DTO, 전역 예외 처리, Swagger/OpenAPI와 환경변수 기반 실행 설정
- `AI/Dockerfile`: FastAPI 애플리케이션을 실행하기 위한 초기 컨테이너 정의
- `data/schema.sql`: PostgreSQL 초기 테이블·키·관계 정의
- `data/Dockerfile`: PostgreSQL 이미지에 초기 schema.sql을 포함하는 컨테이너 정의
- `backend/gradlew`, `backend/gradlew.bat`: Gradle Wrapper
- `frontend`: React + TypeScript + Vite + styled-components 초기 골격. 실제 화면·도메인 컴포넌트는 아직 없다.

## 아직 구현되지 않은 기능

- FE 화면과 도메인 컴포넌트 (디렉터리 자체는 생성됨, 아래 참고)
- WebRTC 음성 수집·전송·signaling
- Whisper 모델 로딩과 실시간 STT pipeline
- Backend와 AI 서버 사이의 API 계약
- 토론방·그룹·학생 도메인 기능
- 실제 저장 로직, migration, Entity/Repository 계층
- 인증·권한 동작 (현재 Security 설정은 BE-003 구현 전까지 모든 요청을 허용하는 초기 상태)
- AI 피드백과 성장 분석 로직

현재 브랜치의 사용자 제공 작업 범위는 GPU 서버에 Whisper 모델을 올려 WebRTC 기반 실시간 STT를 실험하는 것이다. 브라우저 음성 전송, STT 변환, 프론트 자막 표시라는 목표는 확인되지만 현재 저장소 코드에는 아직 구현되어 있지 않다.

## 명시적으로 제외하거나 아직 확인할 수 없는 범위

- 운영용 FE·Backend·AI 배포 구조
- DBMS와 데이터 보관 정책
- STT 운영 모델과 평가 기준
- Backend-AI 통신 방식
- 인증·권한 정책
- 동시 사용자 20명 처리 가능 여부

위 항목은 코드와 현재 문서만으로 확정하지 않는다.

## 현재 개발 상태

AI와 Backend 모두 최소 실행 골격만 존재한다. `AI/requirements.txt`에는 FastAPI와 Uvicorn만 있고 Whisper·WebRTC 의존성은 저장소 의존성으로 등록되어 있지 않다. Backend는 Spring Boot 의존성과 기본 테스트가 있으나 실제 도메인 계층은 없다.

## 주요 용어

- AI: FastAPI 기반 AI 서버 디렉터리
- Backend: Spring Boot 기반 애플리케이션 디렉터리
- STT: 음성을 텍스트로 변환하는 기능
- WebRTC: 브라우저와 서버 사이의 실시간 미디어 통신 후보 기술
- 작업 브랜치: 현재 작업 목적과 Jira 티켓을 연결하는 Git 브랜치

## 미정 또는 추가 논의 필요

- 현재 브랜치의 실험 목표를 공통 제품 아키텍처에 반영할지 여부
- WebRTC signaling과 미디어 수신을 AI 서버에 둘지 Backend에 둘지
- Whisper 실행 방식과 모델 저장·다운로드 정책
- 외부 GPU 서버의 네트워크 노출, HTTPS, STUN/TURN 구성
- FE 컴포넌트·페이지 폴더 구조, 라우팅, 상태 관리, 테스트 전략 (아래 FE 기술 스택 참고)

## FE 기술 스택 (2026-07-23 확인)

FE 개발 인원 2명, VSCode 사용 환경을 전제로 다음 스택을 도입했다.

- React 19, TypeScript, Vite 8
- 스타일링: styled-components (v6, 자체 TS 타입 포함)
- Lint: oxlint (Vite 템플릿 기본 제공)
- Format: Prettier
- 디렉터리: `frontend/`

이 결정은 사용자가 대화에서 직접 지정한 스택이며, 별도 Jira 티켓·의사결정 문서 없이 반영되었다. 컴포넌트·페이지 폴더 구조, 라우팅, 상태 관리, 테스트 전략은 아직 정해지지 않았다.

## BE-004 온보딩 구현 상태 (2026-07-27)

- Backend에 실명, 8개 프로필 이미지 중 하나, 학생·선생 역할을 저장하는 온보딩 API가 구현되었다.
- 선생 역할은 5글자 교사 인증코드의 존재 여부, 만료 시각, 사용 한도를 검증한다.
- 온보딩 상태 조회를 제공하고, 미완료 사용자의 일반 `/api/**` 접근을 차단한다.
- BE-003 OAuth 연동 전까지 개발용 `X-Dummy-User-Id` 헤더로 사용자를 식별한다.
- 개발용 더미 사용자는 `user_id=1`, 교사코드는 `TCH01`이며 환경변수로 더미 기능을 비활성화할 수 있다.
