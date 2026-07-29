# 개발용 MinIO 오디오 저장소

- 상태: `제안`
- Jira 티켓: `S15P11A605-214`
- 관련 브랜치: `feat/S15P11A605-214-stt-mapping`
- 결정일: `2026-07-28`

## 배경

AI 전사 요청은 공개 URL이나 presigned URL을 전달받는 대신, MinIO bucket의 object key를 기준으로 예시 음성파일을 조회해야 한다. 개발 환경에서 동일한 파일을 반복해서 사용하고, GMS Whisper 호출 전 파일 크기·확장자·MIME을 검증할 수 있는 저장소가 필요하다.

## 결정

개발용 Docker Compose에 MinIO를 추가하고, AI 요청은 `audio_key`로 object를 직접 조회한다. 예시 음성은 `AI/testdata/audio/samples/`에서 seed script를 통해 `stt-audio/samples/` 아래에 업로드한다.

AI의 MinIO SDK 호출은 동기식이므로 FastAPI event loop를 막지 않도록 worker thread에서 실행한다. object는 최대 `MAX_AUDIO_BYTES + 1`까지만 읽고, 응답 스트림을 닫은 뒤 GMS Whisper에 전달한다.

## 범위와 제한

- 현재 범위는 개발용 예시 음성파일과 STT 검증이다.
- job 상태는 기존 in-memory `JobStore`에 유지한다.
- 운영용 MinIO 정책, 사용자별 bucket 권한, 영속 job 저장, 음성 보관·동의 정책은 결정하지 않는다.
- MinIO credential과 실제 음성 원문은 저장소·로그·API 응답에 기록하지 않는다.

## 재검토 조건

운영 배포, 실제 사용자 음성 업로드, 다중 AI 인스턴스, 또는 Backend가 object lifecycle을 관리하게 되면 bucket 정책·접근 권한·보존 기간을 별도 결정으로 확정한다.
