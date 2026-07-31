# LiveKit Python recorder worker 기반 STT

- 상태: `제안`
- Jira: `S15P11A605-212`
- 범위: Backend가 발언 경계를 권위 있게 관리하고, FastAPI recorder worker가 LiveKit audio track을 받아 발언별 WAV를 생성한 뒤 GMS Whisper로 전사한다.

## 결정 내용

- MinIO, browser MediaRecorder 업로드, LiveKit Egress는 사용하지 않는다.
- recorder는 room별 subscribe-only participant로 접속하며 microphone audio publication만 구독한다.
- Backend는 `stateVersion`, `currentStageOrder`, `currentSpeakerIds`, `effectiveAt`을 포함한 순서 이벤트를 recorder에 전달한다. LiveKit mute/VAD 이벤트는 발언 순서의 기준이 아니다.
- canonical artifact는 `DebateTranscript` 하나당 16 kHz, mono, signed 16-bit PCM WAV 하나다. 동시 발언자는 서로 다른 파일이며 동시 발언 사이의 실제 chronological total order는 주장하지 않는다.
- WAV는 FastAPI/AI 프로세스의 private temporary directory에서 `.wav.part`로 작성하고 atomic rename 후 GMS multipart 요청에 사용한다. Backend callback ACK 이후에만 삭제한다.
- Backend→AI는 `RECORDER_BE_TO_AI_TOKEN`, AI→Backend는 `RECORDER_AI_TO_BE_TOKEN`으로 각각 인증한다. public Nginx `/ai/internal/` 경로는 차단한다.
- Python RTC SDK는 `livekit==1.1.13`으로 고정한다. Room event handler는 동기 callback으로 등록하고 필요한 coroutine만 task로 schedule하며, remote publication 구독은 동기 `set_subscribed(true)` 계약을 따른다.
- recorder는 활성·비활성 expected participant 모두의 짧은 rolling tail을 유지하고 `effectiveAt` 기준으로 새 발언 WAV에 배정한다. track 유실·queue overflow·보존 범위 밖 경계는 정상 전사로 가장하지 않고 해당 recording을 실패 처리한다.
- prepare/activate/transition/cancel event는 payload fingerprint로 충돌을 검사한다. terminal event와 recording job idempotency 정보는 `RECORDER_IDEMPOTENCY_TTL_SECONDS` 동안만 보존한다.
- recorder와 job store는 단일 FastAPI process, Backend는 단일 JVM을 전제로 한다. durable outbox, process restart recovery, multi-replica ownership은 이 MVP의 범위 밖이다.

## 시작 정책과 실패 경계

host·WAITING·`canStart()` 검증은 recorder 준비나 관계형 DB 변경보다 먼저 수행한다. recorder 모든 예상 participant track이 `READY`가 되고 transcript manifest hash가 `ARMED` 응답과 일치한 뒤에만 토론 시작을 허용하는 fail-closed 정책을 적용한다. 동일 session ID의 새 prepare event는 기존 비터미널 세션을 덮어쓰지 않고 `RECORDER_SESSION_ACTIVE`로 거부한다. prepare의 Backend 송신·수신 시각과 worker 수신·송신 시각으로 clock offset을 계산하며 `RECORDER_MAX_CLOCK_SKEW_MS`를 넘으면 시작하지 않는다. start 이후 transition delivery가 실패하면 Backend의 이미 commit된 상태를 rollback하지 않고 affected transcript를 terminal failure 또는 degraded 상태로 저장한다. prepare용 timeout과 짧은 transition 전용 timeout을 분리하고 전환 실패 후 취소도 짧은 시간 예산 안에서 수행하며, cancel은 같은 event id/payload 재전송에 동일한 `STOPPED` 응답을 반환한다.

## GMS 경계

기존 GMS client의 multipart `file`, `model=whisper-1`, `language=ko` 계약을 재사용한다. STT concurrency slot을 얻은 job만 `TRANSCRIBING`을 알리고, Backend ACK 이후에만 GMS를 호출한다. Backend는 `TRANSCRIBING` 수락 시 recording deadline을 갱신하되 terminal 상태는 변경하지 않는다. raw audio, transcript text, access token, GMS key는 API response나 로그에 남기지 않는다. Backend callback이 terminal 결과를 ACK하거나 `RECORDING_TERMINAL_IMMUTABLE` conflict(409)를 반환한 경우에만 WAV를 삭제한다. recording ID·payload·attempt 충돌은 일반 409로 유지해 WAV를 보존하며, transport 실패 시에도 TTL 동안 유지한다.

## 운영상 보류

음성 retention·동의·법적 보관, durable event delivery, 완전한 비동기 transition outbox, restart recovery, 다중 AI replica 분산, STT 정확도·용량 보장은 별도 결정 없이는 완료 조건으로 주장하지 않는다.
