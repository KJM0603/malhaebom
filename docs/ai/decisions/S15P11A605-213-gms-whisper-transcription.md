# SSAFY GMS Whisper 파일 전사

- 상태: `제안`
- Jira 티켓: `S15P11A605-213`
- 관련 브랜치: `feat/S15P11A605-213-stt-transcription`
- 관련 이슈: `확인 필요`
- 관련 PR: `확인 필요`
- 결정일: `2026-07-28`
- 대체된 결정: `없음`
- 대체하는 결정: `없음`

## 배경

현재 AI 서버는 AI-001 전사 작업 계약을 통해 받은 `audio_key`로 MinIO object를 읽어, 별도 Whisper 모델을 GPU에 설치하지 않고 SSAFY가 제공하는 GMS OpenAI 호환 API로 전사한다.

## 고려한 선택지

### 선택지 1: SSAFY GMS Whisper API

- 장점: 모델 운영·GPU·가중치 관리가 필요 없고, 현재 프로젝트가 제공받은 GMS key를 사용할 수 있다.
- 단점: 외부 네트워크와 GMS 가용성에 의존하며 오디오가 외부 서비스로 전송된다.
- 영향: FastAPI에 multipart proxy/client 경계와 key 환경변수가 필요하다.

### 선택지 2: 로컬 Whisper 모델

- 장점: 외부 API 의존성과 오디오 외부 전송을 줄일 수 있다.
- 단점: GPU·CUDA·모델 가중치·메모리·운영 환경을 별도로 관리해야 한다.
- 영향: 현재 최소 AI 서버의 범위를 크게 확장한다.

## 결정

현재 티켓에서는 선택지 1을 제안한다. FastAPI background task가 MinIO의 `audio_key` 오디오를 검증한 뒤 GMS의 `/v1/audio/transcriptions` endpoint로 전달하고, `whisper-1`의 text 결과를 job result에 저장한다. MinIO는 개발 Compose에서 예시 음성 object를 제공하며, AI는 SDK로 제한된 크기만 읽는다.

## 근거

GMS가 제공한 공식 사용 예시는 Bearer key, multipart `file`, `model=whisper-1`을 사용한다. OpenAI transcription API도 오디오 파일과 모델을 multipart form data로 받고 `text`를 반환하는 계약을 제공한다.

## 영향

- `GMS_KEY`는 환경변수로만 주입한다.
- v1에서는 raw audio와 provider 응답 원문을 저장하지 않는다.
- Backend의 실제 HTTP client, 영속 DB 저장, durable 작업 큐, Frontend·WebRTC는 별도 범위로 유지한다.
- 미성년자 음성 데이터의 외부 전송·보관·동의 정책은 운영 승인 전까지 미확정이다.

## 구현 시 주의사항

- GMS endpoint와 Bearer 인증을 코드에 직접 하드코딩하지 않고 기본 설정으로 제공한다.
- 로그·예외 응답에 key, 오디오 본문, 전사 원문을 포함하지 않는다.
- provider mock 테스트를 통과한 뒤에만 실제 GMS smoke test를 실행한다.
- 25MiB 기본 제한과 지원 포맷은 GMS/OpenAI 문서와 실제 응답을 기준으로 재검토한다.

## 재검토 조건

- GMS 사용 정책이나 key 발급 정책이 변경되는 경우
- 외부 음성 데이터 전송이 개인정보·학교 정책상 허용되지 않는 경우
- 긴 녹음, 비동기 작업, timestamp·화자 분리가 제품 요구사항이 되는 경우
