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
- recorder는 활성·비활성 expected participant 모두의 짧은 rolling tail을 유지하고 `effectiveAt` 기준으로 새 발언 WAV에 배정한다. 일시적인 track 유실은 현재 turn과 writer를 유지해 같은 participant identity의 재접속 오디오를 동일 recording에 이어 쓰며, 단계 경계까지 프레임이 전혀 없는 turn만 `TRACK_NO_AUDIO`로 실패 처리한다. queue overflow·보존 범위 밖 경계는 정상 전사로 가장하지 않고 해당 recording을 실패 처리한다.
- prepare/activate/transition/cancel event는 payload fingerprint로 충돌을 검사한다. terminal event와 recording job idempotency 정보는 `RECORDER_IDEMPOTENCY_TTL_SECONDS` 동안만 보존한다.
- recorder와 job store는 단일 FastAPI process, Backend는 단일 JVM을 전제로 한다. durable outbox, process restart recovery, multi-replica ownership은 이 MVP의 범위 밖이다.
- Backend는 activate manifest에 토론 주제·형식과 각 발언의 transcript/user/stage/team/role을 포함한다. AI는 recorder를 `ARMED`로 바꾸기 전에 이를 process-local `debate_context_store`의 `debate -> team -> user -> utterance` 구조로 멱등 투영한다.
- 같은 토론의 의미상 동일한 manifest는 재사용하고 아직 `PENDING`인 발언의 새 recording ID만 갱신한다. 메타데이터 변경이나 terminal 발언의 recording/result 충돌은 context 손상을 막기 위해 거부한다.
- recorder transition은 발언 시작·종료 시각과 토론 `ENDED` 상태를 context에 기록한다. terminal STT callback은 토론 종료 후 도착해도 저장하지만, 평가 요청·피드백 생성·모든 STT 완료 판정은 이 결정의 범위에 포함하지 않는다.
- transition context 검증은 writer 변경 전에 수행하고, 실제 시간 상태는 writer 경계 처리가 성공한 뒤 반영한다. Backend가 전달 실패를 확정한 `RECORDER_DELIVERY_FAILED` cancel은 아직 STT를 시작하지 않은 발언의 실패 상태에도 투영한다.
- 시작 실패(`START_FAILED`)로 녹음이 시작되지 않은 경우 AI는 아직 `PENDING`인 process-local context를 폐기하고, Backend는 PENDING snapshot만 다음 시작 시 현재 역할 배정으로 재생성한다. 종료되고 모든 발언이 terminal이 된 context는 late callback과 후속 피드백 조회를 위한 유예 시간 후 lazy eviction한다.
- recorder manifest로 생성한 발언은 recorder callback만 변경할 수 있으며 AI-001 수동 STT 경로의 완료·실패·reset으로 덮어쓰지 않는다.

## 시작 정책과 실패 경계

host·WAITING·`canStart()` 검증은 recorder 준비나 관계형 DB 변경보다 먼저 수행한다. recorder 모든 예상 participant track이 `READY`가 되고 transcript manifest hash가 `ARMED` 응답과 일치한 뒤에만 토론 시작을 허용하는 fail-closed 정책을 적용한다. 동일 session ID의 새 prepare event는 기존 비터미널 세션을 덮어쓰지 않고 `RECORDER_SESSION_ACTIVE`로 거부한다. prepare의 Backend 송신·수신 시각과 worker 수신·송신 시각으로 clock offset을 계산하며 `RECORDER_MAX_CLOCK_SKEW_MS`를 넘으면 시작하지 않는다. start 이후 transition delivery가 실패하면 Backend의 이미 commit된 상태를 rollback하지 않고 affected transcript를 terminal failure 또는 degraded 상태로 저장한다. prepare용 timeout과 짧은 transition 전용 timeout을 분리하고 전환 실패 후 취소도 짧은 시간 예산 안에서 수행하며, cancel은 같은 event id/payload 재전송에 동일한 `STOPPED` 응답을 반환한다.

## GMS 경계

기존 GMS client의 multipart `file`, `model=whisper-1`, `language=ko` 계약을 재사용한다. STT concurrency slot을 얻은 job만 `TRANSCRIBING`을 알리고, Backend ACK 이후에만 GMS를 호출한다. Backend는 `TRANSCRIBING` 수락 시 recording deadline을 갱신하되 terminal 상태는 변경하지 않는다. raw audio, transcript text, access token, GMS key는 API response나 로그에 남기지 않는다. Backend callback이 terminal 결과를 ACK하거나 `RECORDING_TERMINAL_IMMUTABLE` conflict(409)를 반환한 경우에만 WAV를 삭제한다. recording ID·payload·attempt 충돌은 일반 409로 유지해 WAV를 보존하며, transport 실패 시에도 TTL 동안 유지한다.

AI context의 `PROCESSING`, `COMPLETED`, `FAILED` 투영은 Backend callback 결과를 먼저 확인한 뒤 수행한다. 수락된 완료 결과에는 text/language/model을, 실패 결과에는 failure code를 저장한다. Backend가 이미 다른 terminal 결과를 확정한 경우 AI context를 덮어쓰지 않고 projection degraded 상태로 남긴다.

## 운영상 보류

음성 retention·동의·법적 보관, durable event delivery, 완전한 비동기 transition outbox, restart recovery, 다중 AI replica 분산, STT 정확도·용량 보장은 별도 결정 없이는 완료 조건으로 주장하지 않는다.
