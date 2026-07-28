# MalhaeBom AI Internal API

이 디렉터리는 Backend가 호출하는 STT·토론 평가용 FastAPI 서비스다.

## API 상태

모든 Backend-AI API는 `/internal/ai/v1` prefix 아래에 있다.

- `POST /internal/ai/v1/transcriptions`: 전사 작업 접수
- `POST /internal/ai/v1/evaluations`: 평가 작업 접수 계약
- `GET /internal/ai/v1/jobs/{jobId}`: 작업 상태와 결과 조회
- `POST /internal/ai/v1/jobs/{jobId}/retry`: 실패한 작업 재시도
- `GET /health`: 서비스 생존 확인

전사 요청은 `202 Accepted`와 `jobId`를 즉시 반환한다. Background task가
`audio_url`을 다운로드하고 SSAFY GMS Whisper로 전사한 뒤 job을
`COMPLETED` 또는 `FAILED`로 변경한다.

평가 API는 현재 요청 검증과 sample job 상태만 제공한다.

## 전사 요청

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
  "audio_url": "https://storage.example.com/audio/U001.wav",
  "language": "ko"
}
```

작업 완료 후 `GET /internal/ai/v1/jobs/{jobId}`의 `data.result`는 다음과
같다.

```json
{
  "text": "전사된 내용",
  "language": "ko",
  "model": "whisper-1"
}
```

오디오 URL, 오디오 원문, GMS 응답 원문은 API 응답이나 로그에 기록하지 않는다.
GPT 교정 단계는 사용하지 않는다.

## 로컬 실행

```text
python -m pip install -r AI/requirements.txt
python -m pip install -r AI/requirements-dev.txt
uvicorn main:app --app-dir AI --host 0.0.0.0 --port 8000
```

Swagger UI는 `http://localhost:8000/docs`에서 확인한다.

## 검증

```text
python -m compileall -q AI
python -m pytest AI/tests -q
docker compose config --quiet
```
