# STT 예시 음성파일

비식별 예시 음성파일을 이 디렉터리에 추가한다.

- 기본 권장 형식은 `.wav`이다.
- 지원 확장자는 `flac`, `mp3`, `mp4`, `mpeg`, `mpga`, `m4a`, `ogg`, `wav`, `webm`이다.
- 파일은 Git에 추가할 수 있는 작은 테스트용 파일만 사용한다.
- 실제 사용자 음성, API key, 인증 token은 저장하지 않는다.

이 파일들은 recorder/WAV/STT 단위 테스트에서 로컬 fixture로만 사용한다. 현재 recorder는
LiveKit audio track을 직접 구독하므로 별도 object storage 업로드 과정이 없다.

```powershell
cd AI
python -m pytest tests -q
```
