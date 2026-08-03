# STT→AI 피드백 로컬 E2E 테스트 가이드

이 문서는 실제 토론 음성이 GMS Whisper로 전사되고, 마지막 전사 완료 후 팀·개인
평가가 자동 생성되어 Backend PostgreSQL에 저장되는 현재 흐름을 검증한다.

```text
LiveKit 토론 음성
  → AI recorder private WAV
  → GMS Whisper STT
  → AI가 Backend에 전사 완료 callback
  → Backend가 모든 transcript의 COMPLETED 여부 확인
  → Backend가 AI 평가 job 생성·조회
  → 팀·개인·발언별 피드백 검증
  → Backend report 테이블 저장
```

평가 요청 JSON을 사람이 만들어 FastAPI에 직접 보내는 방식은 현재 기본 흐름이
아니다. 장애 복구가 필요할 때만 Backend 내부 재실행 endpoint를 사용한다.

## 1. 안전 원칙

- 실제 학생 데이터 대신 합성 발언과 테스트 계정을 사용한다.
- `.env`, GMS key, 서비스 토큰, 음성 파일, 전사 원문, provider 원문을 커밋하지 않는다.
- 로그와 테스트 결과에는 상태 코드·건수·소요 시간만 남긴다.
- `docker compose down -v`는 기존 PostgreSQL 데이터를 삭제하므로 사용하지 않는다.
- 외부 GMS 호출은 담당자가 비용과 테스트 범위를 확인한 뒤 명시적으로 실행한다.

## 2. 환경변수와 내부 인증 방향

루트 `.env`에는 최소한 다음 값을 설정한다. 예시 토큰을 운영 환경에서 사용하지
않고, 실제 값은 문서나 터미널 출력에 남기지 않는다.

```dotenv
GMS_KEY=<local-gms-key>
GMS_EVALUATION_MODEL=gpt-5.4-nano
GMS_MODEL=whisper-1

RECORDER_BE_TO_AI_TOKEN=<backend-to-ai-token>
RECORDER_AI_TO_BE_TOKEN=<ai-to-backend-token>

RECORDER_AI_BASE_URL=http://ai:8000
AI_BACKEND_BASE_URL=http://backend:8080
```

내부 요청 방향과 헤더는 다음과 같다.

| 방향 | 용도 | 헤더 | 환경변수 |
|---|---|---|---|
| Backend → AI | recorder 제어·평가 요청·job 조회 | `X-Recorder-Token` | `RECORDER_BE_TO_AI_TOKEN` |
| AI → Backend | STT 결과 callback | `X-AI-Callback-Token` | `RECORDER_AI_TO_BE_TOKEN` |

두 토큰은 용도가 다르므로 서로 바꿔 사용하지 않는다. 설정 여부만 안전하게 확인한다.

```text
docker compose exec -T ai python -c "import os; print('GMS_KEY_SET=', bool(os.getenv('GMS_KEY'))); print('BE_TO_AI_TOKEN_SET=', bool(os.getenv('RECORDER_BE_TO_AI_TOKEN'))); print('AI_TO_BE_TOKEN_SET=', bool(os.getenv('RECORDER_AI_TO_BE_TOKEN')))"
```

## 3. 최신 컨테이너 실행

저장소 루트에서 실행한다.

```text
docker compose --env-file .env up -d --build --force-recreate backend ai
docker compose ps -a
```

지원 서비스인 PostgreSQL, Redis, LiveKit, Backend, AI, Frontend가 실행 중이어야 한다.
`minio-seed`처럼 초기화만 수행하는 one-shot 서비스는 성공 후 `Exited (0)`일 수 있다.

```text
curl http://localhost:8000/health
curl -o /dev/null -w "%{http_code}\n" http://localhost:8080/api-docs
```

Backend는 Gradle `bootRun`과 Spring context 초기화 때문에 첫 응답까지 수 분 걸릴 수
있다. `docker compose logs --tail 200 backend`에서 `Started MalhaeBomApplication`을
확인한 뒤 다시 요청한다.

## 4. 외부 호출 전 회귀 검증

AI 전체 테스트는 provider를 mock으로 대체한다.

```text
python -m pytest AI/tests -q
```

Backend STT·평가 테스트는 PostgreSQL 환경변수의 영향을 피하도록 H2에서 실행한다.

```text
cd backend
./gradlew test --tests "com.ssafy.MalhaeBom.recording.*" --tests "com.ssafy.MalhaeBom.evaluation.*"
```

Docker 컨테이너에서 테스트한다면 datasource를 H2로 명시한 일회성 컨테이너를
사용한다. 실행 중인 Backend 컨테이너에서 그대로 테스트하면 Compose의 PostgreSQL
환경변수가 테스트 설정보다 우선할 수 있다.

## 5. 합성 토론 진행

로컬 Kakao stub이 필요한 경우 별도 터미널에서 실행한다.

```text
node tools/debate-room-state-test/kakao-stub.mjs
```

세부 로그인 방법은
[`tools/debate-room-state-test/README.md`](../tools/debate-room-state-test/README.md)를
따른다. 교사와 학생은 서로 다른 브라우저 프로필을 사용한다.

토론은 다음 조건으로 만든다.

- 찬성 `AFF`와 반대 `NEG` 역할이 모두 존재
- 각 진영에 사용자 한 명 이상 존재
- 평가 가능한 길이의 합성 발언 사용
- 각 발언 차례에 현재 발언자만 말함
- 토론 종료까지 AI·Backend 컨테이너를 재시작하지 않음

각 발언에는 확인하기 쉬운 비식별 문장을 포함한다.

```text
찬성 입론입니다. 긴급 연락을 위해 제한된 스마트폰 사용이 필요합니다.
반대 입론입니다. 수업 집중을 위해 수업 중 사용은 제한해야 합니다.
찬성 반론입니다. 보관함 규칙으로 수업 방해를 줄일 수 있습니다.
반대 반론입니다. 긴급 연락은 교무실 연락망으로 대체할 수 있습니다.
```

토론 종료 후 화면 URL 또는 다음 조회로 `debateRoomId`를 기록한다.

```text
docker compose exec -T postgres psql -U malhaebom -d malhaebom -P pager=off -c "SELECT debate_room_id, room_name, ended_at FROM debate_room ORDER BY debate_room_id DESC LIMIT 10;"
```

## 6. 자동 STT·평가 흐름 확인

토론 진행 중에는 다음 로그를 확인할 수 있다.

```text
docker compose logs -f ai backend
```

로그에 GMS key, 음성 원문, 전사 전체 본문, provider 응답 본문이 출력되면 안 된다.

정상 흐름은 다음과 같다.

1. Backend가 토론 전체 transcript manifest로 AI recorder를 준비한다.
2. AI가 LiveKit 음성을 transcript별 private WAV로 기록한다.
3. AI가 GMS Whisper 결과를 Backend callback endpoint로 전달한다.
4. Backend가 transcript 상태와 본문을 PostgreSQL에 저장한다.
5. 마지막 `COMPLETED` callback의 트랜잭션 커밋 후 자동 평가가 시작된다.
6. Backend가 `X-Recorder-Token`으로 AI 평가 job을 생성하고 완료까지 조회한다.
7. 검증된 결과만 report 테이블에 저장한다.

AI의 전사 callback endpoint는 다음과 같다.

```text
PUT /internal/backend/v1/debate-transcripts/{transcriptId}/transcription
X-AI-Callback-Token: ${RECORDER_AI_TO_BE_TOKEN}
```

평가 내부 endpoint는 Backend가 자동 호출하므로 사람이 직접 호출하지 않는다.

```text
POST /internal/ai/v1/evaluations
GET  /internal/ai/v1/jobs/{jobId}
X-Recorder-Token: ${RECORDER_BE_TO_AI_TOKEN}
```

## 7. 저장 결과 판정

토론방 ID를 새 점검 도구에 전달한다.

```text
python tools/feedback_e2e/check_report_state.py <debateRoomId>
```

도구는 전사·평가 본문을 출력하지 않고 건수와 매핑만 확인한다.

- `PASS` / 종료 코드 `0`: STT 완료, 리포트 구조와 발언 매핑 정상
- `FAIL` / 종료 코드 `1`: 토론방 없음 또는 리포트 구조·매핑 불일치
- `PENDING` / 종료 코드 `2`: STT 또는 자동 평가 저장이 아직 완료되지 않음

정상 합격 기준은 다음과 같다.

- 모든 transcript가 `COMPLETED`이고 빈 본문이 없음
- `final_report`가 토론방당 정확히 1건
- `team_report`가 `AFF`, `NEG` 각 1건
- 각 팀 리포트에 T1~T4가 정확히 존재
- 참여 사용자마다 `individual_report`가 1건
- 각 개인 리포트에 P1~P4가 정확히 존재
- 발언별 피드백이 같은 토론의 해당 학생 transcript에 연결
- 인용문이 연결된 transcript 본문에 실제 포함

발언 자료가 부족한 기준은 `판단불가`가 될 수 있으므로 발언별 피드백 개수가 0인
것만으로 실패 처리하지 않는다.

## 8. 자동 평가가 저장되지 않을 때

먼저 상태를 다시 확인한다.

```text
python tools/feedback_e2e/check_report_state.py <debateRoomId>
docker compose logs --tail 200 backend
docker compose logs --tail 200 ai
```

주요 원인은 다음과 같다.

| 상태 | 확인 사항 |
|---|---|
| `TRANSCRIPTION_NOT_COMPLETED` | GMS STT 처리, callback 인증, transcript 실패 코드 |
| `EVALUATION_NOT_STORED` | Backend의 AI 연결, 평가 job 실패·타임아웃 |
| `401`/`403` | 요청 방향에 맞는 내부 토큰 헤더 사용 여부 |
| AI `422` | Backend가 만든 평가 입력의 역할·진영·시간·본문 완전성 |
| `AI_EVALUATION_FAILED` | GMS 상태, 모델명, 제한 시간, strict JSON 검증 |

모든 transcript가 완료됐고 `final_report`가 없을 때만 Backend 복구 endpoint를 한 번
호출할 수 있다. 이 endpoint는 Frontend 공개 API가 아니다.

Git Bash:

```text
curl -X POST \
  -H "X-AI-Callback-Token: $RECORDER_AI_TO_BE_TOKEN" \
  "http://localhost:8080/internal/backend/v1/evaluations/debate-rooms/<debateRoomId>"
```

PowerShell:

```text
$headers = @{ 'X-AI-Callback-Token' = $env:RECORDER_AI_TO_BE_TOKEN }
Invoke-RestMethod -Method Post -Headers $headers `
  -Uri 'http://localhost:8080/internal/backend/v1/evaluations/debate-rooms/<debateRoomId>'
```

이미 `final_report`가 있으면 중복 실행하지 않는다. AI job store와 Backend 비동기
executor는 현재 process-local이므로 처리 중 컨테이너 재시작에 대한 durable 복구는
별도 운영 범위다.

## 9. 결과 기록

다음 항목만 공유한다.

```text
테스트 일시:
브랜치/커밋:
debateRoomId:
합성 토론 종료: PASS / FAIL
STT total/completed/failed/non-terminal:
자동 평가 저장: PASS / PENDING / FAIL
team/individual/transcript-feedback 건수:
criterion 검증: PASS / FAIL
발언 소유자 매핑: PASS / FAIL
전체 소요 시간:
안전한 오류 코드:
```

GMS key, 서비스 토큰, 음성 파일, 전사 원문, provider 응답 원문은 첨부하지 않는다.
