# STT 예시 음성파일

비식별 예시 음성파일을 이 디렉터리에 추가한다.

- 기본 권장 형식은 `.wav`이다.
- 지원 확장자는 `flac`, `mp3`, `mp4`, `mpeg`, `mpga`, `m4a`, `ogg`, `wav`, `webm`이다.
- 파일은 Git에 추가할 수 있는 작은 테스트용 파일만 사용한다.
- 실제 사용자 음성, API key, MinIO credential은 저장하지 않는다.

파일을 추가한 뒤 다음 명령으로 MinIO에 업로드한다.

```powershell
docker compose run --rm ai python scripts/seed_minio.py
```
