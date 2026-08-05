# MalhaeBom AI Internal API

Backend가 호출하는 STT·토론 평가용 FastAPI 서비스다. Python recorder worker가 LiveKit microphone track을 직접 구독해 발언별 private WAV를 만들고 SSAFY GMS Whisper로 전달한다. MinIO와 browser audio upload는 사용하지 않는다.

## API

- `POST /internal/ai/v1/recording-sessions/prepare`: LiveKit recorder 준비
- `POST /internal/ai/v1/recording-sessions/{session_id}/activate`: 발언 manifest 활성화
- `POST /internal/ai/v1/recording-sessions/{session_id}/transition`: stateVersion 전환 전달
- `POST /internal/ai/v1/recording-sessions/{session_id}/cancel`: recorder 세션 취소
- `POST /internal/ai/v1/debate-contexts`: AI-001 수동·테스트용 토론 컨텍스트 생성
- `GET /internal/ai/v1/debate-contexts/{debate_id}`: 토론 컨텍스트 조회
- `PATCH /internal/ai/v1/debate-contexts/{debate_id}/status`: 토론 상태 변경
- `POST /internal/ai/v1/evaluations`: 팀·개인 평가 job 접수
- `GET /internal/ai/v1/jobs/{jobId}`: job 상태와 결과 조회
- `POST /internal/ai/v1/jobs/{jobId}/retry`: 실패 job 재시도
- `GET /health`: 서비스 상태 확인

recorder 전사 요청은 별도 audio upload API가 없다. Backend가 prepare/activate/transition을 전달하면 worker가 발언 경계별 WAV를 만들고, 발언 종료 시 자동으로 GMS Whisper를 호출한 뒤 Backend callback으로 결과를 전달한다.

```text
Backend state event → LiveKit audio subscription → transcript별 private WAV → GMS Whisper → idempotent Backend callback
```

실제 recorder 경로에서는 Backend의 activate manifest가 토론 주제·형식과 전체 transcript/user/stage/team/role을 전달한다. AI는 recorder를 `ARMED`로 바꾸기 전에 process-local context를 멱등 생성하고, 발언 transition과 Backend가 수락한 STT callback으로 시간·상태·본문·언어·모델 또는 실패 코드를 채운다. 토론 종료 뒤 늦게 도착한 terminal STT 결과도 저장하며 평가 요청은 자동으로 시작하지 않는다.

평가 요청도 `202 Accepted`와 `jobId`로 접수한다. background runner는 GMS의 OpenAI 호환 Chat Completions endpoint를 호출하고, 팀 평가와 모든 개인 평가가 끝난 뒤 발언별 피드백을 조립한다. 팀·개인 결과 중 하나라도 실패하면 부분 결과를 저장하지 않는다.

`TeamEvaluationService`는 전체 전사문에서 AFF·NEG 팀의 서술형 `strategy_summary`와 T1~T4 평가를 한 번에 생성한다. 결과는 `TeamEvaluationBatchResult`로 검증하며, 기준별 대표 근거는 최대 2개, 근거 발언과 인용문은 입력 전사문에 실제로 존재해야 한다.

`IndividualEvaluationService`는 참여자를 한 명씩 평가해 P1~P4와 대상 사용자 자신의 실제 발언 근거를 생성한다. 전체 전사문은 맥락으로 제공하지만 같은 팀원이나 상대 팀 발언은 개인 평가 근거로 허용하지 않는다. 기준별 `transcript_feedbacks`는 판정을 설명하는 대표 근거를 최대 2개 유지한다. 별도 `utterance_feedbacks`는 v1.11 주요 발언 규칙에 따라 핵심 주장·근거·상호작용·역할 행동이나 교육적 가치가 있는 발언만 포함하며, 실질 발언 수에 따라 참여자별 최대 2~5개로 제한한다. 인사·추임새·단순 동의·STT 조각·무관 발언·내용 변화 없는 반복과 `not_assessable` 기준을 채우기 위한 피드백은 생성하지 않는다. 선정되지 않은 일반 발언은 기존 전사 데이터에 그대로 남는다. 별도 판단 불가 사유 필드는 사용하지 않고 기준의 `observation`에 사유를 기록한다. `assemble_individual_result`는 선택된 주요 발언 결과만 토론 순서로 재배열해 다시보기 결과를 만든다. 별도 개인 전체 총평·잘한 점 컬럼은 추가하지 않으며, 기준별 `observation`, `improvement`, `priority_improvement`와 주요 발언별 피드백 계약을 사용한다.

각 `IndividualEvaluationResult`는 ERD v1.7의
`individual_report.growth_observation_json`에 저장할 `growth_observation`도
포함한다. LLM은 9개 행동 지표의 성공·기회 횟수와 대상 발언 순번만
반환하고, AI 서비스가 순번을 실제 `transcript_id`로 결합한다. 루브릭·관찰
스키마 버전, 역할 목록과 P1~P4 평가 가능 비율 기반 세션 신뢰도도 코드가
확정한다. 과거 리포트나 완료 발언이 없는 경우에는 모든 지표가 0인 유효한
기본 관찰값을 사용한다.

`GmsEvaluationLlmClient`는 `gpt-5.4-nano`와 strict JSON Schema를 사용한다. `StructuredLlmExecutor`는 평가 모델 호출에 시도별·전체 timeout을 적용하고, JSON·Pydantic 스키마·발언 관계 검증 실패를 최대 시도 횟수 안에서 재시도한다. provider 응답 원문과 전사문은 오류나 로그에 기록하지 않는다. 내부 `process_evaluation_job`은 팀·개인·발언별 결과가 모두 검증된 뒤에만 결과를 완료 상태로 저장하며, 한 단계라도 실패하면 부분 결과 없이 고정 실패 코드만 남긴다.

## 개인 누적 성장 리포트

AI-017은 완료된 `individual_report`의
`growth_observation_json`을 `GrowthEvaluationRequest`로 전달받는 내부
서비스로 구현한다. 한 토론의 관찰값은 지표별 성공 횟수, 기회 횟수,
근거 발언 ID와 세션 신뢰도를 포함한다.

- 완료 토론 2건 미만: `not_eligible`을 반환하고 LLM을 호출하지 않는다.
- 2~4건: 모든 기록을 사용한다.
- 5건 이상: 완료 시각 기준 최신 5건만 사용한다.
- 지표별 기회가 있는 세션 2건, 최소 누적 기회 수, 중앙 신뢰도 0.70을
  모두 만족해야 변화 상태와 현재 단계(`current_band`)를 계산한다.
- 최소 생성 기준을 2건으로 변경한 정책 버전은 `growth-policy-v2`다.
- 루브릭 버전이 섞이거나 자료가 부족하면
  `insufficient_evidence`로 분리하고 단계는 `null`로 둔다.
- `improving`, `consistently_strong`, `stable`, `needs_focus`,
  `declining` 판정은 `growth_policy.py`에서만 계산한다.
- 기준 하나에 여러 지표가 묶이므로 P1~P4 단위 판정도 `growth_policy.py`의
  `analyze_criteria`가 확정해 `GrowthAnalysis.criteria`에 담는다. 근거가
  부족한 지표는 제외하고 `CRITERION_STATUS_PRIORITY` 순서에서 가장 앞선
  판정을 기준 상태로 쓴다. LLM에 지표 단위 판정만 주면 이 집계 규칙을 알 수
  없어 표현이 코드 판정과 어긋나므로 집계 결과를 프롬프트에 함께 싣는다.
- LLM은 확정된 P1~P4 상태를 학생용 문장으로 표현하며 상태를 바꿀 수
  없다. P4는 전사 텍스트의 명료성·존중 표현만 다룬다.
- `current_band`는 창 전체를 합산한 현재 수준 한 값이므로 단계가 변했다는
  서술은 생성하지 않는다.
- 화면 네 문단 중 두 개는 판정이 없을 때 LLM 문장을 버리고 코드 문장으로
  바꾼다. `consistent_strengths_summary`는 `consistently_strong`이 없을 때,
  `notable_growth_summary`는 `improving`이 없을 때 교체한다. 프롬프트 원칙만
  두면 없는 강점이나 없는 성장을 단정한 문장이 학생 화면에 나갈 수 있다.
- 학생용 문장에는 화면 섹션 제목을 쓰지 않는다. 제목이 바뀌면 AI를 다시
  배포해야 문장이 맞아지므로 다른 문단은 위치로만 가리킨다.

최종 `GrowthEvaluationResult`는 화면용 `public_report`, 계산 근거인
`audit`, 입력 개인 리포트 ID와 중복 생성 방지용 `input_fingerprint`를
함께 반환한다. 이번 AI 티켓에는 Backend endpoint와 DB 저장 연결이
포함되지 않는다.

`public_report`의 상단 문장은 누적 리포트 와이어프레임에 맞춰
`consistent_strengths_summary`(꾸준히 잘하는 점),
`notable_growth_summary`(눈에 띄게 성장한 점),
`priority_next_action`(앞으로 더 해볼 점), `overall_summary`(종합 총평)로
분리한다. P1~P4의 `current_band`와 기준별 서술은 별도로 유지하며 전체
구조는 ERD v1.7의 `user_ai_report.result_json`에 저장한다.

Backend가 조회한 완료 개인 리포트는 `IndividualReportHistoryItem`의
`individual_report_id`, `debate_room_id`, `completed_at`, `report`로
전달한다. `GrowthFeedbackService.generate_from_reports`는 같은 사용자의
리포트인지 확인한 뒤 저장된 `growth_observation`을 누적 요청으로 변환한다.
다른 사용자의 리포트가 하나라도 섞이면 LLM을 호출하지 않고 거부한다.

동일 학생의 합성 개인 리포트 2건으로 연결을 확인하려면 다음 명령을 쓴다.

```text
python AI/scripts/smoke_growth_feedback.py --validate-only
python AI/scripts/smoke_growth_feedback.py
```

첫 번째 명령은 GMS를 호출하지 않고 2건·9개 지표 계약만 검증한다. 두 번째
명령은 로컬 `.env`의 GMS 설정으로 학생용 누적 성장 문장을 한 번 생성한다.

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

위 수동 context만 사용하는 경우 토론이 끝나면 `PATCH /internal/ai/v1/debate-contexts/D-001/status`에 `{"status":"ENDED"}`를 보내 종료 상태로 변경한다. recorder 경로에서는 마지막 transition이 상태를 변경하므로 같은 토론 ID를 수동 API로 먼저 생성하지 않는다.

발언별 결과는 callback으로만 전달하며 오디오 URL, 오디오 원문, GMS 응답 원문은 API 응답이나 로그에 저장하지 않는다. GPT 교정 단계는 사용하지 않는다.

## 전역 토론 세션 map

recorder activate manifest 또는 AI-001 수동 생성 요청은 process-local `debate_context_store`에 다음 계층을 만든다.

```text
debate_id
└── teams[team_id]
    └── users[user_id]
        └── utterances[utterance_id]
```

팀 리포트와 사용자 개별 리포트는 각각 팀 기준 `T1~T4`, 개인 기준 `P1~P4`가 들어 있는 `criteria` 배열로 생성하고, 평가 단계에서 rating·observation·improvement를 채운다. recorder 발언은 `transcriptId`를 utterance key로 사용하고 `pro/con`을 `AFF/NEG`로 변환한다. 같은 manifest 재전송은 재사용하되 terminal 결과는 덮어쓰지 않으며, recorder가 관리하는 발언은 AI-001 수동 STT 경로로 변경할 수 없다. 기존 AI-001 수동 요청은 `user_id`를 우선 사용하고 없으면 `speaker_id`를 호환용으로 사용한다.

이 map은 현재 프로세스 메모리에만 존재하며 서버 재시작·다중 AI 인스턴스 간 공유는 지원하지 않는다.

## Recorder artifact와 보안

recorder는 private temporary directory에 transcript별 WAV를 만들고 Backend callback ACK 이후 파일을 삭제한다. Backend→AI 호출은 `X-Recorder-Token`, AI→Backend callback은 `X-AI-Callback-Token`으로 각각 인증한다. token, raw audio, transcript 원문, GMS key는 로그·응답에 남기지 않는다. 오디오 입력은 MinIO나 `audio_key`가 아니라 recorder가 생성한 `recording_id`와 private WAV artifact다.

RTC dependency는 `livekit==1.1.13`으로 고정한다. recorder는 expected participant별 rolling tail을 유지해 Backend `effectiveAt` 경계로 자른다. 일시적인 track continuity 단절은 현재 turn과 writer를 유지하고, 같은 participant identity가 재접속해 보낸 오디오를 동일 `recording_id`에 이어 쓴다. 단계 경계까지 오디오가 한 프레임도 없었던 turn만 `TRACK_NO_AUDIO`로 callback하며, 프레임이 일부라도 있으면 부분 발언 WAV를 GMS로 전사한다. STT concurrency slot을 획득한 뒤 `TRANSCRIBING` ACK를 받은 job만 GMS를 호출하며 callback 재시도 횟수와 지수 backoff는 환경 변수로 조정한다. cancel과 terminal transition replay 정보는 기본 1시간(`RECORDER_IDEMPOTENCY_TTL_SECONDS`) 보존한다.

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
