# MalhaeBom AI Internal API

Backend가 호출하는 STT·토론 평가용 FastAPI 서비스다. 전사 요청은 비동기 job으로 접수되고, MinIO에서 `audio_key`에 해당하는 음성을 읽은 뒤 SSAFY GMS Whisper로 전달된다.

## API

- `POST /internal/ai/v1/transcriptions`: 전사 job 접수
- `POST /internal/ai/v1/debate-contexts`: 토론·팀·사용자·발언 슬롯 사전 생성
- `GET /internal/ai/v1/debate-contexts/{debate_id}`: 토론 컨텍스트 조회
- `PATCH /internal/ai/v1/debate-contexts/{debate_id}/status`: 토론 상태 변경
- `POST /internal/ai/v1/evaluations`: 팀·개인 평가 job 접수
- `GET /internal/ai/v1/jobs/{jobId}`: job 상태와 결과 조회
- `POST /internal/ai/v1/jobs/{jobId}/retry`: 실패 job 재시도
- `GET /health`: 서비스 상태 확인

전사 요청은 `202 Accepted`와 `jobId`를 즉시 반환한다. background task가 다음 순서로 작업한다.

```text
audio_key → MinIO object read → audio validation → GMS Whisper → job result
```

Backend의 컨텍스트 생성 요청은 이미 실행 중인 토론에 대해서만 들어온다. 따라서 컨텍스트를 생성하는 순간 상태는 `IN_PROGRESS`로 시작한다. 전사 완료 후에는 미리 만들어 둔 발언의 `content`만 채워지며, 전사 상태는 `COMPLETED`가 된다.

평가 요청도 `202 Accepted`와 `jobId`로 접수한다. background runner는 GMS의 OpenAI 호환 Chat Completions endpoint를 호출하고, 팀 평가와 모든 개인 평가가 끝난 뒤 발언별 피드백을 조립한다. 팀·개인 결과 중 하나라도 실패하면 부분 결과를 저장하지 않는다.

`TeamEvaluationService`는 전체 전사문에서 AFF·NEG 팀의 서술형 `strategy_summary`와 T1~T4 평가를 한 번에 생성한다. 결과는 `TeamEvaluationBatchResult`로 검증하며, 기준별 대표 근거는 최대 2개, 근거 발언과 인용문은 입력 전사문에 실제로 존재해야 한다.

`IndividualEvaluationService`는 참여자를 한 명씩 평가해 P1~P4와 대상 사용자 자신의 실제 발언 근거를 생성한다. 전체 전사문은 맥락으로 제공하지만 같은 팀원이나 상대 팀 발언은 개인 평가 근거로 허용하지 않는다. 기준별 `transcript_feedbacks`는 판정을 설명하는 대표 근거를 최대 2개 유지하고, 별도 `utterance_feedbacks`는 대상 사용자의 완료 발언을 정확히 한 번씩 포함한다. 평가할 수 없는 발언도 누락하지 않고 가장 관련 있는 기준의 `observation`에 판단 불가 이유를 기록한다. 별도 판단 불가 사유 필드는 사용하지 않는다. `assemble_individual_result`는 검증된 발언별 결과를 토론 순서로 재배열해 다시보기 결과를 만든다. 별도 개인 전체 총평·잘한 점 컬럼은 추가하지 않으며, 기준별 `observation`, `improvement`, `priority_improvement`와 발언별 피드백 계약을 사용한다.

`GmsEvaluationLlmClient`는 `gpt-5.4-nano`와 strict JSON Schema를 사용한다. `StructuredLlmExecutor`는 평가 모델 호출에 시도별·전체 timeout을 적용하고, JSON·Pydantic 스키마·발언 관계 검증 실패를 최대 시도 횟수 안에서 재시도한다. provider 응답 원문과 전사문은 오류나 로그에 기록하지 않는다. 내부 `process_evaluation_job`은 팀·개인·발언별 결과가 모두 검증된 뒤에만 결과를 완료 상태로 저장하며, 한 단계라도 실패하면 부분 결과 없이 고정 실패 코드만 남긴다.

## 개인 누적 성장 리포트

AI-017은 완료된 `individual_report`의
`growth_observation_json`을 `GrowthEvaluationRequest`로 전달받는 내부
서비스로 구현한다. 한 토론의 관찰값은 지표별 성공 횟수, 기회 횟수,
근거 발언 ID와 세션 신뢰도를 포함한다.

- 완료 토론 3건 미만: `not_eligible`을 반환하고 LLM을 호출하지 않는다.
- 3~4건: 모든 기록을 사용한다.
- 5건 이상: 완료 시각 기준 최신 5건만 사용한다.
- 지표별 기회가 있는 세션 3건, 최소 누적 기회 수, 중앙 신뢰도 0.70을
  모두 만족해야 변화 상태와 현재 단계(`current_band`)를 계산한다.
- 루브릭 버전이 섞이거나 자료가 부족하면
  `insufficient_evidence`로 분리하고 단계는 `null`로 둔다.
- `improving`, `consistently_strong`, `stable`, `needs_focus`,
  `declining` 판정은 `growth_policy.py`에서만 계산한다.
- LLM은 확정된 P1~P4 상태를 학생용 문장으로 표현하며 상태를 바꿀 수
  없다. P4는 전사 텍스트의 명료성·존중 표현만 다룬다.

최종 `GrowthEvaluationResult`는 화면용 `public_report`, 계산 근거인
`audit`, 입력 개인 리포트 ID와 중복 생성 방지용 `input_fingerprint`를
함께 반환한다. 이번 AI 티켓에는 Backend endpoint와 DB 저장 연결이
포함되지 않는다.

평가 연결에 사용하는 환경변수는 다음과 같다. 실제 key는 `.env`에만 둔다.

```text
GMS_KEY=<로컬 전용 GMS key>
GMS_EVALUATION_URL=https://gms.ssafy.io/gmsapi/api.openai.com/v1/chat/completions
GMS_EVALUATION_MODEL=gpt-5.4-nano
GMS_EVALUATION_MAX_COMPLETION_TOKENS=8192
AI_EVALUATION_ATTEMPT_TIMEOUT_SECONDS=60
AI_EVALUATION_TOTAL_TIMEOUT_SECONDS=300
AI_EVALUATION_MAX_ATTEMPTS=3
AI_EVALUATION_RETRY_BASE_DELAY_SECONDS=0.2
```

컨텍스트 생성 예시는 다음과 같다.

```json
{
  "debate_id": "D-001",
  "topic": "학교 휴대폰 사용을 제한해야 한다",
  "teams": [
    {
      "team_id": "AFF",
      "stance": "AFF",
      "users": [
        {
          "user_id": "AFF1",
          "utterances": [
            {
              "utterance_id": "U001",
              "order": 1,
              "role": "입론자",
              "startTime": 0,
              "endTime": 120
            }
          ]
        }
      ]
    },
    { "team_id": "NEG", "stance": "NEG", "users": [] }
  ]
}
```

토론이 끝나면 `PATCH /internal/ai/v1/debate-contexts/D-001/status`에 `{"status":"ENDED"}`를 보내 종료 상태로 변경한다.

### 전사 요청 예시

```json
{
    "debate_id": "D-001",
  "utterance_id": "U001",
    "speaker_id": "AFF1",
    "user_id": "AFF1",
  "team_id": "AFF",
  "format": "modified_karl_popper_3v3",
  "stage": "opening",
  "role": "입론자",
  "sequence": 1,
  "target_speaker_id": null,
  "time_limit_seconds": 120,
  "audio_key": "samples/U001.wav",
  "language": "ko"
}
```

작업이 완료되면 `GET /internal/ai/v1/jobs/{jobId}`의 `data.result`에서 다음 형식으로 확인한다.

```json
{
  "text": "전사된 내용",
  "language": "ko",
  "model": "whisper-1"
}
```

오디오 URL, 오디오 원문, GMS 응답 원문은 API 응답이나 로그에 저장하지 않는다. GPT 교정 단계는 사용하지 않는다.

## 전역 토론 세션 map

Backend의 컨텍스트 생성 요청은 process-local `debate_context_store`에 다음 계층으로 미리 생성된다.

```text
debate_id
└── teams[team_id]
    └── users[user_id]
        └── utterances[utterance_id]
```

팀 리포트와 사용자 개별 리포트는 각각 팀 기준 `T1~T4`, 개인 기준 `P1~P4`가 들어 있는 `criteria` 배열로 생성하고, 평가 단계에서 rating·observation·improvement를 채운다. 발언도 order·role·시간·criterion_ids를 먼저 만들며 `content`만 비워 둔다. 동일한 `utterance_id`가 다시 처리되면 기존 발언의 content와 STT 상태만 갱신한다. 전사 요청은 `user_id`를 우선 사용하고, 기존 AI-001 요청에는 `speaker_id`를 호환용으로 사용할 수 있다.

이 map은 현재 프로세스 메모리에만 존재하며 서버 재시작·다중 AI 인스턴스 간 공유는 지원하지 않는다.

## MinIO 예시 파일

비식별 예시 음성파일은 `AI/testdata/audio/samples/`에 둔다. Compose의 `minio-seed`가 파일을 `stt-audio/samples/` 아래에 업로드한다.

수동 업로드:

```powershell
docker compose run --rm ai python scripts/seed_minio.py
```

MinIO API는 `http://localhost:9000`, Console은 `http://localhost:9001`에서 확인한다. 접속정보는 `.env`의 `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY`로 주입한다.

## 로컬 실행

```text
python -m pip install -r AI/requirements.txt
python -m pip install -r AI/requirements-dev.txt
uvicorn main:app --app-dir AI --host 0.0.0.0 --port 8000
```

## 검증

```text
python -m compileall -q AI
python -m pytest AI/tests -q
docker compose config --quiet
```

실제 GMS 평가는 단위 테스트에서 호출하지 않는다. 로컬 `.env`에 `GMS_KEY`를 설정한 뒤 비식별 합성 토론으로 팀 1회·개인 2회 호출을 확인하려면 저장소 루트에서 다음 smoke test를 명시적으로 실행한다.

```text
python AI/scripts/smoke_gms_evaluation.py
```

이 스크립트는 key, 프롬프트, provider 원문을 출력하지 않는다. 성공 시 검증이 끝난 최종 평가 JSON과 전체 소요 시간만 출력한다.

외부 호출 없이 합성 입력과 스크립트 실행 환경만 확인할 때는
`python AI/scripts/smoke_gms_evaluation.py --validate-only`를 사용한다.
