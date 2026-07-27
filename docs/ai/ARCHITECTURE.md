# 아키텍처

## 현재 기술 스택

코드와 빌드 파일에서 확인되는 기술은 다음과 같다.

- AI: Python, FastAPI, Uvicorn
- Backend: Java 17, Spring Boot 4.0.7, Gradle Wrapper
- Backend 의존성: JPA, Spring Security, validation, MVC, WebSocket, PostgreSQL JDBC
- FE: React 19, TypeScript, Vite 8, styled-components, oxlint, Prettier
- 컨테이너: AI, Backend, FE Dockerfile과 개발용 Docker Compose
- 테스트: AI 테스트 디렉터리 없음, Backend JUnit 기반 context load 테스트 1개, FE 테스트 도구 미도입

의존성이 선언되어 있다는 사실만으로 해당 기능이 구현되었다고 보지 않는다.

## 애플리케이션 구성

```mermaid
flowchart LR
    FE[FE React+Vite\n초기 골격, 화면 미구현]
    AI[AI FastAPI\n/ 및 /health]
    BE[Backend Spring Boot\n초기 엔트리포인트]
    DB[(PostgreSQL 개발 스키마 + Docker init)]
    FE -. 미구현 .-> AI
    FE -. 미구현 .-> BE
    BE -. 실제 연동 미확인 .-> AI
    BE -. 설정·엔티티·저장 로직 미확인 .-> DB
```

현재 실제로 확인되는 데이터 흐름은 AI health endpoint와 Backend 애플리케이션 기동, FE 정적 개발 서버 기동뿐이다. FE-Backend/AI 통신, 데이터 저장, WebRTC, STT 흐름은 구현되어 있지 않다.

## 주요 디렉터리

```text
AI/
├── main.py
├── requirements.txt
├── Dockerfile
└── AGENTS.md

backend/
├── build.gradle
├── settings.gradle
├── gradlew*
└── src/
    ├── main/java/com/ssafy/MalhaeBom/MalhaeBomApplication.java
    ├── main/resources/application.properties
    └── test/java/com/ssafy/MalhaeBom/MalhaeBomApplicationTests.java

frontend/
├── index.html
├── package.json
├── vite.config.ts
├── .oxlintrc.json
├── .prettierrc.json
├── .editorconfig
├── .vscode/extensions.json
└── src/
    ├── main.tsx
    ├── App.tsx
    └── styles/
        ├── theme.ts
        ├── GlobalStyle.ts
        └── styled.d.ts

docs/ai/
└── decisions/
```

## 계층과 책임

- AI `main.py`: 현재 FastAPI 애플리케이션 생성과 health endpoint만 담당한다.
- Backend `MalhaeBomApplication`: Spring Boot 애플리케이션 시작만 담당한다.
- FE `App.tsx`/`main.tsx`: React 앱 부트스트랩과 `ThemeProvider`/`GlobalStyle` 적용만 담당한다. 실제 화면, 라우팅, API 연동은 구현되어 있지 않다.
- 공통 계층: `common/response`가 API 응답 형식을, `common/exception`이 공통 오류 코드와 전역 예외 처리를 담당한다.
- Controller, Service, Repository, 도메인 DTO, Entity 계층: 현재 구현을 확인할 수 없다.
- WebSocket과 Security: 의존성은 선언되어 있지만 실제 설정·핸들러 구현은 확인되지 않는다.

## 데이터베이스와 저장소

Backend에 PostgreSQL JDBC와 JPA 의존성이 선언되어 있다. 초기 데이터 모델은 `data/schema.sql`에 정의되어 있고 `data/Dockerfile`이 PostgreSQL 초기화 스크립트로 포함한다. Compose 실행 시 datasource 접속 정보는 환경변수로 주입된다. 그러나 Entity, Repository, migration과 실제 persistence 로직은 확인되지 않는다.

## 인증과 권한

Spring Security 의존성과 초기 `SecurityFilterChain`이 선언되어 있다. 현재 설정은 Swagger와 초기 API 개발을 위해 모든 요청을 허용하며, 사용자 모델과 실제 인증·권한 검사는 BE-003 범위에서 구현해야 한다.

## 외부 서비스와 API

현재 코드에서 외부 서비스 호출이나 Backend-AI API 계약은 확인되지 않는다. AI API는 `/`와 `/health` health endpoint만 제공한다.

## 변경 시 주의할 경계

- AI의 FastAPI 엔트리포인트에 모델 추론과 무거운 작업을 무계획으로 직접 추가하지 않는다.
- Backend 의존성만 보고 DB·인증·WebSocket 계약을 확정하지 않는다.
- WebRTC·STT·FE를 추가할 때 Backend와 AI의 책임 및 signaling 위치를 먼저 결정한다.
- 미성년자의 음성·STT·평가 데이터를 저장하거나 전송하는 경우 권한·보관·비식별화 정책을 먼저 확인한다.

## 현재 기술적 제약

- FE는 초기 골격만 있고 실제 화면·라우팅·API 연동이 없다.
- AI requirements에 Whisper와 WebRTC 의존성이 없다.
- 운영 네트워크·HTTPS·STUN/TURN 구성은 저장소에서 확인되지 않는다.
- DB·인증·Backend-AI API의 실제 계약이 없다.

## 개발용 Docker Compose 토폴로지

개발 환경에서는 루트의 `docker-compose.yaml`이 다음 컨테이너를 함께 실행한다.

```mermaid
flowchart LR
    Browser[브라우저]
    FE[frontend\nNode 24 + Vite\n:5173]
    BE[backend\nJava 17 + Spring Boot\n:8080]
    AI[ai\nFastAPI + Uvicorn\n:8000]
    DB[(postgres\nPostgreSQL 16\n:5432)]

    Browser --> FE
    Browser -. 현재 API 연동 미구현 .-> BE
    Browser -. 현재 API 연동 미구현 .-> AI
    BE -->|postgres:5432| DB
```

`postgres`는 Backend의 개발용 기동 환경을 제공하며 빈 volume을 처음 초기화할 때 `data/schema.sql`을 실행한다. 초기 스키마가 추가되었다고 해서 Entity, Repository, migration 또는 실제 persistence 기능이 구현된 것은 아니다.

컨테이너 간 통신에서는 Compose 서비스명인 `postgres`를 사용하고, 브라우저에서 접근하는 FE·Backend·AI 포트는 호스트의 `localhost`를 사용한다. 현재 Backend-AI API 계약과 FE API 연동은 구현 범위에 포함하지 않는다.

## Backend 온보딩 모듈

`onboarding` 모듈은 Controller, Service, DTO, 교사 인증코드 Entity·Repository를 담당한다.
`user` 모듈은 사용자 Entity·Repository와 역할을 담당한다. 온보딩 완료 여부는 사용자의
실명, 프로필 이미지, 역할이 모두 저장되었는지로 판단한다.

현재 사용자 식별은 BE-003의 OAuth 구현을 기다리는 임시 경계인
`CurrentUserIdProvider`를 통한다. 개발 환경 구현은 `X-Dummy-User-Id` 헤더를 읽으며,
OAuth 도입 시 이 구현만 인증 Principal 기반 구현으로 교체한다.
