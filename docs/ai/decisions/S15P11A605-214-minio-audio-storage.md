# 개발용 MinIO 오디오 저장소 (대체됨)

- 상태: `대체됨`
- 대체 결정: [S15P11A605-212 LiveKit Python recorder STT](./S15P11A605-212-livekit-python-recorder-stt.md)

이 문서는 개발용 MinIO object와 `audio_key`를 전사 입력으로 사용하던 이전 제안이다. 현재 흐름은 recorder worker가 LiveKit microphone track을 직접 구독하고, FastAPI의 private temporary directory에 transcript별 WAV를 만든 뒤 GMS Whisper에 multipart로 전달한다.

따라서 MinIO 서비스, credential, seed script, object lifecycle은 현재 Compose와 AI 계약에 포함하지 않는다. 실제 음성 보관·동의·retention 정책은 별도 운영 결정이 필요하다.
