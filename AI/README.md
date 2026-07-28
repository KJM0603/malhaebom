# MalhaeBom AI Internal API

이 디렉터리는 Backend가 호출하는 STT·토론 평가용 FastAPI 서비스다.

## AI-001 계약 상태

현재 API는 편집 권한이 있는 API 명세 담당자의 부재로 저장소에서 먼저
정의한 **제안 계약**이다. 공개 Backend 조회 API와 구분하기 위해
`/internal/ai/v1` prefix를 사용한다.

- `POST /internal/ai/v1/transcriptions`: STT 작업 접수
- `POST /internal/ai/v1/evaluations`: 평가 작업 접수
- `GET /internal/ai/v1/jobs/{jobId}`: 작업 상태와 결과 조회
- `POST /internal/ai/v1/jobs/{jobId}/retry`: 작업 재시도
- `GET /health`: 서비스 생존 확인

AI-001에서는 요청 검증과 샘플 상태 흐름만 제공한다. 실제 STT, 평가,
영속 저장, 작업 큐는 각각 후속 Jira 작업에서 구현한다. 현재 작업 정보는
프로세스 메모리에만 존재하며 서버 재시작 시 사라진다.

## 제안 가정

- `roomId`, `transcriptId`, `speakerId`는 양의 정수다.
- 오디오는 AI 서버가 읽을 수 있는 HTTPS URL로 전달한다.
- Backend가 AI 작업 상태를 polling한다.
- 팀 값은 `PRO`, `CON`을 사용한다.
- 단계 값은 `OPENING`, `QUESTION`, `ANSWER`, `REBUTTAL`, `CLOSING`을
  사용한다.
- 내부 서비스 인증 방식은 Backend 협의 후 추가한다.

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
