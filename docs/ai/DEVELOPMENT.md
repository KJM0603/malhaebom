# 개발 및 검증

아래 명령은 저장소의 현재 파일을 기준으로 정리한 것이다. 실행 환경에 따라 의존성 다운로드나 도구가 필요할 수 있으며, 실제로 실행하지 못한 명령은 성공으로 간주하지 않는다.

## 개발 환경

- AI: Python 3.x, `AI/requirements.txt`
- Backend: Java 17, Gradle Wrapper
- Docker: 서비스별 Dockerfile과 루트 `docker-compose.yaml`을 사용하며 Docker 설치·데몬 가동 여부는 환경별로 확인해야 한다.
- FE: Node.js (개발 확인 환경 v24), `frontend/package.json`. npm으로 관리한다.

## 환경변수

AI 전사 기능은 다음 환경변수를 사용한다. 공통 예시는 `.env.example`에 두며, 실제 GMS key는 `.env`에만 저장한다.

```text
GMS_KEY=<로컬 전용 GMS key>
GMS_EVALUATION_URL=https://gms.ssafy.io/gmsapi/api.openai.com/v1/chat/completions
GMS_EVALUATION_MODEL=gpt-5.4-nano
GMS_EVALUATION_MAX_COMPLETION_TOKENS=8192
GMS_TRANSCRIPTION_URL=https://gms.ssafy.io/gmsapi/api.openai.com/v1/audio/transcriptions
GMS_MODEL=whisper-1
GMS_TIMEOUT_SECONDS=60
MAX_AUDIO_BYTES=26214400

AI_APP_NAME=malhaebom-ai
AI_ENVIRONMENT=local
AI_VERSION=0.1.0
AI_API_PREFIX=/internal/ai/v1
AI_REQUEST_TIMEOUT_SECONDS=30
AI_BACKEND_BASE_URL=http://backend:8080
AI_EVALUATION_ATTEMPT_TIMEOUT_SECONDS=60
AI_EVALUATION_TOTAL_TIMEOUT_SECONDS=300
AI_EVALUATION_MAX_ATTEMPTS=3
AI_EVALUATION_RETRY_BASE_DELAY_SECONDS=0.2
```

Backend의 LiveKit 토큰 Service는 다음 환경변수를 사용한다. API Secret은 `.env`에만 기록한다.

```text
LIVEKIT_NODE_IP=127.0.0.1
LIVEKIT_URL=ws://localhost:7880
LIVEKIT_MANAGEMENT_URL=http://livekit:7880
LIVEKIT_API_KEY=devkey
LIVEKIT_API_SECRET=dev-secret-please-change-1234567890
LIVEKIT_TOKEN_TTL_SECONDS=3600
```

개발용 LiveKit SFU는 `docker-compose.yaml`의 `livekit` 서비스로 실행된다. `LIVEKIT_URL`은 브라우저에 반환할 공개 접속 URL이고, `LIVEKIT_MANAGEMENT_URL`은 Backend가 Room Service를 호출할 내부 URL이다. 첫 참가자가 유효한 join token으로 접속하면 `malhaebom-debate-{debateRoomId}` room이 자동 생성된다. 개발 테스트에서는 Backend의 `/api/dev/livekit/token`이 토큰을 발급하고 Frontend의 `/dev/livekit` 페이지가 해당 토큰으로 접속한다. 이 Controller는 `DUMMY_AUTH_ENABLED=true`일 때만 등록된다.

같은 네트워크의 다른 컴퓨터에서 접속할 때는 `LIVEKIT_NODE_IP`를 LiveKit을 실행하는 호스트의 LAN IPv4로 설정한다. 예를 들어 호스트 주소가 `70.12.247.124`라면 `.env`에 `LIVEKIT_NODE_IP=70.12.247.124`를 설정한 뒤 LiveKit을 재생성해야 한다. 접속 URL은 `ws://70.12.247.124:7880`을 사용한다.

## AI 실행

저장소 루트에서 다음을 실행할 수 있다.

```text
python -m pip install -r AI/requirements.txt
python -m pip install -r AI/requirements-dev.txt
python AI/main.py
```

또는:

```text
cd AI
uvicorn main:app --host 0.0.0.0 --port 8000
```

기본 health 확인:

```text
GET http://localhost:8000/
GET http://localhost:8000/health
```

AI는 로컬 Whisper 모델을 실행하지 않고 recorder가 만든 private WAV를 SSAFY GMS Whisper API로 전달한다. 실제 recorder 경로에서는 Backend가 activate 요청에 `debateRoomId`, `topic`, `format`과 각 발언의 `transcriptId`, `recordingId`, `userId`, `stageOrder`, `team`, `role`을 담는다. AI는 세션을 `ARMED`로 전환하기 전에 이 manifest로 `debate_context_store`를 멱등 생성한다.

다음 컨텍스트 생성 API는 AI-001 수동·테스트 호환 경로다. recorder가 관리하는 같은 토론 ID를 이 API로 먼저 생성하지 않는다.

```text
POST http://localhost:8000/internal/ai/v1/debate-contexts
Content-Type: application/json

{
  "debate_id":"D-001",
  "topic":"학교 휴대폰 사용을 제한해야 한다",
  "teams":[
    {
      "team_id":"AFF",
      "stance":"AFF",
      "users":[
        {
          "user_id":"AFF1",
          "utterances":[
            {"utterance_id":"U001","order":1,"role":"입론자"}
          ]
        }
      ]
    },
    {"team_id":"NEG","stance":"NEG","users":[]}
  ]
}
```

전사는 별도 audio upload API를 사용하지 않는다. Backend가 recorder 세션의 prepare/activate/transition/cancel 요청을 보내고, worker가 발언 종료 시 WAV 생성과 GMS Whisper 요청을 자동 수행한 뒤 Backend callback으로 결과를 전달한다. callback은 Backend가 권위 있는 `DebateTranscript` 상태를 수락한 뒤 AI context에 투영한다. LiveKit track이 일시적으로 끊기면 현재 turn과 writer를 닫지 않으며, 같은 participant identity가 재접속해 보낸 오디오를 동일 `recording_id`에 이어 쓴다. 단계 경계까지 프레임이 전혀 없는 turn만 `TRACK_NO_AUDIO`로 실패 callback하고, 일부 프레임이 있는 turn은 부분 WAV라도 GMS로 전사한다.

```text
curl.exe http://localhost:8000/internal/ai/v1/jobs/{jobId}
curl.exe -X POST http://localhost:8000/internal/ai/v1/jobs/{jobId}/retry
```

저장된 recorder context 확인:

```text
GET http://localhost:8000/internal/ai/v1/debate-contexts/{debateRoomId}
```

GMS key가 없거나 GMS·오디오 원본 요청이 실패하면 job이 `FAILED`가 된다. GMS key와 오디오 원문은 로그나 job 결과에 저장하지 않는다.

context map은 `debate_id`를 최상위 key로 사용하고, `teams[team_id].users[user_id].utterances[utterance_id]`에서 발언을 조회한다. `pro`는 `AFF`, `con`은 `NEG`로 저장한다. transition은 `start_time`, `end_time`과 토론 `ENDED` 상태를 기록한다. STT callback은 `transcription_status`, `content`, `language`, `model` 또는 `failure_code`를 기록하며 토론 종료 뒤 늦게 도착한 terminal 결과도 반영한다. 평가 요청이나 피드백 생성은 자동 실행하지 않는다.

이 context는 단일 FastAPI 프로세스의 메모리에만 있으므로 AI 재시작 시 복구되지 않는다. `ENDED`이고 모든 발언 전사가 terminal인 context는 기본 1시간의 lazy TTL 후 조회·투영 시 정리되며, `START_FAILED`로 시작되지 않은 PENDING context는 즉시 폐기된다. 재시작 복구·다중 replica 공유·피드백 실행 준비 판정은 후속 범위다.

## Recorder 실행

Compose의 AI 서비스가 LiveKit audio-only recorder worker와 FastAPI를 함께 실행한다. Backend→AI 호출은 `RECORDER_BE_TO_AI_TOKEN`, AI→Backend callback은 `RECORDER_AI_TO_BE_TOKEN`으로 분리한다. recorder는 transcript별 private WAV를 만들고 callback ACK 이후 삭제한다.

Python RTC는 `livekit==1.1.13` 기준이다. Backend prepare read timeout(`RECORDER_READ_TIMEOUT_MS`, 기본 35초)은 AI track 준비 timeout(`AI_REQUEST_TIMEOUT_SECONDS`, 기본 30초)보다 길게 둔다. 단계 전환과 전환 실패 후 취소 요청은 별도 connect/read timeout(`RECORDER_TRANSITION_CONNECT_TIMEOUT_MS` 기본 500ms, `RECORDER_TRANSITION_READ_TIMEOUT_MS` 기본 1000ms)과 1회 재시도를 사용해 scheduler와 room lock의 최대 점유 시간을 제한한다. STT job은 concurrency slot을 얻은 뒤 `TRANSCRIBING`을 callback하며 Backend는 그 시점에 watchdog deadline을 갱신한다. 실제 발언 종료 또는 진행 중인 GMS와 callback을 기다리는 timeout은 `RECORDER_RESULT_TIMEOUT_SECONDS`(기본 300초), callback retry는 `RECORDER_CALLBACK_MAX_ATTEMPTS`와 `RECORDER_CALLBACK_RETRY_BASE_DELAY_SECONDS`, terminal event/job replay 보존은 `RECORDER_IDEMPOTENCY_TTL_SECONDS`(기본 3600초)로 설정한다.

## AI Docker 실행

`AI/Dockerfile`을 기준으로 다음 명령을 사용할 수 있다.

```text
docker build -t malhaebom-ai AI
docker run --rm -p 8000:8000 malhaebom-ai
```

단일 AI 이미지만 실행할 때는 Docker daemon이 필요하며, 전체 개발 환경은 아래 Docker Compose 절차를 사용한다.

## FE 실행

저장소 루트에서 다음을 실행할 수 있다.

```text
cd frontend
npm install
npm run dev
```

기본 개발 서버는 `http://localhost:5173`에서 확인된다. 빌드와 미리보기:

```text
npm run build
npm run preview
```

`npm install` 시 `prepare` 스크립트가 husky Git hook을 저장소 루트에 연결한다(`core.hooksPath`가 저장소 전체에 적용됨). Node 버전은 `frontend/.nvmrc`를 따른다.

### LiveKit 직접 연결 테스트

Compose로 `livekit`, `backend`, `frontend`를 실행한 뒤 브라우저에서 다음 페이지를 연다.

```text
http://localhost:5173/dev/livekit
```

페이지에서 토론방 ID와 더미 사용자 ID를 입력하고 `PARTICIPANT` 또는 `SPECTATOR`를 선택한 다음 접속한다. 이 개발용 LiveKit 경로는 온보딩 인터셉터를 적용하지 않으므로 별도 온보딩 없이 테스트할 수 있다. 같은 토론방 ID로 두 탭을 열고 사용자 ID를 다르게 입력하면 참여자 간 카메라·마이크 track을 확인할 수 있다. 관전자는 원격 track을 구독하지만 자신의 카메라·마이크를 publish하지 않는다.

Frontend의 `/api` 요청은 Vite 개발 서버가 Backend로 proxy한다. 호스트에서 Frontend를 직접 실행할 때 기본 target은 `http://localhost:8080`이고, Compose에서는 `BACKEND_PROXY_TARGET=http://backend:8080`을 사용한다.

개발용 토큰 API의 요청은 다음과 같다.

```text
POST http://localhost:8080/api/dev/livekit/token
X-Dummy-User-Id: 1
Content-Type: application/json

{"debateRoomId":1,"participantType":"PARTICIPANT"}
```

응답의 `data.serverUrl`과 `data.token`은 페이지가 LiveKit `Room.connect()`에 사용한다. API Secret은 Backend에서만 사용하며 응답·로그·Frontend에 전달하지 않는다.

다른 PC에서 접속할 때는 LiveKit을 실행하는 호스트의 LAN IPv4를 `.env`의 `LIVEKIT_NODE_IP`와 `LIVEKIT_URL=ws://호스트-LAN-IP:7880`에 설정하고 `livekit`과 `backend`를 재생성한다. 브라우저의 보안 컨텍스트, 방화벽, ICE/STUN/TURN 조건은 로컬망 환경에 따라 별도로 확인해야 한다.

### 실제 토론 화면 통합 테스트

실제 화면은 다음 인증 API와 경로를 사용한다.

```text
POST /api/debate-rooms/{debateRoomId}/livekit/token
POST /api/debate-rooms/{debateRoomId}/livekit/activate
POST /api/debate-rooms/{debateRoomId}/livekit/reconcile
http://localhost:5173/rooms/{debateRoomId}/lobby
http://localhost:5173/rooms/{debateRoomId}/debate
```

실제 join token은 참가자·관전자 모두 publish 불가로 발급된다. 참여자는 LiveKit 연결 직후 `/livekit/activate`를 호출해 현재 Redis 역할을 다시 검증받고 해당 연결의 publish 권한을 얻은 다음, 카메라·마이크를 muted 상태로 publish한다. 관전자는 activate나 장치 권한 요청 없이 원격 track만 subscribe한다. 참여자 Frontend는 최초 연결·새 track publish·LiveKit 재연결 뒤 `/livekit/reconcile`을 호출해 현재 `WAITING`·`PREPARING`·`IN_PROGRESS` 정책을 새 track에 다시 적용한다. 실제 브라우저 테스트에서는 교사·학생 각각에 대해 카메라·마이크 권한을 허용하고, 시작 전에 대기실의 미디어 연결 상태를 확인한다.

SockJS HTTP handshake는 항상 접근 가능하지만 STOMP `CONNECT` 프레임에서 인증한다. 운영 인증 모드는 `Authorization: Bearer <accessToken>`, 더미 인증 모드는 `X-Dummy-User-Id: <userId>` connect header가 필요하다. 상태·채팅 destination은 활성 사용자이면서 해당 토론방 그룹의 소유자·구성원인 경우에만 구독·전송할 수 있다. 브라우저 origin은 다음처럼 명시적으로 제한한다.

```text
WEBSOCKET_ALLOWED_ORIGIN_PATTERNS=http://localhost:5173,http://127.0.0.1:5173
```

dev/prod 배포에서는 `infra/nginx/malhaebom.conf`의 `/ws/`를 Backend로, `/rtc`를 LiveKit signaling으로 프록시한다. 변경한 Nginx 파일은 서버 설정에 반영한 뒤 `nginx -t`와 reload가 필요하다. prod media는 TCP 7881·UDP 7882, dev media는 TCP 7981·UDP 7982를 방화벽에서 허용해야 한다. `LIVEKIT_NODE_IP`는 브라우저가 도달할 수 있는 서버 공인 주소로 설정한다.

## Backend 실행

Windows:

```text
backend\gradlew.bat test
backend\gradlew.bat bootRun
```

Backend의 기본 인증 모드는 JWT이며 더미 인증·더미 데이터는 기본 비활성화다. 직접 `bootRun`할 때 JWT 모드를 사용하면 32바이트 이상의 `JWT_SECRET`이 필요하다. 로컬 더미 개발은 `DUMMY_AUTH_ENABLED=true`, `DUMMY_AUTH_SEED_DATA=true`를 명시한다.

Linux/macOS:

```text
cd backend
./gradlew test
./gradlew bootRun
```

현재 Backend 테스트는 공통 응답·`ResponseBodyAdvice`·예외, 인증 경계, 그룹 모델·JPA Repository·Service·Controller와 Spring context를 대상으로 한다. 실제 실행에는 Java 17과 Gradle Wrapper가 필요하며, 의존성 다운로드가 필요할 수 있다.

## 검증

AI:

```text
python -m compileall -q AI
python -m pip install -r AI/requirements-dev.txt
python -m pytest AI/tests -q
```

Backend:

```text
backend\gradlew.bat test
```

Backend 테스트는 `src/test/resources/application.properties`의 H2 PostgreSQL 호환 모드와 테스트용 Redis Repository mock을 사용하므로 실행 중인 PostgreSQL·Redis가 필요하지 않다.

호스트에서 실행:

```text
backend\gradlew.bat test
```

배포 이미지와 같은 격리 환경에서 실행:

```text
docker build --target test -f backend/Dockerfile backend
```

H2 테스트는 애플리케이션 로직을 빠르게 검증하는 용도다. PostgreSQL 스키마 기준은 Backend JPA Entity와 `docs/DB_SCHEMA_GUIDE.md`이며 Compose 기동 smoke test로 확인한다. 한글이 포함된 Windows 경로의 Gradle test worker argfile 인코딩은 로컬 전용 `backend/gradle.properties`에서 지정하며, Linux 배포 이미지에는 복사하지 않는다.

그룹 API는 BE-003 OAuth 연동 전 `X-Dummy-User-Id` 헤더로 사용자를 식별한다. 일반 `/api/**` 요청은 온보딩 완료 후 사용할 수 있다. Swagger UI에서는 `dummyUser` API Key 입력값으로 이 헤더를 자동 전송한다.

개발용 더미 사용자는 다음 두 ID를 사용한다.

| 사용자 ID | 용도 |
| ---: | --- |
| `1` | 교사 |
| `2` | 학생 |

새 DB에서는 두 사용자 모두 온보딩 전 상태다. Swagger UI 오른쪽 위 `Authorize`를 클릭하고 `dummyUser`에 `1` 또는 `2`를 입력해 요청자를 선택한다. 먼저 `1`번 교사 온보딩을 완료한다.

교사 온보딩:

```text
POST http://localhost:8080/api/onboarding
X-Dummy-User-Id: 1
Content-Type: application/json

{
  "realName": "개발 교사",
  "profileImageId": 1,
  "role": "TEACHER",
  "teacherInviteCode": "TCH01"
}
```

교사 그룹 생성:

```text
POST http://localhost:8080/api/groups
X-Dummy-User-Id: 1
Content-Type: application/json

{
  "groupName": "1학년 토론반",
  "groupDescription": "첫 번째 토론 수업 그룹"
}
```

생성된 초대코드는 대문자 영숫자 4자리다. `2`번 학생도 다음 요청으로 한 번 온보딩한다. 학생 온보딩에서는 `teacherInviteCode`를 생략한다.

```text
POST http://localhost:8080/api/onboarding
X-Dummy-User-Id: 2
Content-Type: application/json
```

```json
{
  "realName": "개발 학생",
  "profileImageId": 2,
  "role": "STUDENT"
}
```

```text
POST http://localhost:8080/api/groups/join
X-Dummy-User-Id: 2
Content-Type: application/json

{
  "inviteCode": "AB12"
}
```

교사는 `owner_user_id`로만 저장되고 `member_count`는 학생 수만 집계한다. 같은 학생이 같은 그룹에 다시 가입해도 인원 수는 증가하지 않는다.

Backend 실행 후 OpenAPI 문서와 Swagger UI는 각각 아래 경로에서 확인한다.

```text
GET http://localhost:8080/api-docs
GET http://localhost:8080/swagger-ui.html
```

S15P11A605-195 학생 이력·호출 기록 조회:

```text
GET /api/users/me/student-profile
GET /api/users/me/debates/{debateRoomId}
GET /api/groups/{groupId}/students/{studentId}/profile
GET /api/groups/{groupId}/students/{studentId}/debates/{debateRoomId}
GET /api/groups/{groupId}/help-requests?page=0&size=10
```

앞의 두 API는 학생만 자신의 데이터에 접근할 수 있다. 뒤의 세 API는 교사가 소유한 그룹 범위에서만 접근할 수 있으며, 그룹원이 아니거나 해당 그룹 토론이 아닌 학생 데이터는 조회할 수 없다. 호출 기록은 `created_at` 내림차순으로 반환한다.

그룹 생성 응답의 `data.inviteCode`를 복사하고 Swagger `Authorize`의 `dummyUser` 값을 `2`로 바꿔 `/api/groups/join`을 호출한다. 헤더가 없으면 `401`, 역할이 맞지 않으면 `403`이 반환된다.

S15P11A605-189 학생 호출·교사 알림:

```text
POST /api/debate-rooms/{debateRoomId}/help-requests
GET /api/notifications?page=0&size=20
GET /api/notifications/unread-count
PATCH /api/notifications/{notificationId}/read
GET /api/notifications/stream
```

호출 요청 본문은 `reason`과 선택적인 `etcText`를 사용한다. 호출 대상 교사는 토론방 소속 그룹의 관리자로 서버가 결정한다. SSE 연결은 `text/event-stream`으로 유지되며 호출 저장 트랜잭션 커밋 후 `help-request` 이벤트를 전달한다. 연결 중 놓친 이벤트는 알림 목록과 미확인 개수 API로 다시 조회한다.

FE (저장소 루트에서 `cd frontend` 후 실행):

```text
npm run lint
npm run format:check
npm run build
```

`lint`는 oxlint, `format:check`는 Prettier를 사용한다. 현재 FE에는 단위·컴포넌트 테스트 도구가 없어 `npm run build`(타입 체크 포함)와 `npm run lint`만 검증 수단이다.

AI 테스트는 GMS 외부 호출을 mock으로 대체한다. 실제 GMS smoke test는 비식별 오디오와 로컬 `.env`의 key를 사용하며 key와 오디오 원문을 로그에 남기지 않는다.

평가 smoke test는 합성 토론만 사용하며 팀 평가 1회와 개인 평가 2회를 순차 호출한다. 로컬 `.env`에 `GMS_KEY`를 설정하고 저장소 루트에서 명시적으로 실행한다.

```text
python AI/scripts/smoke_gms_evaluation.py
```

성공하면 strict JSON Schema, Pydantic 모델, 입력 발언 참조 관계 검증을 모두 통과한 최종 결과와 전체 소요 시간을 출력한다. 실패하면 provider 응답 본문 없이 안전한 오류 코드만 출력한다.

외부 호출 없이 smoke 입력과 로컬 실행 환경만 확인하려면 다음 명령을 사용한다.

```text
python AI/scripts/smoke_gms_evaluation.py --validate-only
```

Backend 평가 연결은 모든 STT가 완료된 뒤 자동으로 실행된다. 같은 로직을 수동으로
검증할 때만 서비스 토큰을 사용해 다음 내부 endpoint를 호출한다. 이 endpoint는
Frontend 공개 API 계약에 포함되지 않는다.

```text
POST /internal/backend/v1/evaluations/debate-rooms/{debateRoomId}
X-AI-Callback-Token: ${RECORDER_AI_TO_BE_TOKEN}
```

실제 토론의 STT부터 평가 결과 저장까지 검증할 때는
[`FEEDBACK_E2E_TEST_GUIDE.md`](../FEEDBACK_E2E_TEST_GUIDE.md)를 따른다. 토론방별
저장 상태는 전사·평가 본문을 출력하지 않는 다음 도구로 확인한다.

```text
python tools/feedback_e2e/check_report_state.py <debateRoomId>
```

Backend 단위·H2 저장 통합 검증은 Java 17 환경에서 다음처럼 실행한다.

```text
cd backend
./gradlew test --tests "com.ssafy.MalhaeBom.evaluation.*"
```

GMS 호출을 원인 분석할 때는 AI 컨테이너 로그에서 provider HTTP 상태 코드와 파일 크기·확장자·MIME type 같은 메타데이터를 확인할 수 있다. GMS key, 파일명, 오디오 원문, provider 응답 본문은 로그에 기록하지 않는다.

```text
docker compose logs -f ai
```

## 테스트 사전 조건

- AI 실행: Python과 `AI/requirements.txt` 의존성
- AI 테스트: `AI/requirements-dev.txt` 의존성
- Backend 테스트: Java 17과 Gradle Wrapper, Maven Central 접근 또는 캐시된 의존성. PostgreSQL·Redis 실행은 필요하지 않음
- FE 실행: Node.js와 `frontend` 디렉터리에서 `npm install`로 받은 의존성
- Docker 실행: Docker CLI와 실행 가능한 Docker daemon
- GMS smoke test: GMS key, 외부 네트워크, 비식별 오디오 샘플

## 확인되지 않은 실행 문제

- GMS key와 외부 GMS 네트워크 접근은 실행 환경에서 별도로 확인해야 한다.
- WebRTC 외부 연결에는 HTTPS, ICE, STUN/TURN과 방화벽 정책이 필요할 수 있으나 현재 확정된 구성이 없다.

## Docker Compose 개발 환경

저장소 루트에서 다음 명령으로 FE, Backend, AI, PostgreSQL, Redis, LiveKit을 함께 실행한다.

비전문가용 실행·접속·문제 해결 안내는 [`DOCKER_COMPOSE_GUIDE.md`](../DOCKER_COMPOSE_GUIDE.md)를 참고한다.

```text
docker compose --env-file .env.example config
docker compose --env-file .env.example up --build
```

서비스 주소는 다음과 같다.

- FE: `http://localhost:5173`
- Backend: `http://localhost:8080`
- AI: `http://localhost:8000`
- AI health: `http://localhost:8000/health`
- LiveKit signaling/API: `http://localhost:7880`
- PostgreSQL: `localhost:5432`에서 로컬에만 노출

백그라운드 실행과 상태·로그 확인:

```text
docker compose --env-file .env.example up --build -d
docker compose ps
docker compose logs -f backend
docker compose logs -f ai
```

토론 시작 후 `PREPARING`에서 멈추고 `listedSession is null` 오류가 반복되면 Redis session hash는 TTL로 만료됐지만 과거 keyspace 인덱스가 남은 상태인지 확인한다.

```text
docker compose exec redis redis-cli SMEMBERS debate_room_session
docker compose exec redis redis-cli --scan --pattern "debate_room_session:*"
docker compose exec redis redis-cli CONFIG GET notify-keyspace-events
```

Backend는 실행 중 TTL 만료를 `Ex` keyspace event로 받아 인덱스를 정리하며, 중단 중 놓친 과거 인덱스가 있어도 scheduler가 정상 session 처리를 계속한다. 실제 `debate_room_session:{id}` hash가 없는 ID만 `SREM debate_room_session {id}`로 정리할 수 있다. Redis 전체 volume 삭제는 PostgreSQL과 별개지만 다른 활성 대기실 상태도 모두 잃으므로 단순 인덱스 문제 해결에 사용하지 않는다.

컨테이너만 종료하려면 다음 명령을 사용한다. PostgreSQL 데이터 volume은 유지된다.

```text
docker compose down
```

개발 DB까지 초기화해야 할 때만 `-v`를 사용한다.

```text
docker compose down -v
```

FE와 AI는 소스 디렉터리를 bind mount하므로 개발 중 변경 사항을 반영한다. FE 의존성이나 lockfile을 변경한 경우에는 `docker compose up --build`로 이미지를 다시 빌드한다. FE 이미지 빌드에서는 저장소 Git hook이 실행되지 않도록 `npm ci --ignore-scripts`를 사용한다.

Compose의 Backend 컨테이너는 `postgres:5432`로 PostgreSQL에 연결한다. 호스트의 `localhost`를 컨테이너 간 연결 주소로 사용하지 않는다.

PostgreSQL은 Compose의 공식 이미지를 사용하며 스키마 기준은 Backend JPA Entity다. `learning_group.group_id`는 Identity 방식으로 생성된다. PostgreSQL volume은 최초 생성 시에만 초기화되므로, 기존 volume에는 초기화가 다시 실행되지 않는다.

```text
docker compose exec postgres psql -U malhaebom -d malhaebom -c "ALTER TABLE learning_group ALTER COLUMN group_id ADD GENERATED BY DEFAULT AS IDENTITY"
docker compose exec postgres psql -U malhaebom -d malhaebom -c "SELECT setval(pg_get_serial_sequence('learning_group', 'group_id'), COALESCE(MAX(group_id), 0) + 1, false) FROM learning_group"
```

이미 기존 `learning_group` 테이블이 생성된 개발 volume이라면 다음 명령으로 데이터가 삭제되는 점을 확인한 뒤 재생성한다.

```text
docker compose down -v
docker compose up --build -d
```

`down -v`는 PostgreSQL 데이터를 삭제하므로 운영 데이터나 공유 환경에서는 실행하지 않는다.

## BE-004 개발용 온보딩 호출

BE-003 OAuth 연동 전 개발용 온보딩 호출에는 다음 헤더를 사용한다.

```text
X-Dummy-User-Id: 1
```

개발용 더미 데이터가 활성화되면 `1`번 교사와 `2`번 학생은 각각 교사·학생 역할의 온보딩 완료 상태로 자동 생성되며, 교사 인증코드는 `TCH01`이다. 온보딩 API는 다음과 같다.

```text
GET  /api/onboarding/status
POST /api/onboarding
```

더미 사용자 식별과 데이터 생성은 기본적으로 비활성화된다. 로컬 개발에서만 각각 `DUMMY_AUTH_ENABLED=true`, `DUMMY_AUTH_SEED_DATA=true`를 명시하며, prod Compose는 두 값을 `false`로 고정한다.

## 카카오 OAuth 인증

카카오 로그인을 검증할 때는 `.env`에 `KAKAO_CLIENT_ID`, 선택적인 `KAKAO_CLIENT_SECRET`, 카카오 앱에 등록한 `KAKAO_REDIRECT_URI`, 32바이트 이상의 `JWT_SECRET`을 설정하고 `DUMMY_AUTH_ENABLED=false`로 실행한다. 비밀값은 저장소나 로그에 기록하지 않는다.

```text
POST /api/auth/kakao/login
{ "authorizationCode": "카카오에서 받은 일회용 코드" }

POST /api/auth/refresh
{ "refreshToken": "로그인 또는 갱신 응답의 Refresh Token" }

POST /api/auth/logout
Authorization: Bearer <accessToken>
```

보호 API는 `Authorization: Bearer <accessToken>`을 사용한다. Access Token 기본 만료는 30분, Refresh Token 기본 만료는 14일이며 환경변수로 조정한다. 실제 카카오 연동 smoke test에는 팀 카카오 앱 설정과 외부 네트워크가 필요하다.

외부 카카오 호출 없이 로컬 Compose 통합 테스트를 할 때는 테스트 전용 stub을 별도 터미널에서 실행할 수 있다.

```powershell
node tools/debate-room-state-test/kakao-stub.mjs
```

Backend 컨테이너에는 다음 테스트 전용 값을 주입한다.

```text
DUMMY_AUTH_ENABLED=false
DUMMY_AUTH_SEED_DATA=true
KAKAO_CLIENT_ID=local-integration-test
KAKAO_TOKEN_URI=http://host.docker.internal:18081/oauth/token
KAKAO_USER_INFO_URI=http://host.docker.internal:18081/v2/user/me
WEBSOCKET_ALLOWED_ORIGIN_PATTERNS=http://localhost:5173
```

stub의 authorization code `teacher`, `student`는 개발 seed 사용자에 대응한다. 이 stub은 로컬 테스트 전용이며 실제 토큰·사용자 정보를 대신하거나 운영 환경에서 사용하지 않는다.
# STT recorder boundary (S15P11A605-212)

현재 구현 기준에서 LiveKit audio-only subscription과 transcript별 private WAV artifact를 사용한다. MinIO/seed service/`audio_key`는 실행 전제조건이 아니다. Compose AI는 recorder manager 보존을 위해 `uvicorn --reload` 없이 실행한다. Backend→AI는 `X-Recorder-Token`, AI→Backend는 `X-AI-Callback-Token`으로 인증한다.
