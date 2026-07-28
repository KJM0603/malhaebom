# 아키텍처

## 현재 기술 스택

코드와 빌드 파일에서 확인되는 기술은 다음과 같다.

- AI: Python, FastAPI, Uvicorn
- Backend: Java 17, Spring Boot 4.0.7, Gradle Wrapper
- Backend 의존성: Spring Data JPA, validation, MVC, WebSocket, PostgreSQL JDBC, springdoc OpenAPI
- FE: React 19, TypeScript, Vite 8, styled-components, oxlint, Prettier
- 컨테이너: AI, Backend, FE Dockerfile과 개발용 Docker Compose
- 테스트: AI 테스트 디렉터리 없음, Backend JUnit 기반 그룹·공통 계층·context 테스트, FE 테스트 도구 미도입

의존성이 선언되어 있다는 사실만으로 해당 기능이 구현되었다고 보지 않는다.

## 애플리케이션 구성

```mermaid
flowchart LR
    FE[FE React+Vite\n초기 골격, 화면 미구현]
    AI[AI FastAPI\nhealth + file transcription]
    GMS[SSAFY GMS\nWhisper API]
    BE[Backend Spring Boot\n그룹 API + 초기 엔트리포인트]
    DB[(PostgreSQL 개발 스키마 + Docker init)]
    FE -. 미구현 .-> AI
    FE -. 미구현 .-> BE
    BE -. 실제 연동 미확인 .-> AI
    BE -->|그룹 저장·가입| DB
    AI -->|multipart audio + whisper-1| GMS
```

현재 AI의 전사 흐름은 `multipart file -> FastAPI -> GMS Whisper -> text JSON`이다. Backend·Frontend 연동, WebRTC, DB 저장, 작업 큐는 이 기능의 범위에 포함하지 않는다.

## 주요 디렉터리

```text
AI/
├── main.py
├── app/
│   ├── api/transcriptions.py
│   ├── clients/gms.py
│   ├── config.py
│   └── schemas/transcriptions.py
├── requirements.txt
├── requirements-dev.txt
├── tests/
├── Dockerfile
└── AGENTS.md

backend/
├── build.gradle
├── settings.gradle
├── gradlew*
└── src/
    ├── main/java/com/ssafy/MalhaeBom/MalhaeBomApplication.java
    ├── main/resources/application.properties
    ├── main/java/com/ssafy/MalhaeBom/group/
    │   ├── controller/
    │   ├── entity/
    │   ├── dto/
    │   ├── repository/
    │   └── service/
    └── test/java/com/ssafy/MalhaeBom/group/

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

- AI `main.py`: FastAPI 애플리케이션과 health·전사 router를 연결한다.
- AI `app/api/transcriptions.py`: 파일 형식·크기·언어를 검증하고 전사 요청을 처리한다.
- AI `app/clients/gms.py`: GMS API 호출과 provider 응답을 내부 text 결과로 변환한다.
- Backend `MalhaeBomApplication`: Spring Boot 애플리케이션 시작만 담당한다.
- FE `App.tsx`/`main.tsx`: React 앱 부트스트랩과 `ThemeProvider`/`GlobalStyle` 적용만 담당한다. 실제 화면, 라우팅, API 연동은 구현되어 있지 않다.
- 공통 계층: `common/response`의 `ApiResponseBodyAdvice`가 Controller 성공 응답을 공통 형식으로 감싸고, `common/exception`이 공통 오류 코드와 전역 예외 처리를 담당한다. 이미 `ApiResponse`인 오류 응답과 Swagger/OpenAPI 응답은 Advice가 다시 감싸지 않는다.
- 그룹 계층: `group/controller`가 HTTP 요청을 받고, `group/service`가 생성·가입 규칙을 처리하며, `group/repository`의 Spring Data JPA Repository가 `learning_group`·`group_member`를 저장한다.
- 인증 연결: `auth/CurrentUserIdProvider`가 인증 주체와 API 사이의 현재 사용자 ID 경계를 제공한다. 개발 환경에서는 `DummyCurrentUserIdProvider`가 `X-Dummy-User-Id` 헤더를 읽고, 그룹 서비스가 `UserRepository`에서 역할을 확인한다. Swagger는 API Key 보안 스킴으로 이 헤더를 자동 전송한다.
- WebSocket은 의존성만 선언되어 있으며, 더미 헤더 식별은 개발 검증용이므로 OAuth 연동 시 Principal 기반 구현으로 교체한다.

## 데이터베이스와 저장소

Backend에 Spring Data JPA와 PostgreSQL JDBC 의존성이 선언되어 있다. 초기 데이터 모델은 `data/schema.sql`에 정의되어 있고 `data/Dockerfile`이 `schema.sql`을 PostgreSQL 초기화 스크립트로 포함한다. `learning_group.group_id`는 PostgreSQL Identity와 JPA `GenerationType.IDENTITY`로 생성된다. Compose 실행 시 datasource와 더미 사용자 식별 설정은 환경변수로 주입된다.

## 인증과 권한

BE-003 OAuth 연동 전에는 Spring Security 로그인이나 JWT를 사용하지 않는다. `DummyCurrentUserIdProvider`가 `X-Dummy-User-Id` 헤더에서 사용자 ID를 읽고, 온보딩 인터셉터가 온보딩 완료 여부를 확인한다. Swagger의 `dummyUser` 입력값을 `1` 또는 `2`로 바꾸어 개발용 요청자를 전환할 수 있다. 그룹 서비스는 `UserRepository`에서 사용자의 `ROLE_TEACHER`·`ROLE_STUDENT`를 확인해 생성·가입 권한을 판단한다.

## 외부 서비스와 API

현재 Backend에서 확인되는 도메인 API는 다음과 같다.

- `POST /api/groups`: 교사 그룹 생성
- `POST /api/groups/join`: 학생의 4자리 초대코드 가입

AI API는 `/`, `/health`, `POST /internal/ai/v1/transcriptions/file`을 제공한다.

전사 요청은 다음 GMS endpoint로 전달된다.

```text
https://gms.ssafy.io/gmsapi/api.openai.com/v1/audio/transcriptions
```

인증은 `Authorization: Bearer ${GMS_KEY}`이며, GMS key와 오디오 원문은 로그나 저장소에 기록하지 않는다.

## 변경 시 주의할 경계

- AI의 FastAPI 엔트리포인트에 모델 추론과 무거운 작업을 무계획으로 직접 추가하지 않는다.
- Backend 의존성만 보고 DB·인증·WebSocket 계약을 확정하지 않는다.
- WebRTC·STT·FE를 추가할 때 Backend와 AI의 책임 및 signaling 위치를 먼저 결정한다. 현재 STT v1은 GMS 동기 파일 전사만 제공한다.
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
    Browser -. Swagger 헤더 사용자 식별·그룹 API .-> BE
    Browser -. 파일 전사 연동 예정 .-> AI
    BE -->|postgres:5432| DB
    AI -->|HTTPS multipart| GMS
```

`postgres`는 Backend의 개발용 기동 환경을 제공하며 빈 volume을 처음 초기화할 때 `data/schema.sql`을 실행한다. 그룹 모델·JPA Repository와 생성·가입 규칙은 Backend에 구현되어 있으며, 별도 migration 도구는 아직 도입하지 않았다. `X-Dummy-User-Id` 기반 사용자 식별은 OAuth 연동 전 개발 검증용이며, User 팀의 최종 인증 구현으로 교체한다. 개발용 시드는 `user_id=1` 교사와 `user_id=2` 학생을 제공하고, 역할은 온보딩 API에서 설정한다.

컨테이너 간 통신에서는 Compose 서비스명인 `postgres`를 사용하고, 브라우저에서 접근하는 FE·Backend·AI 포트는 호스트의 `localhost`를 사용한다. 현재 Backend-AI API 계약과 FE API 연동은 구현 범위에 포함하지 않는다.

## Backend 온보딩 모듈

`onboarding` 모듈은 Controller, Service, DTO, 교사 인증코드 Entity·Repository를 담당한다.
`user` 모듈은 사용자 Entity·Repository와 역할을 담당한다. 온보딩 완료 여부는 사용자의
실명, 프로필 이미지, 역할이 모두 저장되었는지로 판단한다.

현재 사용자 식별은 BE-003의 OAuth 구현을 기다리는 임시 경계인
`CurrentUserIdProvider`를 통한다. 개발 환경 구현은 `X-Dummy-User-Id` 헤더를 읽으며,
OAuth 도입 시 이 구현만 인증 Principal 기반 구현으로 교체한다.
