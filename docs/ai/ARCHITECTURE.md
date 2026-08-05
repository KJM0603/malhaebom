# 아키텍처

## 현재 기술 스택

코드와 빌드 파일에서 확인되는 기술은 다음과 같다.

- AI: Python, FastAPI, Uvicorn
- Backend: Java 17, Spring Boot 4.0.7, Gradle Wrapper, LiveKit Server SDK
- Backend 의존성: Spring Data JPA, validation, MVC, WebSocket, PostgreSQL JDBC, springdoc OpenAPI
- FE: React 19, TypeScript, Vite 8, styled-components, oxlint, Prettier
- 컨테이너: AI, Backend, FE Dockerfile과 개발용 Docker Compose
- 테스트: AI pytest 기반 계약·GMS mock 테스트, Backend JUnit 기반 그룹·공통 계층·context 테스트, FE 테스트 도구 미도입

의존성이 선언되어 있다는 사실만으로 해당 기능이 구현되었다고 보지 않는다.

## 애플리케이션 구성

```mermaid
flowchart LR
    FE[FE React+Vite\nSTOMP 대기실 + 실제 토론 화면]
    AI[AI FastAPI\nAI-001 jobs + GMS background transcription]
    GMS[SSAFY GMS\nWhisper API]
    BE[Backend Spring Boot\n토론 상태 엔진 + LiveKit 제어]
    LK[LiveKit SFU\nlocal Docker service]
    DB[(PostgreSQL 개발 스키마 + Docker init)]
    FE -->|Bearer REST + STOMP snapshot| BE
    BE -->|recorder lifecycle + transcript manifest| AI
    BE -->|그룹 저장·가입| DB
    BE -->|join JWT + Room Service mute/unmute| LK
    FE -->|Room.connect + media publish/subscribe| LK
    AI -->|multipart audio + whisper-1| GMS
```

현재 AI의 전사 흐름은 `Backend state event -> LiveKit Python recorder -> transcript별 private WAV -> GMS Whisper -> Backend callback`이다. Backend PostgreSQL이 전사 결과의 권위 있는 저장소이며 AI의 job과 피드백 입력용 context는 현재 프로세스 메모리에만 보관한다. 내구성 있는 작업 큐와 AI context DB 저장은 포함하지 않고 MinIO와 `audio_key`는 사용하지 않는다. LiveKit track이 일시적으로 끊겨도 현재 turn과 writer를 유지해 같은 participant identity의 재접속 오디오를 같은 `recording_id`에 이어 쓰며, 단계 종료 시 프레임이 전혀 없는 turn만 `TRACK_NO_AUDIO`로 실패 처리한다.

Backend의 recorder activate 요청은 토론 주제·형식과 각 발언의 transcript/user/stage/team/role을 포함한다. AI는 세션을 `ARMED`로 바꾸기 전에 이 manifest로 process-local `debate_context_store`를 멱등 생성한다. 저장 계층은 `debate_id -> team_id -> user_id -> utterance_id`이며, 생성 시 발언 `content`는 비어 있고 `PENDING` 상태다. 발언 transition은 context를 먼저 검증하고 writer 경계 처리가 성공한 뒤 시작·종료 시각과 토론 `ENDED` 상태를 기록한다. Backend가 callback을 수락한 뒤에만 `PROCESSING`, `COMPLETED` 또는 `FAILED`와 text/language/model/failure code를 투영한다. 토론 종료보다 늦게 도착한 terminal callback도 저장할 수 있다. 같은 manifest의 재전송은 재사용하고 아직 처리하지 않은 발언의 새 recording ID만 갱신하며, 메타데이터나 terminal 결과 충돌은 fail-closed로 거부한다. Backend가 transition 전달 실패를 확정하고 `RECORDER_DELIVERY_FAILED`로 cancel하면 아직 STT를 시작하지 않은 발언도 같은 실패 상태로 투영한다. `POST /debate-contexts`는 AI-001 수동·테스트 호환 경로로 유지하며 실제 recorder 토론과 중복 사전 생성하지 않고, recorder 발언은 수동 STT 경로로 수정할 수 없다. 평가 요청과 피드백 생성은 이 흐름에서 시작하지 않는다.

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
    ├── main/java/com/ssafy/MalhaeBom/livekit/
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
- AI recorder 모듈: LiveKit audio-only subscription과 transcript별 WAV artifact를 관리한다.
- AI `app/clients/gms.py`: GMS API 호출과 provider 응답을 내부 text 결과로 변환한다.
- AI `app/services/transcription.py`: 오디오 검증과 GMS 전사 pipeline을 담당한다.
- AI `app/services/jobs.py`: in-memory job 상태 전이와 background 전사 실행을 담당한다.
- AI `app/api/debate_contexts.py`: 토론 컨텍스트 사전 생성·조회·상태 전이를 담당한다.
- AI `app/stores/debate_context.py`: 토론 세션별 전사·리포트·feedback context를 process-local map으로 보관한다.
- Backend `MalhaeBomApplication`: Spring Boot 애플리케이션 시작만 담당한다.
- Backend `livekit`: 토론방 ID 기반 LiveKit room 이름과 발행 불가 bootstrap join JWT를 생성한다. 실제 참가자가 연결된 뒤 현재 Redis 역할을 다시 검증해 해당 연결의 publish 권한을 활성화하고, Room Service로 단계별 audio/video mute 상태를 제어한다. 첫 참가자 접속에 의한 room 자동 생성만 사용하며 RoomService create/delete API는 호출하지 않는다. 개발용 Controller는 더미 인증 모드에서만 노출된다.
- Backend `LiveKitDevController`: `X-Dummy-User-Id`와 요청의 토론방·참가자 유형으로 개발용 join token 응답을 만든다. 토론방 존재·권한 검증은 이 개발 범위에 포함하지 않는다.
- FE `App.tsx`/`main.tsx`: React 앱 부트스트랩과 라우팅을 담당한다. `/rooms/:roomId/lobby`와 `/rooms/:roomId/debate`는 공통 STOMP snapshot·인증된 LiveKit 연결을 사용하고, `/dev/livekit`은 독립 미디어 검증용으로 유지한다.
- 공통 계층: `common/response`의 `ApiResponseBodyAdvice`가 Controller 성공 응답을 공통 형식으로 감싸고, `common/exception`이 공통 오류 코드와 전역 예외 처리를 담당한다. 이미 `ApiResponse`인 오류 응답과 Swagger/OpenAPI 응답은 Advice가 다시 감싸지 않는다.
- 그룹 계층: `group/controller`가 HTTP 요청을 받고, `group/service`가 생성·가입 규칙을 처리하며, `group/repository`의 Spring Data JPA Repository가 `learning_group`·`group_member`를 저장한다.
- 인증 연결: 카카오 인증 코드는 Backend에서 카카오 Token·User Info API로 교환한다. Backend는 자체 Access JWT와 회전형 Refresh Token을 발급하며 Refresh Token은 SHA-256 해시만 DB에 저장한다. `auth/CurrentUserIdProvider`가 검증된 JWT의 `sub`를 사용자 ID로 연결한다. 개발 환경에서는 설정에 따라 `DummyCurrentUserIdProvider`를 사용할 수 있다.
- Backend WebSocket은 `/topic/debate-rooms/{debateRoomId}/state`에서 대기실·토론 진행 상태 snapshot을 STOMP 이벤트 envelope로 broadcast한다. SockJS HTTP handshake는 열어 두되 STOMP `CONNECT`에서 운영 Bearer JWT 또는 개발용 `X-Dummy-User-Id`를 검증하고, `SUBSCRIBE`·`SEND`에서는 활성 사용자이면서 해당 토론방 그룹의 소유자·구성원인 경우에만 방 destination에 접근하도록 제한한다. 허용 origin은 `WEBSOCKET_ALLOWED_ORIGIN_PATTERNS`로 관리한다.
- `DebateStartService`는 방장 시작 요청 시 Redis 대기실의 역할 배정을 방별 불변 snapshot인 `debate_role_definition`, `debate_room_role`, `debate_transcript`로 사전 기록하고 Redis 상태를 5초 `PREPARING`으로 초기화한다. 대기실 변경·시작·단계 전환·미디어 재동기화는 같은 방 단위 striped lock을 공유해 단일 Backend 안에서 Redis read-modify-save를 직렬화한다. 시작·단계 전환은 LiveKit 정책을 선반영한 뒤 RDB transaction commit이 끝난 후 Redis 상태를 저장하고 이벤트를 발행한다. RDB commit 또는 Redis 저장이 실패하면 이전 LiveKit 정책으로 보상하며, 시작 재시도에서는 기존 snapshot이 모두 `PENDING`인 경우에만 이전 역할·전사 행을 정리하고 현재 Redis 배정으로 다시 만든다. `DebateStateScheduler`의 500ms hot path는 `debate:schedule:stage-deadline` ZSET에서 만료 후보 방을 batch 조회하고, 방 lock 안에서 권위 있는 `DebateRoomSession`의 상태와 실제 deadline을 재검증한 뒤 `DebateStateMachine`으로 전환한다. stale 후보는 현재 deadline으로 덮어쓰거나 제거하고, 자동 전환 실패는 최대 5초 backoff 시각으로 score를 미룬다. 별도의 60초 integrity scan은 전체 session ID와 stage ZSET member를 비교해 누락·오염된 파생 인덱스만 복구하며 LiveKit 제어를 호출하지 않는다. `DebateMediaReconcileScheduler`는 `debate:schedule:media-reconcile` ZSET의 due room만 1초마다 최대 100개 조회해 기본 5초 간격으로 현재 LiveKit 정책을 재적용한다. 최초 reconcile 시각은 room ID 기반으로 5초 구간에 분산하고, 실패는 최대 5초 backoff하며, 종료·삭제·stale 세션은 인덱스에서 제거한다. stage deadline과 외부 LiveKit 호출이 서로 같은 scheduler thread를 점유하지 않도록 Spring scheduling pool 기본값은 2로 둔다. Redis session hash는 마지막 저장 후 6시간 TTL을 사용한다. 실행 중인 Backend는 keyspace expiration event로 repository 인덱스를 정리한다. `DebateControlExecutor`는 참가자별 LiveKit audio/video mute 상태를 최대 3회 재시도한다. 시작 전 미접속은 시작 실패로 처리하고, 진행 중 이탈만 확인된 참가자는 3회 후 제어 대상에서 제외해 다음 단계로 진행한다. 실제 track 제어 실패는 이전 Redis 상태를 유지하며 자동 전환과 주기적 미디어 재조정은 room별 backoff를 적용한다. 현재 scheduler와 striped lock은 단일 Backend 프로세스 기준이며 완전한 재시작 복구·다중 replica 분산 lock은 후속 범위다.

## 데이터베이스와 저장소

Backend에 Spring Data JPA와 PostgreSQL JDBC 의존성이 선언되어 있다. 현재 DB 스키마 기준은 Backend JPA Entity이며, 자세한 초기화·검증 절차는 `docs/DB_SCHEMA_GUIDE.md`를 따른다.

## 인증과 권한

인증은 기본적으로 fail-closed이며 `DUMMY_AUTH_ENABLED`를 생략하면 운영 JWT 모드로 기동한다. JWT 모드에서는 32바이트 이상의 `JWT_SECRET`이 없으면 기동에 실패하고 Spring Security Resource Server가 `Authorization: Bearer`의 서비스 JWT를 검증한다. prod Compose는 `DUMMY_AUTH_ENABLED=false`를 고정한다. 로그인은 `POST /api/auth/kakao/login`, 갱신은 `POST /api/auth/refresh`, 로그아웃은 `POST /api/auth/logout`을 사용한다. 신규 사용자는 `ROLE_NO_INFO`로 생성되며 온보딩에서 학생·교사 역할을 선택한다. 온보딩 인터셉터와 그룹 서비스가 각각 온보딩 완료 및 역할별 접근을 검증한다. 개발 모드의 더미 인증은 `DUMMY_AUTH_ENABLED=true`로 명시했을 때만 활성화한다.

회원 탈퇴 시 기존 사용자 행과 토론·리포트 참조는 보존하되 `kakao_id` 연결을 해제한다. 같은 카카오 계정으로 다시 로그인하면 새로운 `ROLE_NO_INFO` 사용자 행을 생성하므로 이전 계정 데이터와 분리된 상태에서 온보딩부터 다시 진행한다. 과거 버전에서 탈퇴 사용자에게 `kakao_id`가 남아 있는 경우 로그인 과정에서 연결을 해제한 뒤 같은 방식으로 신규 사용자를 생성한다.

카카오 프로필 닉네임은 검증된 실명으로 저장하지 않고 로그인 응답의 `suggestedName`으로만 제공한다. FE는 이를 온보딩 실명 입력란의 기본값으로 사용할 수 있으며, 최종 `real_name`은 사용자가 온보딩 요청으로 확인·제출한 값이다.

카카오 이메일 동의값이 제공되면 신규 사용자의 `email`에 저장하고 기존 사용자의 대체 이메일도 로그인 시 최신 동의값으로 갱신한다. 이메일이 제공되지 않으면 로그인 자체를 막지 않고 카카오 ID 기반 내부 대체 이메일을 유지한다.

## 외부 서비스와 API

현재 Backend에서 확인되는 도메인 API는 다음과 같다.

- `POST /api/groups`: 교사 그룹 생성
- `POST /api/groups/join`: 학생의 4자리 초대코드 가입
- `GET /api/groups/managed`: 교사의 관리 그룹 목록 조회
- `GET /api/groups/participating`: 학생의 참여 그룹 목록 조회
- `GET /api/groups/{groupId}/students?keyword=&page=0&size=10`: 관리 그룹 학생 목록과 이름 필터, 페이징, 사용자별 최근 평가 요약 조회
- `GET /api/groups/{groupId}/students/{studentId}`: 관리 그룹 학생 상세와 최근 평가 요약 조회
- `GET /api/users/me/student-profile`: 학생 본인의 전체 평가와 참여 토론 이력 조회
- `GET /api/users/me/debates/{debateRoomId}`: 학생 본인의 토론별 개인 평가·발언·발언 AI 리포트 조회
- `GET /api/groups/{groupId}/students/{studentId}/profile`: 교사가 관리 학생의 전체 평가와 해당 그룹 토론 이력 조회
- `GET /api/groups/{groupId}/students/{studentId}/debates/{debateRoomId}`: 교사가 관리 학생의 토론 상세 조회
- `GET /api/groups/{groupId}/help-requests?page=0&size=10`: 교사가 관리 그룹의 학생 호출 기록을 최신순으로 조회
- `POST /api/debate-rooms/{debateRoomId}/help-requests`: 참여 학생의 호출 기록과 그룹 관리자 알림 저장
- `GET /api/notifications?page=0&size=20`: 현재 교사의 알림 목록 조회
- `GET /api/notifications/unread-count`: 현재 교사의 읽지 않은 알림 개수 조회
- `PATCH /api/notifications/{notificationId}/read`: 현재 교사 소유 알림 읽음 처리
- `GET /api/notifications/stream`: 커밋 완료된 호출을 대상 교사에게 전달하는 SSE 연결

S15P11A605-186의 학생 목록·상세 API는 요청 교사가 해당 그룹의 `owner_user_id`인지 먼저 검증한다. 다른 교사의 그룹에는 `403`을 반환하며, 그룹에 속하지 않은 학생 상세에는 `404`를 반환한다. 학생 목록은 0부터 시작하는 페이지 번호와 기본 10명 크기를 사용하고 이름 오름차순으로 정렬한다. 페이지 크기는 1~100만 허용한다. 최근 평가 요약은 ERD v1.5에 따라 `individual_report → ai_report → debate_room`으로 그룹을 제한하고 `individual_report.user_id`로 학생을 제한한 뒤 생성 시각이 가장 최근인 1건을 사용한다. 목록의 참여 토론 수는 해당 그룹에서 학생에게 역할이 배정된 서로 다른 토론방 수로 계산한다. 최신 개인 리포트의 `ai_report_criterion`은 `criterionCode`, 원본 `speechScore`, 화면 표시용 숫자 `score`를 제공한다.

개인 평가 기준은 `P1` 주장·근거, `P2` 상대 이해·대응, `P3` 역할·팀 기여, `P4` 명료·존중으로 해석한다. 화면 표시 점수는 `잘함=3`, `부분수행=2`, `개선필요=1`, `판단불가=0`으로 변환한다.

S15P11A605-195의 학생 마이페이지는 최신 `user_ai_report` 1건과 `debate_room_role → debate_room` 참여 토론을 최신순으로 제공한다. 한 사용자가 같은 토론에서 여러 역할을 맡을 수 있으므로 이력 목록은 `debateRoomId`별 한 건으로 표시하고, 상세에서는 해당 사용자의 모든 역할에 연결된 transcript를 `spokenAt` 순으로 합친다. 토론별 평가는 `individual_report → ai_report_criterion`, 발언 상세는 `debate_transcript → transcript_ai_report → ai_report_criterion` 경로를 사용한다. 학생 본인은 자신의 데이터만 조회하고, 교사는 소유 그룹의 그룹원과 해당 그룹 토론만 조회한다. `help_request_log` 조회도 토론방의 그룹이 요청 교사의 소유 그룹인지 검증하며 `created_at` 내림차순으로 페이지 처리한다.

LiveKit은 로컬·dev·prod Compose 서비스로 실행된다. `LIVEKIT_URL`은 브라우저가 접속할 공개 `ws://` 또는 `wss://` URL이고 `LIVEKIT_MANAGEMENT_URL`은 Backend 컨테이너가 Room Service에 접속할 내부 URL이다. HTTPS 배포에서는 Nginx의 `/rtc`가 LiveKit signaling으로 프록시되고 WebRTC media TCP/UDP 포트는 호스트에서 직접 수신한다. 실제 join token은 `POST /api/debate-rooms/{debateRoomId}/livekit/token`에서 활성 사용자와 `debate_room.group_id`의 소유자·구성원 여부를 확인한 뒤 참가자·관전자 모두 publish 불가로 발급한다. 연결 후 참가자만 `POST /api/debate-rooms/{id}/livekit/activate`를 호출하며, Backend는 현재 Redis 역할과 `WAITING`·`PREPARING`·`IN_PROGRESS` 상태를 다시 확인해 그 연결의 publish 권한을 활성화한다. activate 또는 reconcile 성공 시 해당 방을 저빈도 media reconcile 인덱스에 등록한다. 실제 참여자는 시작 전 서버 미디어 제어가 가능하도록 local track을 muted 상태로 먼저 publish한다. `WAITING`은 reconcile 뒤 참여자 track을 unmute하고, `PREPARING`은 모두 mute하며, `IN_PROGRESS`는 현재 발언자만 unmute한다. FE의 방 단위 runtime provider는 대기실에서 토론 화면으로 이동할 때 STOMP와 LiveKit 연결을 유지한다. 최초 연결·새 track publish·LiveKit 재연결 뒤 `POST /api/debate-rooms/{id}/livekit/reconcile`을 호출해 새 track SID에 현재 정책을 다시 적용한다. 참가자에서 관전자로 전환할 때는 Backend가 현재 LiveKit 연결의 publish 권한을 회수한 뒤 Redis 역할을 저장한다. `LiveKitControlService`는 audio/video 트랙만 mute/unmute하고, `LiveKitTrackRegistry`는 participant·track SID를 Redis에 6시간 보관한다. API Key와 Secret은 Backend 환경변수로만 주입하고, Frontend는 응답 토큰으로 LiveKit에 직접 접속한다.

AI API는 `/`, `/health`와 다음 AI-001 endpoint를 제공한다.

- `POST /internal/ai/v1/recording-sessions/prepare`
- `POST /internal/ai/v1/recording-sessions/{session_id}/activate`
- `POST /internal/ai/v1/recording-sessions/{session_id}/transition`
- `POST /internal/ai/v1/recording-sessions/{session_id}/cancel`
- `POST /internal/ai/v1/debate-contexts`
- `GET /internal/ai/v1/debate-contexts/{debate_id}`
- `PATCH /internal/ai/v1/debate-contexts/{debate_id}/status`
- `POST /internal/ai/v1/evaluations`
- `POST /internal/ai/v1/growth-evaluations`
- `GET /internal/ai/v1/jobs/{jobId}`
- `POST /internal/ai/v1/jobs/{jobId}/retry`

평가 생성은 공개 화면 API가 아니라 Backend와 AI 사이의 내부 처리다. 각 STT 완료
callback이 커밋된 뒤 Backend가 해당 토론방의 모든 발언이 종결됐는지 확인하고,
RabbitMQ `malhaebom.evaluation` exchange의 `evaluation.request.q`로 평가 요청을
발행한다. AI의 aio-pika consumer가 요청을 처리해 `evaluation.result.q`로 결과를
발행하고, Backend 결과 리스너가 검증을 마친 결과만 `team_report`,
`individual_report`, `ai_report_criterion`, `transcript_ai_report`,
`final_report`에 저장한다. 개인 리포트가 2건 이상인 학생은 최근 5건까지를
`growth.request.q`로 전달하고 `user_ai_report`에 공개 문단과 내부 감사 JSON을
`growth-policy-v2`로 함께 저장한다. 큐는 모두 durable이고 소비 실패는 재시도 후
같은 routing key의 DLQ로 보낸다. 결과 메시지는 재전달될 수 있으므로 Backend
소비는 `final_report` 존재·방 삭제 검사로 멱등 처리한다. AI의 개인 평가는
사용자별로 병렬 실행된다. REST `/evaluations`·`/growth-evaluations`·job 조회는
수동·테스트 경로로 유지한다. 자세한 근거는
`docs/ai/decisions/S15P11A605-294-rabbitmq-evaluation-pipeline.md`를 참고한다.

개인 발언별 피드백은 전체 발언에 일괄 생성하지 않는다. v1.11 주요 발언 정책에 따라
인사·추임새·단순 동의·STT 조각·무관 발언·내용 변화 없는 반복을 제외하고, 핵심
주장·근거·상호작용·역할 행동 또는 교육적 가치가 있는 발언만 참여자별 최대 2~5개
선정한다. 전체 원문은 `debate_transcript`에 유지하고 선정된 발언에만
`transcript_ai_report`를 저장한다.

전사 요청은 다음 GMS endpoint로 전달된다.

```text
https://gms.ssafy.io/gmsapi/api.openai.com/v1/audio/transcriptions
```

전사 job은 recorder가 생성한 private WAV artifact를 읽어 다음 GMS endpoint로 전달한다.

```text
https://gms.ssafy.io/gmsapi/api.openai.com/v1/audio/transcriptions
```

GMS 인증은 `Authorization: Bearer ${GMS_KEY}`이며, GMS key·오디오 원문·provider 응답 원문은 로그나 저장소에 기록하지 않는다.

## 변경 시 주의할 경계

- AI의 FastAPI 엔트리포인트에 모델 추론과 무거운 작업을 무계획으로 직접 추가하지 않는다.
- Backend 의존성만 보고 DB·인증·WebSocket 계약을 확정하지 않는다.
- WebRTC 미디어와 signaling은 LiveKit SFU가 담당하고, Backend는 LiveKit join token 서명과 토론 상태에 따른 audio/video track mute 제어를 담당한다. 단계 전환 때 publish 권한을 회수하지 않으므로 프론트의 재연결·재발행은 필요하지 않다. 개발 테스트 페이지와 `/rooms/:roomId/debate` 실제 토론 화면은 인증된 토큰·track 이벤트를 사용하며 STT 연결은 별도 범위다.
- 미성년자의 음성·STT·평가 데이터를 저장하거나 전송하는 경우 권한·보관·비식별화 정책을 먼저 확인한다.

## 현재 기술적 제약

- FE에는 `/dev/livekit` 개발 테스트 페이지와 `/rooms/:roomId/debate` 실제 토론 화면이 있으며, 실제 화면은 `/api/debate-rooms/{id}/livekit/token`·`activate`·`reconcile`과 STOMP 상태 snapshot을 사용한다.
- AI requirements에 Whisper와 WebRTC 의존성이 없다.
- 운영 네트워크·HTTPS·STUN/TURN 구성은 저장소에서 확인되지 않는다.
- Backend-AI 평가·성장 경로는 RabbitMQ durable queue로 연결되어 있고, recorder lifecycle과 STT callback은 내부 서비스 토큰 기반 HTTP를 유지한다. AI의 REST job store는 수동·테스트 경로 전용으로 여전히 process-local이다. DLQ에 쌓인 메시지의 재구동 정책은 별도 논의가 필요하다.

## 개발용 Docker Compose 토폴로지

개발 환경에서는 루트의 `docker-compose.yaml`이 다음 컨테이너를 함께 실행한다.

```mermaid
flowchart LR
    Browser[브라우저]
    FE[frontend\nNode 24 + Vite\n:5173]
    BE[backend\nJava 17 + Spring Boot\n:8080]
    AI[ai\nFastAPI + Uvicorn\n:8000]
    DB[(postgres\nPostgreSQL 16\n:5432)]
    LK[LiveKit SFU\n:7880/:7881/:7882]

    Browser --> FE
    Browser -. Swagger 헤더 사용자 식별·그룹 API .-> BE
    Browser -. Swagger·health 확인 .-> AI
    BE -->|postgres:5432| DB
    BE -.->|token signing config| LK
    Browser -->|ws://localhost:7880| LK
    AI -->|LiveKit audio-only subscription| LK
    AI -->|private WAV multipart + whisper-1| GMS
    BE -->|recorder HTTP + X-Recorder-Token| AI
    AI -->|result callback + X-AI-Callback-Token| BE
```

`postgres`는 Backend의 개발용 기동 환경을 제공한다. 스키마 기준은 Backend JPA Entity와 `docs/DB_SCHEMA_GUIDE.md`이며, 별도 migration 도구는 아직 도입하지 않았다. `X-Dummy-User-Id` 기반 사용자 식별은 OAuth 연동 전 개발 검증용이며, User 팀의 최종 인증 구현으로 교체한다. 개발용 사용자 ID는 `1`과 `2`를 사용하고 역할은 온보딩 API에서 설정한다.

컨테이너 간 통신에서는 Compose 서비스명인 `postgres`를 사용하고, 브라우저에서 접근하는 FE·Backend·AI 포트는 호스트의 `localhost`를 사용한다. AI의 job store는 프로세스 메모리 기반이므로 서버 재시작 후 작업 복구와 분산 worker는 제공하지 않는다.

## Backend 온보딩 모듈

`onboarding` 모듈은 Controller, Service, DTO, 교사 인증코드 Entity·Repository를 담당한다.
`user` 모듈은 사용자 Entity·Repository와 역할을 담당한다. 온보딩 완료 여부는 사용자의
실명, 프로필 이미지, 역할이 모두 저장되었는지로 판단한다.

현재 사용자 식별은 BE-003의 OAuth 구현을 기다리는 임시 경계인
`CurrentUserIdProvider`를 통한다. 개발 환경 구현은 `X-Dummy-User-Id` 헤더를 읽으며,
OAuth 도입 시 이 구현만 인증 Principal 기반 구현으로 교체한다.

온보딩 완료 요청의 역할은 학생·교사만 허용한다. 관리자 역할은 운영 인증 또는 관리 경계에서 부여되는 값이므로 온보딩 요청 DTO에는 노출하지 않고, 상태 응답에서는 기존 관리자 계정을 표현할 수 있도록 `ADMIN`을 제공한다.

## Backend ERD 도메인 구조 (2026-07-29)

Backend의 평가·누적 리포트 JPA 모델은 ERD v1.7을 기준으로 하며, 그 밖의 기존
테이블 설명은 `docs/DB_SCHEMA_GUIDE.md`의 v1.5 기준을 유지한다.

- `user`, `onboarding`, `group`: 사용자, 교사 인증 코드, 학습 그룹과 그룹 구성원
- `debate`: 토론방, 토론 역할 정의·배정, 발언 기록
- `report`: 공통 AI 리포트, 팀·개인·최종 리포트, 평가 기준, 발언별 AI 리포트, 사용자 AI 리포트
- `notification`: 사용자 알림
- `support`: 도움 요청 이력
- `moderation`: 금칙어

모듈 간 FK는 기존 서비스의 쓰기 경계를 유지하기 위해 `Long` 식별자 필드를 보존하고, 같은 컬럼에 `insertable=false`, `updatable=false`인 읽기 전용 연관관계를 함께 매핑한다. `final_report.debate_room_id`는 토론방과 최종 리포트의 1:1 관계를 보장하는 FK이자 공유 PK로 유지한다. 자세한 근거는 `docs/DB_SCHEMA_GUIDE.md`와 관련 결정 문서를 참고한다.
