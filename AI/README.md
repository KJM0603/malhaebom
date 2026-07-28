# MalhaeBom AI Internal API

이 디렉터리는 Backend가 호출하는 STT·토론 평가용 FastAPI 서비스다.

## AI-001 계약 상태

현재 API는 공개 Backend 조회 API와 구분하기 위해 `/internal/ai/v1`
prefix를 사용한다. 평가 입력과 식별자 체계는 다음 프로젝트 명세를
기준으로 한다.

- `초등 고학년 토론 텍스트 평가 및 피드백 LLM 실행 명세 v1.5`
- `초등학생용 토론 방식별·인원별 진행안 개정본`
- `유저 AI 리포트 ERD 검토 및 누적평가 명세 v1.2`

- `POST /internal/ai/v1/transcriptions`: STT 작업 접수
- `POST /internal/ai/v1/evaluations`: 평가 작업 접수
- `GET /internal/ai/v1/jobs/{jobId}`: 작업 상태와 결과 조회
- `POST /internal/ai/v1/jobs/{jobId}/retry`: 작업 재시도
- `GET /health`: 서비스 생존 확인

AI-001에서는 요청 검증과 샘플 상태 흐름만 제공한다. 실제 STT, 평가,
영속 저장, 작업 큐는 각각 후속 Jira 작업에서 구현한다. 현재 작업 정보는
프로세스 메모리에만 존재하며 서버 재시작 시 사라진다.

## 계약 원칙

- 토론·발언·화자 식별자는 명세의 `debate_id`, `utterance_id`,
  `speaker_id` 문자열을 사용한다.
- 팀 식별자는 `AFF`(찬성), `NEG`(반대)를 사용한다.
- 평가 입력은 `debate`, `speakers`, `transcript`를 분리한다.
- 전사 발언은 `start`, `end`, `text`, 선택적 `stt_confidence`를
  포함한다.
- 토론 형식마다 단계가 다르므로 `format`, `stage`, `role`은 문자열로
  보존한다. 공통 5단계 enum으로 축소하지 않는다.
- 한 발언 단계에는 한 명의 발언자를 연결하고 필요한 경우
  `target_speaker_id`, `time_limit_seconds`를 함께 전달한다.
- 오디오는 AI 서버가 읽을 수 있는 HTTPS URL로 전달한다.
- Backend가 AI 작업 상태를 polling하는 방식은 AI-001의 임시 실행
  계약이며 비동기 처리 구현 시 다시 확정한다.
- 내부 서비스 인증 방식은 Backend 협의 후 추가한다.

## STT 요청 예시

```json
{
  "debate_id": "D-001",
  "utterance_id": "U001",
  "speaker_id": "AFF1",
  "team_id": "AFF",
  "format": "modified_karl_popper_3v3",
  "stage": "opening",
  "role": "입론자",
  "sequence": 1,
  "target_speaker_id": null,
  "time_limit_seconds": 120,
  "audio_url": "https://example.com/audio/U001.wav",
  "language": "ko"
}
```

## 평가 요청 예시

```json
{
  "debate": {
    "debate_id": "D-001",
    "topic": "초등학생의 스마트폰 사용을 제한해야 한다.",
    "format": "modified_karl_popper_3v3",
    "grade": "초등학교 5~6학년",
    "teams": [
      {"team_id": "AFF", "stance": "찬성"},
      {"team_id": "NEG", "stance": "반대"}
    ]
  },
  "speakers": [
    {"speaker_id": "AFF1", "team_id": "AFF", "role": "입론자"},
    {"speaker_id": "NEG1", "team_id": "NEG", "role": "입론자"}
  ],
  "transcript": [
    {
      "utterance_id": "U001",
      "speaker_id": "AFF1",
      "start": 70.2,
      "end": 75.8,
      "text": "저희는 학교에서 스마트폰 사용을 제한해야 한다고 생각합니다.",
      "stt_confidence": 0.94,
      "stage": "opening",
      "inferred_stage": false
    }
  ]
}
```

## 로컬 실행

```text
python -m pip install -r AI/requirements.txt
uvicorn main:app --app-dir AI --host 0.0.0.0 --port 8000
```

Swagger UI는 `http://localhost:8000/docs`에서 확인한다.

## 검증

```text
python -m compileall -q AI
python -m pytest AI/tests -q
```
