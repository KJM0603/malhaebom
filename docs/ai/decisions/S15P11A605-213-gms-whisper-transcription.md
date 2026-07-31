# SSAFY GMS Whisper 파일 전사

- 상태: `제안`
- Jira: `S15P11A605-213`
- 상위 입력 결정: [S15P11A605-212 LiveKit Python recorder STT](./S15P11A605-212-livekit-python-recorder-stt.md)

## 결정

SSAFY GMS OpenAI 호환 `/v1/audio/transcriptions` endpoint를 사용한다. FastAPI recorder가 완성한 private temporary WAV를 multipart `file`로 전달하고 `model=whisper-1`, `language=ko`를 사용한다. Backend와 AI 사이에는 raw audio URL이나 MinIO object key를 전달하지 않는다.

## 경계

- `GMS_KEY`는 환경변수로만 주입하고 로그·응답에 남기지 않는다.
- GMS client는 파일명·크기·MIME 같은 최소 메타데이터만 사용하며 오디오 원문과 provider 응답 원문을 로그에 남기지 않는다.
- 재시도와 callback delivery는 recorder coordinator가 담당하며 GMS 요청을 불필요하게 중복하지 않는다.
- 실제 GMS smoke test와 음성 retention·동의 정책은 별도 운영 승인 범위다.
