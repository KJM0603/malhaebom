# 아키텍처

## 현재 기술 스택

코드와 빌드 파일에서 확인되는 기술은 다음과 같다.

- AI: Python, FastAPI, Uvicorn
- Backend: Java 17, Spring Boot 4.0.7, Gradle Wrapper
- Backend 의존성: Spring Data JPA, validation, MVC, WebSocket, PostgreSQL JDBC, springdoc OpenAPI
- FE: React 19, TypeScript, Vite 8, styled-components, oxlint, Prettier
- 컨테이너: AI, Backend, FE Dockerfile과 개발용 Docker Compose
- 테스트: AI pytest 기반 계약·GMS mock 테스트, Backend JUnit 기반 그룹·공통 계층·context 테스트, FE 테스트 도구 미도입

의존성이 선언되어 있다는 사실만으로 해당 기능이 구현되었다고 보지 않는다.

## 애플리케이션 구성

```mermaid
flowchart LR
    FE[FE React+Vite\n초기 골격, 화면 미구현]
    AI[AI FastAPI\nAI-001 jobs + GMS background transcription]
    GMS[SSAFY GMS\nWhisper API]
    BE[Backend Spring Boot\n그룹 API + 초기 엔트리포인트]
    DB[(PostgreSQL 개발 스키마 + Docker init)]
    FE -. 미구현 .-> AI
    FE -. 미구현 .-> BE
    BE -->|전사 작업 접수·상태 조회| AI
    BE -->|그룹 저장·가입| DB
    AI -->|multipart audio + whisper-1| GMS
```

현재 AI의 전사 흐름은 `Backend JSON request -> 202 job -> MinIO audio_key read -> GMS Whisper -> job result`이다. 작업 상태는 현재 프로세스 메모리에 보관하며, 내구성 있는 작업 큐와 DB 저장은 포함하지 않는다.

Backend가 `POST /debate-contexts`로 토론·팀·사용자·발언 메타데이터를 먼저 등록하면 process-local `debate_context_store`가 이를 보관한다. 저장 계층은 `debate_id -> team_id -> user_id -> utterance_id`이며, 생성 시 발언 `content`는 비어 있고 `PENDING` 상태다. STT 성공 시 기존 발언의 `content`와 `transcription_status`만 갱신하며, order·role·시간 정보는 사전 등록값을 유지한다. 팀 기준 T1~T4, 개인 기준 P1~P4는 컨텍스트 생성 시 기본 생성하고 평가 단계에서 채운다. 요청에 `user_id`가 있으면 이를 사용하고 없으면 AI-001 호환용 `speaker_id`를 사용한다.

## 주요 디렉터리

```text
AI/
├── main.py
├── app/
│   ├── api/health.py, jobs.py, debate_contexts.py
│   ├── clients/audio_source.py, gms.py
│   ├── core/config.py
│   ├── services/jobs.py, transcription.py
│   ├── stores/debate_context.py
│   └── schemas/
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

- AI `app/main.py`: canonical FastAPI app, 공통 응답·오류 처리와 router 등록을 담당한다.
- AI `main.py`: Uvicorn·Docker Compose 호환 진입점으로 `app.main.app`을 노출한다.
- AI `app/api/jobs.py`: AI-001 전사·평가 작업 접수와 job 조회·재시도를 담당한다.
- AI `app/clients/audio_source.py`: MinIO의 `audio_key` object를 제한된 크기로 읽는다.
- AI `app/clients/gms.py`: GMS API 호출과 provider 응답을 내부 text 결과로 변환한다.
- AI `app/services/transcription.py`: 오디오 검증과 GMS 전사 pipeline을 담당한다.
- AI `app/services/jobs.py`: in-memory job 상태 전이와 background 전사 실행을 담당한다.
- AI `app/api/debate_contexts.py`: 토론 컨텍스트 사전 생성·조회·상태 전이를 담당한다.
- AI `app/stores/debate_context.py`: 토론 세션별 전사·리포트·feedback context를 process-local map으로 보관한다.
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

AI API는 `/`, `/health`와 다음 AI-001 endpoint를 제공한다.

- `POST /internal/ai/v1/transcriptions`
- `POST /internal/ai/v1/debate-contexts`
- `GET /internal/ai/v1/debate-contexts/{debate_id}`
- `PATCH /internal/ai/v1/debate-contexts/{debate_id}/status`
- `POST /internal/ai/v1/evaluations`
- `GET /internal/ai/v1/jobs/{jobId}`
- `POST /internal/ai/v1/jobs/{jobId}/retry`

전사 요청은 다음 GMS endpoint로 전달된다.

```text
https://gms.ssafy.io/gmsapi/api.openai.com/v1/audio/transcriptions
```

전사 job은 MinIO bucket의 `audio_key` object를 읽어 다음 GMS endpoint로 전달한다.

```text
https://gms.ssafy.io/gmsapi/api.openai.com/v1/audio/transcriptions
```

GMS 인증은 `Authorization: Bearer ${GMS_KEY}`이며, GMS key·MinIO credential·오디오 원문·provider 응답 원문은 로그나 저장소에 기록하지 않는다.

## 변경 시 주의할 경계

- AI의 FastAPI 엔트리포인트에 모델 추론과 무거운 작업을 무계획으로 직접 추가하지 않는다.
- Backend 의존성만 보고 DB·인증·WebSocket 계약을 확정하지 않는다.
- WebRTC·STT·FE를 추가할 때 Backend와 AI의 책임 및 signaling 위치를 먼저 결정한다. 현재 STT는 AI-001 비동기 작업 계약과 GMS background 전사로 구성된다.
- 미성년자의 음성·STT·평가 데이터를 저장하거나 전송하는 경우 권한·보관·비식별화 정책을 먼저 확인한다.

## 현재 기술적 제약

- FE는 초기 골격만 있고 실제 화면·라우팅·API 연동이 없다.
- AI requirements에 Whisper와 WebRTC 의존성이 없다.
- 운영 네트워크·HTTPS·STUN/TURN 구성은 저장소에서 확인되지 않는다.
- Backend-AI API 계약은 AI-001 범위에서 정의되어 있으나 Backend의 실제 HTTP client 연동은 별도 확인이 필요하다.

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
    Browser -. Swagger·health 확인 .-> AI
    BE -->|postgres:5432| DB
    AI -->|MinIO object read| ObjectStorage[MinIO]
    AI -->|HTTPS multipart + whisper-1| GMS
```

`postgres`는 Backend의 개발용 기동 환경을 제공하며 빈 volume을 처음 초기화할 때 `data/schema.sql`을 실행한다. 그룹 모델·JPA Repository와 생성·가입 규칙은 Backend에 구현되어 있으며, 별도 migration 도구는 아직 도입하지 않았다. `X-Dummy-User-Id` 기반 사용자 식별은 OAuth 연동 전 개발 검증용이며, User 팀의 최종 인증 구현으로 교체한다. 개발용 시드는 `user_id=1` 교사와 `user_id=2` 학생을 제공하고, 역할은 온보딩 API에서 설정한다.

컨테이너 간 통신에서는 Compose 서비스명인 `postgres`를 사용하고, 브라우저에서 접근하는 FE·Backend·AI 포트는 호스트의 `localhost`를 사용한다. AI의 job store는 프로세스 메모리 기반이므로 서버 재시작 후 작업 복구와 분산 worker는 제공하지 않는다.

## Backend 온보딩 모듈

`onboarding` 모듈은 Controller, Service, DTO, 교사 인증코드 Entity·Repository를 담당한다.
`user` 모듈은 사용자 Entity·Repository와 역할을 담당한다. 온보딩 완료 여부는 사용자의
실명, 프로필 이미지, 역할이 모두 저장되었는지로 판단한다.

현재 사용자 식별은 BE-003의 OAuth 구현을 기다리는 임시 경계인
`CurrentUserIdProvider`를 통한다. 개발 환경 구현은 `X-Dummy-User-Id` 헤더를 읽으며,
OAuth 도입 시 이 구현만 인증 Principal 기반 구현으로 교체한다.

온보딩 완료 요청의 역할은 학생·교사만 허용한다. 관리자 역할은 운영 인증 또는 관리 경계에서 부여되는 값이므로 온보딩 요청 DTO에는 노출하지 않고, 상태 응답에서는 기존 관리자 계정을 표현할 수 있도록 `ADMIN`을 제공한다.

## Backend ERD v1.1 도메인 구조 (2026-07-28)

`data/schema.sql`과 Backend JPA 모델은 `v 1.1-snapshot.json`을 기준으로 다음 경계로 구성한다.

- `user`, `onboarding`, `group`: 사용자, 교사 인증 코드, 학습 그룹과 그룹 구성원
- `debate`: 토론방, 토론 역할 정의·배정, 토론 구간, 발언 기록
- `report`: 토론 종합 리포트, 평가 기준, 발언별 AI 리포트, 사용자 AI 리포트
- `notification`: 사용자 알림
- `support`: 도움 요청 이력
- `moderation`: 금칙어

기존 그룹 모듈의 의사결정과 동일하게 모듈 간 FK는 JPA 객체 연관관계가 아닌 `Long` 식별자로 매핑한다. DB의 FK 제약은 `data/schema.sql`에서 유지한다. ERD의 `DATETIME`, `DATETIME(3)`, `LONGTEXT`는 PostgreSQL의 `TIMESTAMP(0)`, `TIMESTAMP(3)`, `TEXT`로 변환한다. `banned` 테이블에 남아 있는 이름과 타입이 없는 `Field` 자리표시자는 유효한 컬럼으로 해석할 수 없어 스키마와 엔티티에서 제외한다.
