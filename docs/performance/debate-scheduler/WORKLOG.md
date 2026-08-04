# 토론 상태 스케줄러 성능개선 작업 기록

> 이 문서는 토론 상태 스케줄러 성능개선 작업의 계획, 결정, 변경, 테스트, 측정, 실패 및 후속 조치를 시간순으로 기록하는 단일 작업 로그다.
>
> 계획이 변경되더라도 이전 기록은 삭제하거나 덮어쓰지 않고 새 이벤트로 추가한다.

## 1. 문서 정보

| 항목 | 값 |
| --- | --- |
| 문서 상태 | `PLANNED` |
| 최초 작성 | 2026-08-04 15:05 KST |
| 현재 브랜치 | `fix/S15P11A605-264-waitingroom-bug` |
| 실행 기준 커밋 | `39e6459d613216d0c3278ffae6b54f2bd5cd7f44` |
| 최초 분석 기준 커밋 | `d672261` |
| 관련 Jira | 현재 브랜치 기준 `S15P11A605-264`; 성능개선 전용 티켓 배정 여부는 미확정 |
| 대상 모듈 | Backend debate scheduler, Redis, LiveKit RoomService |
| 결과 저장 위치 | `docs/performance/debate-scheduler/` |

`최초 분석 기준 커밋` 이후 HEAD가 변경되었으므로 실제 Before 측정은 반드시 `실행 기준 커밋`에서 다시 수행한다. 이후 소스가 변경되면 이 표를 수정하지 않고 이벤트 로그에 새 기준 커밋을 기록한다.

## 2. 기록 원칙

### 2.1 반드시 기록할 이벤트

다음 이벤트가 발생하면 작업 종료 전에 반드시 `12. 이벤트 로그`에 추가한다.

- `DISCOVERY`: 새로운 병목, 호출 관계, 제약 발견
- `DECISION`: 설계 선택, 설정값 선택, 범위 변경
- `CHANGE`: 파일 추가·수정·삭제
- `TEST`: 단위·통합·회귀 테스트 실행
- `BENCHMARK`: Before/After 성능 측정
- `FAILURE`: 테스트·빌드·실행·측정 실패
- `FIX`: 실패 원인 수정
- `REVIEW`: 코드리뷰 또는 계획 검토 결과
- `COMMIT`: 커밋 생성 또는 기준 커밋 변경
- `DEPLOY`: 로컬·dev·운영 배포 또는 환경 변경
- `ROLLBACK`: 변경 취소 또는 설정 복구
- `COMPLETE`: 합격 기준 충족 및 작업 종료

### 2.2 이벤트 작성 규칙

- 시간은 `YYYY-MM-DDTHH:mm:ss+09:00` 형식으로 기록한다.
- 이벤트 ID는 `EVT-0001`부터 단조 증가시킨다.
- 실패와 기대 이하 결과도 숨기지 않고 기록한다.
- 수치에는 실행 환경, 방 수, 참가자 수, 실행 시간, 반복 횟수를 함께 적는다.
- 예상값과 실측값을 구분한다.
- API key, secret, token, 개인정보, transcript 원문은 기록하지 않는다.
- 명령 출력이 길면 별도 파일로 저장하고 이 문서에는 경로와 핵심 결과만 남긴다.
- 이미 기록한 이벤트의 사실관계가 잘못되면 원문을 삭제하지 않고 `CORRECTION` 이벤트를 추가한다.

### 2.3 이벤트 템플릿

새 이벤트는 문서 하단에 다음 형식으로 추가한다.

```md
### EVT-0000 — 제목

- 시각: 2026-08-04T00:00:00+09:00
- 유형: DISCOVERY | DECISION | CHANGE | TEST | BENCHMARK | FAILURE | FIX | REVIEW | COMMIT | DEPLOY | ROLLBACK | COMPLETE
- 단계: Phase 0~7
- 상태: SUCCESS | FAILED | PARTIAL | BLOCKED | INFO
- 작업:
- 근거:
- 결과:
- 영향:
- 관련 파일/명령:
- 다음 작업:
```

## 3. 문제 정의

현재 토론 상태 스케줄러는 기본 500ms마다 모든 Redis 토론 세션을 조회한다.

```text
DebateStateScheduler
  -> DebateStageTransitionService.advanceExpiredStages()
  -> DebateRoomSessionRepository.findAll()
  -> 모든 room에 대해 findById()
  -> 만료 방이면 상태 전환
  -> 만료 전 WAITING/PREPARING/IN_PROGRESS 방이면 LiveKit 정책 재적용
```

코드 근거:

- `backend/src/main/java/com/ssafy/MalhaeBom/debate/service/DebateStateScheduler.java:14-16`
- `backend/src/main/java/com/ssafy/MalhaeBom/debate/service/DebateStageTransitionService.java:49-79`
- `backend/src/main/java/com/ssafy/MalhaeBom/debate/service/DebateStageTransitionService.java:292-295`
- `backend/src/main/java/com/ssafy/MalhaeBom/debate/service/DebateControlExecutor.java:49-73`
- `backend/src/main/java/com/ssafy/MalhaeBom/livekit/LiveKitControlService.java:30-37`

이 구조는 방 수가 증가할수록 다음 비용이 선형으로 증가한다.

- Redis `findAll()`에 의한 전체 session 역직렬화
- 각 room의 중복 `findById()`
- room lock 획득
- LiveKit `listParticipants()` 관리 API 호출
- 참가자별 LiveKit track registry 조회

## 4. 목표와 비목표

### 4.1 목표

- 자동 전환 hot path에서 Redis 전체 session scan을 제거한다.
- 만료 예정 방만 조회하도록 Redis ZSET deadline index를 도입한다.
- 정상 상태의 불필요한 LiveKit 정책 확인을 90% 이상 줄인다.
- 제한시간 종료 후 자동 전환 p99를 1초 이내로 유지한다.
- 수동 전환, pause/resume, 종료와 자동 전환의 정합성을 유지한다.
- Before/After 수치를 동일한 하네스로 재현할 수 있게 남긴다.

### 4.2 비목표

- Backend 재시작 중 진행 중 토론의 완전한 복구
- 다중 Backend 인스턴스의 분산 claim/lock
- LiveKit webhook 도입
- 프론트엔드 렌더링 최적화
- AI/STT 처리 성능개선
- 다른 도메인의 DB N+1 개선

## 5. Before 구조

```text
500ms fixed-delay
  -> 모든 DebateRoomSession 조회
  -> room마다 session 재조회
  -> 만료 여부 검사
  -> 만료: 상태 전환 + LiveKit 제어
  -> 미만료: LiveKit 정책 재확인
```

100개 방을 60초 동안 유지한다고 단순 가정하면 다음 호출이 예상된다.

| 지표 | Before 코드 기반 예상 |
| --- | ---: |
| scheduler tick | 약 120회 |
| 전체 session scan | 약 120회 |
| room별 session 재조회 | 약 12,000회 |
| LiveKit 정책/list 확인 | 약 12,000회 |

이 값은 실측값이 아니며 Phase 1에서 다시 측정한다.

## 6. After 구조

### 6.1 Stage deadline index

```text
Redis ZSET key: debate:schedule:stage-deadline
member: debateRoomId
score: stageEndsAtEpochMillis
```

```text
250~500ms fixed-delay
  -> score <= serverNow인 roomId를 batch 조회
  -> due room만 lock + findById()
  -> 실제 session status/paused/stageEndsAt 재검증
  -> 상태 전환
  -> 다음 deadline 갱신 또는 member 제거
  -> 실패 시 backoff 시각으로 재등록
```

ZSET은 조회 최적화를 위한 파생 인덱스다. 토론 진행 상태의 권위 있는 데이터는 계속 `DebateRoomSession`이다.

### 6.2 LiveKit 정책 재조정 분리

정상 상태 변경은 기존처럼 즉시 LiveKit에 반영한다.

- 토론 시작
- 자동·수동 단계 전환
- pause/resume
- 교사 media override
- LiveKit participant activate/reconcile

주기적 안전 재조정은 별도 ZSET으로 분리한다.

```text
Redis ZSET key: debate:schedule:media-reconcile
member: debateRoomId
score: nextReconcileAtEpochMillis
기본 간격: 5초
```

- LiveKit activate 성공 방만 등록한다.
- 한 번에 제한된 batch만 처리한다.
- 처리 후 `now + reconcileInterval`로 갱신한다.
- FINISHED, 삭제, 세션 TTL 만료 시 제거한다.
- 동시에 등록된 방의 호출 시각을 분산한다.

### 6.3 저주기 무결성 점검

세션 저장 후 ZSET 갱신만 실패하면 자동 전환이 누락될 수 있다. 이를 막기 위해 60초마다 한 번만 전체 session과 파생 ZSET을 비교한다.

- 누락된 deadline member 복구
- 잘못된 score 교정
- FINISHED·삭제·TTL 만료 stale member 제거
- LiveKit API 호출 금지

전체 scan은 분당 약 120회에서 최대 1회로 줄어든다.

### 6.4 상태별 인덱스 규칙

| 상태 변경 | Stage deadline | Media reconcile |
| --- | --- | --- |
| WAITING 생성/역할 변경 | 미등록 | activate 성공 시 등록 |
| PREPARING 시작 | `stageEndsAt` 등록 | 유지 |
| IN_PROGRESS/다음 PREPARING | 새 `stageEndsAt` 갱신 | 유지 |
| PAUSED | 제거 | 유지 |
| RESUMED | 재계산된 deadline 등록 | 유지 |
| FINISHED | 제거 | 제거 |
| DEBATE_ABORTED/삭제 | 제거 | 제거 |
| 세션 없음/TTL 만료 | stale member 제거 | stale member 제거 |
| 자동 전환 실패 | backoff 시각 등록 | 기존 일정 유지 |

## 7. 구현 계획

### Phase 0 — 작업 기록과 기준선 고정

- 이 문서를 생성하고 이후 모든 이벤트를 기록한다.
- 실행 기준 커밋을 고정한다.
- 기존 미커밋 변경이 있다면 별도 worktree를 사용한다.
- 측정 하네스와 동작 변경을 서로 다른 커밋으로 분리한다.

완료 조건:

- 기준 커밋과 환경 정보가 기록되어 있다.
- Before/After가 같은 하네스를 사용하도록 실행 방법이 고정되어 있다.

### Phase 1 — Before 측정 하네스 및 기준값 확보

- counting fake/spy로 repository 및 LiveKit 호출 수를 측정한다.
- 성능 테스트는 기본 unit test와 분리한다.
- Redis `INFO commandstats`를 측정한다.
- JFR 또는 동등한 JVM profile을 60초 수집한다.
- Before 원본 결과를 CSV/Markdown으로 저장한다.

완료 조건:

- S1~S6 시나리오의 Before 결과가 존재한다.
- 동일 조건에서 5회 반복 가능하다.
- 예상값과 실측값의 차이가 기록되어 있다.

### Phase 2 — Redis schedule index 구현

예상 신규 파일:

- `backend/src/main/java/com/ssafy/MalhaeBom/debate/repository/DebateScheduleIndex.java`
- `backend/src/main/java/com/ssafy/MalhaeBom/debate/repository/RedisDebateScheduleIndex.java`
- `backend/src/test/java/com/ssafy/MalhaeBom/debate/repository/RedisDebateScheduleIndexTests.java`

필수 동작:

- stage deadline 등록/갱신/제거
- due room batch 조회
- media reconcile 등록/갱신/제거
- stale member 제거
- 중복 `ZADD` 멱등성
- score overwrite

### Phase 3 — 자동 단계 전환 교체

예상 수정 파일:

- `DebateStateScheduler.java`
- `DebateStageTransitionService.java`
- `DebateStageTransitionServiceTests.java`

변경 내용:

- `findAll()` 기반 자동 전환 제거
- due room ID만 처리
- lock 내부에서 session 재검증
- 성공 시 다음 deadline 갱신
- 종료 시 deadline 제거
- 실패 시 retry backoff score 등록
- 수동 전환 후 stale deadline 덮어쓰기

### Phase 4 — 세션 상태 변경과 인덱스 연결

예상 수정 파일:

- `DebateStartService.java`
- `DebateControlService.java`
- `DebateRoomService.java`

변경 내용:

- 시작 성공 후 첫 deadline 등록
- pause 시 deadline 제거
- resume 시 재계산된 deadline 등록
- FINISHED/abort/delete 시 모든 schedule member 제거
- Redis/JPA 저장 실패 시 기존 보상 정책 유지

### Phase 5 — 미디어 재조정 분리

예상 신규·수정 파일:

- `DebateMediaReconcileScheduler.java`
- `LiveKitParticipantActivationService.java`
- `LiveKitParticipantReconcileService.java`
- `DebateControlExecutor.java`
- `application.properties`

변경 내용:

- stage scheduler의 미만료 방 `enforceCurrentPolicy()` 제거
- activate 성공 시 media ZSET 등록
- 기본 5초·batch 기반 안전 재조정
- 처리 시각 분산
- stale room 자동 제거

### Phase 6 — 인덱스 무결성 점검

예상 신규 파일:

- `DebateScheduleIntegrityScheduler.java`

변경 내용:

- 60초마다 전체 session과 ZSET 비교
- 누락·오염 인덱스 복구
- safety scan duration 기록
- LiveKit 호출이 발생하지 않는지 테스트

### Phase 7 — After 측정과 결과 확정

- Before와 동일한 환경 및 하네스로 5회 반복한다.
- median, p95, p99, max를 비교한다.
- 기능 회귀 테스트를 실행한다.
- 합격 기준을 충족하지 못하면 원인과 조정값을 이벤트로 남기고 다시 측정한다.
- 최종 결과와 남은 한계를 이 문서에 기록한다.

## 8. 성능 측정 계획

### 8.1 공통 조건

- 동일 PC 또는 EC2
- 동일 Docker, Java, Redis, LiveKit 버전
- 동일 JVM heap 및 container resource limit
- 측정 전 Redis 테스트 데이터 초기화
- 측정 전 `CONFIG RESETSTAT`
- 30초 warm-up
- 60초 measurement
- 시나리오마다 5회 반복
- median, p95, p99, max 기록

### 8.2 시나리오

| ID | 상태 | 규모 | 목적 |
| --- | --- | --- | --- |
| S1 | WAITING, LiveKit 미연결 | 1/10/100/500방 | 유휴 방 비용 측정 |
| S2 | IN_PROGRESS, 만료 전 | 1/10/100방, 방당 4명 | steady-state 비용 측정 |
| S3 | IN_PROGRESS, 만료 시각 분산 | 10/100방 | 일반 전환 지연 측정 |
| S4 | 동일 시각 만료 | 10/50/100방 | burst 및 backlog 측정 |
| S5 | pause/resume/manual advance 경합 | 10방 | stale deadline 방지 |
| S6 | LiveKit 조회 지연 주입 | 10방, 100/500/1000ms | 외부 API 지연 전파 측정 |

### 8.3 지표

Redis:

- 전체 command 수
- `HGETALL`, keyspace index 명령 수
- `ZRANGEBYSCORE`, `ZADD`, `ZREM` 수
- command별 누적 usec
- stale member 수

LiveKit:

- `listParticipants` 총 호출 수 및 QPS
- RoomService duration p50/p95/p99
- participant/track update 호출 수
- 실패·retry 수

Backend:

- scheduler tick p50/p95/p99/max
- tick당 due room 수와 처리 room 수
- due backlog 크기
- room lock 대기시간
- process CPU, RSS, heap, GC pause

기능 정확성:

- `transitionLagMs = 상태 이벤트 occurredAt - 이전 stageEndsAt`
- 중복 전환 수
- 누락 전환 수
- `stateVersion` 단조 증가 여부
- pause 중 자동 전환 수
- manual advance 직후 추가 stale 전환 수

### 8.4 측정 도구와 결과 파일

- Mockito counting fake/spy
- `redis-cli INFO commandstats`
- `redis-cli SLOWLOG GET`
- `docker stats --no-stream`
- Java Flight Recorder
- performance profile 전용 LiveKit admin client counter

결과 파일:

```text
docs/performance/debate-scheduler/
  WORKLOG.md
  before-environment.md
  before-results.csv
  after-environment.md
  after-results.csv
  comparison.md
```

## 9. 예상값

다음은 100개 진행 방, 60초, 기존 scheduler 500ms, 변경 후 media reconcile 5초를 가정한 코드 기반 예상값이다. 실측 결과가 아니다.

| 지표 | Before 예상 | After 예상 | 목표 |
| --- | ---: | ---: | ---: |
| 전체 session scan | 약 120회 | 최대 1회 | 99% 이상 감소 |
| 미만료 room session 재조회 | 약 12,000회 | stage hot path 0회 | 95% 이상 감소 |
| LiveKit policy/list 호출 | 약 12,000회 | 약 1,200회 | 90% 이상 감소 |
| 자동 전환 탐지 | 최대 약 500ms + 처리시간 | 최대 250~500ms + 처리시간 | 악화 없음 |
| 비정상 media drift 복구 | 약 500ms | 최대 5초 | 명시적 트레이드오프 |

## 10. 합격 기준

### 성능

- S1 100개 WAITING 방에서 hot-path session 재조회와 LiveKit API 호출이 0건이다.
- 전체 session scan이 60초당 최대 1회다.
- S2 100개 IN_PROGRESS 방에서 LiveKit `listParticipants` 호출이 Before보다 90% 이상 감소한다.
- S2 Redis 전체 command 수가 Before보다 80% 이상 감소한다.
- 만료 방이 없을 때 room 수 증가에 따른 scheduler tick p95 증가 폭이 20% 이내다.

### 지연과 정합성

- S3 10개 방의 `transitionLagMs` p99가 1,000ms 이하다.
- S4 50개 동시 만료에서 누락·중복 전환이 0건이다.
- pause 중 자동 전환이 0건이다.
- manual advance 직후 stale deadline 전환이 0건이다.
- room별 `stateVersion`이 단조 증가한다.

### 회귀 방지

- 시작, 자동/수동 전환, 마지막 단계 종료 테스트 통과
- pause/resume 테스트 통과
- abort/delete 테스트 통과
- LiveKit 실패 시 이전 Redis 상태 유지 및 backoff 테스트 통과
- FINISHED/삭제/TTL 만료 후 stale ZSET member 0건
- Backend 전체 테스트 통과

CPU와 RSS는 환경 변동이 크기 때문에 단독 합격 기준으로 사용하지 않고 보조 지표로 보고한다.

## 11. 결정 및 위험 기록

### 확정한 결정

- 전체 session scan을 deadline ZSET 기반 due-room 조회로 교체한다.
- 권위 있는 상태는 계속 `DebateRoomSession`으로 유지한다.
- ZSET 결과를 사용하기 전에 lock 내부에서 session을 재검증한다.
- 정상 media 변경은 즉시 적용한다.
- 안전 media reconcile 기본값은 우선 5초로 측정한다.
- 파생 인덱스 누락을 60초 safety scan으로 복구한다.

### 미확정 결정

- stage scheduler 최종 주기: 250ms 또는 500ms
- deadline/media batch size
- media reconcile 최종 주기: 1초, 2초 또는 5초
- 50개 이상 동시 만료 시 worker 분리 여부

### 주요 위험

| 위험 | 완화 |
| --- | --- |
| session 저장 성공 후 ZSET 갱신 실패 | 실패 로그와 60초 safety scan에서 멱등 복구 |
| manual advance와 due deadline 경합 | room lock 내부 실제 session 재검증 및 score overwrite |
| batch 초과로 전환 지연 | due backlog 기록, batch 조정, 필요 시 제한된 연속 batch |
| media drift 복구가 최대 5초로 증가 | 정상 이벤트 즉시 적용, 1/2/5초 결과 비교, 필요 시 webhook 후속 분리 |
| 동시 다수 RoomService 호출 | next-run 시각 분산 및 batch limit |
| 배포 시 기존 진행 세션에 index 없음 | 진행 중 토론이 없는 배포 창 사용; 완전한 재시작 복구는 비범위 |
| 다중 Backend 중복 처리 | 현재 단일 Backend 전제; 향후 Lua claim/distributed lock 별도 ADR |

## 12. 이벤트 로그

### EVT-0001 — 전체 session scan 병목 후보 확인

- 시각: 2026-08-04T15:05:00+09:00
- 유형: DISCOVERY
- 단계: Phase 0
- 상태: INFO
- 작업: Backend, Redis, LiveKit 제어 경로를 읽고 반복 호출 구조를 확인했다.
- 근거: `DebateStateScheduler`가 500ms마다 `advanceExpiredStages()`를 실행하고, 서비스가 `findAll()` 후 room별 `findById()`와 미디어 정책 재적용을 수행한다.
- 결과: 방 수에 비례해 Redis 역직렬화와 LiveKit 관리 API 호출이 증가하는 구조를 1순위 성능개선 후보로 선정했다.
- 영향: 성능개선 범위를 debate scheduler와 연계된 Redis/LiveKit 경로로 한정했다.
- 관련 파일/명령: `DebateStateScheduler.java`, `DebateStageTransitionService.java`, `DebateControlExecutor.java`, `LiveKitControlService.java`
- 다음 작업: Before 측정 하네스를 먼저 고정한다.

### EVT-0002 — Deadline ZSET 기반 목표 구조 선택

- 시각: 2026-08-04T15:05:00+09:00
- 유형: DECISION
- 단계: Phase 0
- 상태: SUCCESS
- 작업: 전체 scan 대안을 비교하고 deadline ZSET + 별도 media reconcile 구조를 선택했다.
- 근거: 단순 scheduler 주기 증가는 O(room 수) 비용을 유지하고 자동 전환 지연만 늘린다. JVM per-room timer는 현재 Redis 상태와 분리되고 향후 확장성이 낮다.
- 결과: stage deadline ZSET, media reconcile ZSET, 60초 integrity scan을 목표 구조로 확정했다.
- 영향: 자동 전환 hot path와 LiveKit safety policy를 서로 다른 주기와 책임으로 운영한다.
- 관련 파일/명령: `.omx/plans/debate-scheduler-deadline-index-performance.md`
- 다음 작업: 측정 코드와 동작 변경을 분리해 Before 수치를 확보한다.

### EVT-0003 — 추적 문서 생성 및 실행 기준 커밋 갱신

- 시각: 2026-08-04T15:05:00+09:00
- 유형: CHANGE
- 단계: Phase 0
- 상태: SUCCESS
- 작업: append-only 작업 기록 문서를 생성하고 기존 계획을 이 문서에 통합했다.
- 근거: 개선 과정의 결정, 실패, 테스트, 성능 수치를 한 위치에서 추적할 필요가 있다.
- 결과: 이 문서를 작업의 기록 기준으로 지정했다. 최초 계획 시점 이후 HEAD가 변경되어 실행 기준을 `39e6459d613216d0c3278ffae6b54f2bd5cd7f44`로 갱신했다.
- 영향: 이후 발생하는 모든 작업 이벤트는 이 문서 하단에 추가한다.
- 관련 파일/명령: `docs/performance/debate-scheduler/WORKLOG.md`, `git rev-parse HEAD`, `git status --short --branch`
- 다음 작업: Phase 1 Before 측정 하네스 설계와 구현을 시작한다.

### EVT-0004 — dev 동기화 영향 분석 및 Before 기준 변경

- 시각: 2026-08-04T15:24:50+09:00
- 유형: DECISION
- 단계: Phase 0
- 상태: SUCCESS
- 작업: 최신 `dev`에서 생성한 성능개선 브랜치와 이전 실행 기준 `39e6459d613216d0c3278ffae6b54f2bd5cd7f44`의 차이를 비교하고 기존 Deadline ZSET 계획에 미치는 영향을 분석했다.
- 근거: 현재 `perf/S15P11A605-284-debate-session-performance`, 로컬 `dev`, `origin/dev`와 merge-base가 모두 `df03b2a9f7a7c0590c9db36df9dcc77200ff68f4`를 가리킨다. `39e6459..df03b2a`의 변경은 `GlobalExceptionHandler`, `NotificationStreamService`와 각 테스트에 한정되며, debate scheduler·Redis session·LiveKit control 관련 계획 대상 파일의 diff는 없다.
- 결과: 실제 Before 측정 기준을 `df03b2a9f7a7c0590c9db36df9dcc77200ff68f4`로 변경하고 성능개선 작업 Jira를 현재 브랜치 기준 `S15P11A605-284`로 식별했다. Stage deadline ZSET, media reconcile ZSET, 60초 integrity scan 계획은 변경 없이 유지한다.
- 영향: 알림 SSE 변경은 scheduler 구조에 직접 영향을 주지 않는다. 전체 애플리케이션 자원 측정 시 SSE heartbeat가 잡음이 되지 않도록 알림 구독 없이 실행하거나 Before/After의 구독 수를 동일하게 유지한다.
- 관련 파일/명령: `git status --short --branch`, `git rev-parse HEAD`, `git rev-parse dev`, `git rev-parse origin/dev`, `git merge-base HEAD origin/dev`, `git diff --name-status 39e6459..HEAD`, `GlobalExceptionHandler.java`, `NotificationStreamService.java`
- 다음 작업: 이 작업 로그를 Git에 포함한 뒤 `df03b2a9f7a7c0590c9db36df9dcc77200ff68f4` 기준으로 Phase 1 Before 측정 하네스를 구현하고 기준값을 수집한다.

### EVT-0005 — Before 측정 하네스 추가

- 시각: 2026-08-04T15:41:12+09:00
- 유형: CHANGE | TEST | FIX
- 단계: Phase 1
- 상태: SUCCESS
- 작업: 운영 코드를 변경하지 않고 현재 `findAll()` 기반 scheduler 경로를 반복 호출하는 counting harness를 추가했다. JUnit `performance` 태그와 Gradle `performanceTest` 태스크로 기본 단위 테스트와 실행을 분리했다.
- 근거: Before/After가 동일한 호출 경로와 카운터 공식을 사용해야 Deadline ZSET 도입 전후의 전체 scan, room 재조회, 미디어 정책 재적용, 전환 호출량을 비교할 수 있다. 실제 Redis·LiveKit·container 자원 측정은 counting harness 수치와 의미가 다르므로 후속 EVT-0006으로 분리한다.
- 결과: `WAITING`, `IN_PROGRESS_NOT_EXPIRED`, `EXPIRED_PREPARING_BURST` 시나리오와 방 수, tick, warm-up tick, 기준 커밋, 출력 경로를 Gradle 속성으로 설정할 수 있다. 기본값은 1/10/100/500방, 120 tick, 10 warm-up tick이며 500ms 주기의 60초 상당 호출량을 sleep 없이 재현한다. 하네스는 `findAll`, `findById`, `enforceCurrentPolicy`, media apply, 실제 전환 수와 tick p50/p95/p99/max를 CSV로 기록하고 결정적인 호출 수 공식을 assertion으로 검증한다. 최초 축소 smoke에서 `logical_window_seconds`가 정수 나눗셈으로 3 tick을 1.000초로 기록하는 오류를 발견했고, 부동소수점 계산으로 수정한 뒤 1.500초가 기록되는 것을 재검증했다.
- 영향: 기본 `test` 태스크는 `performance` 태그를 제외하므로 CI 단위 테스트 시간과 의미를 유지한다. `performanceTest` 결과의 tick 시간은 같은 환경의 Before/After 비교용이며 실제 Redis command, LiveKit latency, CPU/RSS 실측으로 해석하지 않는다.
- 관련 파일/명령: `backend/build.gradle`, `backend/src/test/java/com/ssafy/MalhaeBom/debate/service/DebateSchedulerPerformanceTests.java`, `backend/build/reports/performance/debate-scheduler/before-counting-harness.csv`; `backend\gradlew.bat performanceTest --tests "*DebateSchedulerPerformanceTests" -PdebateSchedulerPerfRoomCounts=1,10 -PdebateSchedulerPerfTicks=3 -PdebateSchedulerPerfWarmupTicks=1 -PdebateSchedulerPerfBaselineCommit=df03b2a9f7a7c0590c9db36df9dcc77200ff68f4` 성공(6개 CSV row, 1 test, failure/error 0); `backend\gradlew.bat test` 성공(65 suites, 264 tests, failure/error 0), 기본 test에 performance test 미포함; `git diff --check` 성공.
- 다음 작업: EVT-0006에서 기준 커밋 `df03b2a9f7a7c0590c9db36df9dcc77200ff68f4`와 고정 환경을 기록하고, 전체 room 규모·120 tick·5회 반복 결과 및 Redis/JVM/container 실측을 `before-environment.md`와 `before-results.csv`에 저장한다.

### EVT-0006 — Before 기준 측정 및 결과 고정

- 시각: 2026-08-04T16:46:13+09:00
- 유형: BENCHMARK | TEST | FAILURE | FIX | CHANGE
- 단계: Phase 1
- 상태: PARTIAL
- 작업: 기준 커밋 `df03b2a9f7a7c0590c9db36df9dcc77200ff68f4`에서 counting baseline을 5회 반복하고, 기존 개발 Redis와 분리한 Redis 7.4.10 컨테이너에서 실제 repository command와 JVM tick 시간을 표본 측정했다. 실행 환경, 명령, 결과, 실패, 해석 제한을 별도 문서와 82행 원시 CSV로 고정했다.
- 근거: counting fake만으로는 전체 scan의 결정적 호출량은 검증할 수 있지만 Spring Data Redis의 중복 명령과 역직렬화 비용은 알 수 없다. 반대로 실제 Redis 측정만으로는 외부 환경 변동 때문에 호출 공식을 안정적으로 비교하기 어렵기 때문에 두 측정을 분리했다.
- 결과: 500ms 주기의 60초 상당인 120 tick 기준 100방에서 `findAll=120`, `findById=12,000`, media policy 확인 `12,000`이 5회 모두 확인됐다. 격리 Redis 표본은 tick마다 `SMEMBERS 1회 + HGETALL (2 × 방 수)회`를 확인했다. 100방·20 tick의 중앙값은 S1 p50 203.502ms, S2 p50 178.125ms였고, 500방·5 tick 단기 표본은 각각 p50 849.610ms와 817.187ms로 500ms 주기를 초과했다. 측정 종료 시 격리 Redis `SLOWLOG LEN=0`, `DBSIZE=0`을 확인하고 임시 컨테이너를 삭제했다.
- 실패 및 수정: `docker stats --no-stream` 20회 수집은 60초 제한을 초과해 8회 표본으로 축소했다. Gradle JVM argument 방식의 JFR은 옵션 마지막 문자 절단과 MS949 환경의 한글 경로 손상으로 실패했다. JDK `Recording` API를 테스트 내부에서 사용하도록 변경한 뒤 83초·5,775,454 bytes JFR을 생성했고 `jfr summary` 판독에 성공했다.
- 영향: Before 호출량과 Redis command 증폭은 재현 가능한 기준으로 확보했다. 다만 500방 Redis는 1회·5 tick 단기 표본이고 S3 분산 만료, S5 수동 전환 경합, S6 주입 LiveKit 지연 및 S4 실제 외부 부하는 측정하지 않아 Phase 1 상태를 `PARTIAL`로 유지한다. 실제 운영 코드 변경은 없다.
- 관련 파일/명령: `backend/build.gradle`, `backend/src/test/java/com/ssafy/MalhaeBom/debate/service/DebateSchedulerPerformanceTests.java`, `backend/src/test/java/com/ssafy/MalhaeBom/debate/service/DebateSchedulerRedisPerformanceTests.java`, `docs/performance/debate-scheduler/before-environment.md`, `docs/performance/debate-scheduler/before-results.csv`; `performanceTest`, `redisPerformanceTest`, `docker stats --no-stream`, `redis-cli INFO commandstats`, `redis-cli SLOWLOG LEN`, `jfr summary`.
- 다음 작업: EVT-0007에서 S3/S5/S6을 모두 성능 벤치마크로 확장하지는 않고, Deadline ZSET 구현 전후의 정합성을 판정할 최소 fixture와 회귀 테스트 범위를 확정한 뒤 Phase 2 구현으로 이동한다.

### EVT-0007 — Before 산출물 회귀 검증 및 PowerShell 명령 수정

- 시각: 2026-08-04T16:49:52+09:00
- 유형: TEST | FAILURE | FIX
- 단계: Phase 1
- 상태: SUCCESS
- 작업: 기본 회귀 테스트, counting 하네스 축소 실행, 원시 CSV 공식, JFR artifact, 임시 Redis 정리를 다시 검증했다.
- 근거: 성능 태그 분리가 기존 테스트를 누락시키지 않고, 저장한 원시 결과가 하네스 출력과 같은 공식에 맞으며, 측정용 컨테이너가 남지 않았음을 작업 종료 전에 확인해야 한다.
- 결과: 기본 테스트 65 suites·264 tests가 failure/error 0으로 통과했다. counting smoke는 6행을 생성했고, `before-results.csv`는 총 82행(counting 50, isolated Redis 32), 기준 커밋 불일치 0건, Redis command 공식 불일치 0건이었다. Redis 성능 테스트 XML은 1 test, failure/error 0이며 JFR 크기는 5,775,454 bytes다. `git diff --check`도 통과했고 임시 Redis 컨테이너는 남아 있지 않다.
- 실패 및 수정: 최초 smoke 명령은 쉼표가 포함된 Gradle 속성을 PowerShell이 분리해 parser error가 발생했다. 두 번째 명령은 출력 경로 인수가 잘못 전달되어 Gradle이 `.csv`를 task로 해석했다. 속성을 PowerShell 배열에 각각 한 인수로 담고 별도 출력 경로를 제거한 뒤 같은 smoke를 성공시켰다. 제품 코드나 하네스 로직의 실패는 아니다.
- 영향: EVT-0006의 Before 결과와 테스트 분리 동작을 재검증했다. 문서에 기록한 수치와 원시 CSV는 유지한다.
- 관련 파일/명령: `backend\gradlew.bat test`, `backend\gradlew.bat performanceTest`, `backend/build/test-results`, `backend/build/reports/performance/debate-scheduler`, `git diff --check`, `docker ps -a`.
- 다음 작업: Phase 2 전에 S3/S5/S6의 최소 정합성 fixture를 확정하고 Deadline ZSET 저장소 계약과 scheduler 전환 경계를 구현한다.

### EVT-0008 — Redis 성능 하네스 FLUSHDB 안전 가드 추가

- 시각: 2026-08-04T16:53:45+09:00
- 유형: DISCOVERY | CHANGE | TEST | FAILURE | FIX
- 단계: Phase 1
- 상태: SUCCESS
- 작업: `redisPerformanceTest`를 인수 없이 실행하면 기본 `localhost:6379`에 연결해 `FLUSHDB`할 수 있는 위험을 발견했다. Redis host·port와 `ISOLATED_REDIS_ONLY` 확인값을 모두 명시하지 않으면 Gradle task가 테스트 시작 전에 실패하도록 이중 가드를 추가했다. 테스트의 `@AfterEach` 정리도 확인값이 있을 때만 `FLUSHDB`를 실행한다.
- 근거: 성능 테스트는 opt-in이어도 개발자가 IDE나 Gradle에서 잘못 실행할 수 있다. 측정 편의보다 기존 Redis 데이터 보호가 우선이며, 단순 태그 분리만으로 파괴적 test fixture를 충분히 격리할 수 없다.
- 결과: 인수 없는 `redisPerformanceTest`가 Redis 연결 전에 의도한 안내문과 함께 exit 1로 차단됐다. 새 임시 Redis에서 host·port·ack를 명시한 1방·2 tick smoke는 성공했고 1개 결과 행과 Redis command 7회를 기록했다. `@AfterEach` 이후 `DBSIZE=0`을 확인하고 해당 컨테이너를 삭제했다. 변경 후 기본 테스트 65 suites·264 tests도 failure/error 0으로 다시 통과했다.
- 실패 및 수정: 최초 후처리 검증은 PowerShell이 1행 CSV를 단일 객체로 반환해 `$rows.Count`가 비어 있는 바람에 중단됐다. `@(Import-Csv ...)`로 배열을 강제한 뒤 `DBSIZE=0`, 결과 1행을 재검증하고 보존돼 있던 임시 컨테이너를 삭제했다.
- 영향: 기존 개발 Redis를 실수로 초기화할 가능성을 줄였다. 이전 Before 측정 결과와 운영 코드 동작에는 영향이 없다. 재현 명령에는 `-PdebateSchedulerRedisFlushAck=ISOLATED_REDIS_ONLY`가 추가됐다.
- 관련 파일/명령: `backend/build.gradle`, `backend/src/test/java/com/ssafy/MalhaeBom/debate/service/DebateSchedulerRedisPerformanceTests.java`, `docs/performance/debate-scheduler/before-environment.md`; `redisPerformanceTest`, `redis-cli DBSIZE`, `backend\gradlew.bat test`.
- 다음 작업: Phase 2 진입 전에 Deadline ZSET의 정합성 acceptance test로 사용할 S3/S5/S6 최소 fixture를 정리한다.

### EVT-0009 — Stage Deadline ZSET 저장소 계약 구현

- 시각: 2026-08-04T18:43:48+09:00
- 유형: DECISION | CHANGE | TEST | FAILURE | FIX
- 단계: Phase 2
- 상태: SUCCESS
- 작업: 기준 HEAD `b18a4d1eeaaa7d957756996fd171b652a95a6351`에서 `debate:schedule:stage-deadline` ZSET의 저장소 계약과 Redis 구현을 추가했다. 이번 단계는 `scheduleStage`, `findDueStages`, `removeStage`까지만 포함하고 기존 scheduler와 상태 전환 서비스에는 연결하지 않았다.
- 근거: ZSET은 권위 있는 상태가 아니라 due room 후보를 찾는 파생 인덱스다. 따라서 실제 전환 경로를 바꾸기 전에 score 정렬·batch limit·멱등 score 갱신·제거 동작을 실제 Redis에서 독립 검증해야 한다. S3 분산 만료는 서로 다른 score 정렬, S4 동시 만료는 동일 score 다중 member, S5 수동 전환과 S6 실패 backoff는 동일 room score overwrite fixture로 최소화했다.
- 결과: 동일 시각 다중 방 조회, due score 정렬과 limit, 같은 방 재등록 시 단일 member score 덮어쓰기, 존재하거나 없는 방의 멱등 제거를 격리 Redis 통합 테스트 4개로 검증했다. 테스트 종료 후 deadline key 0건, `DBSIZE=0`을 확인하고 임시 Redis 컨테이너를 삭제했다. 인수 없는 `redisIntegrationTest`도 Redis 연결 전에 차단되는 것을 확인했다.
- 실패 및 수정: 계약 테스트를 구현보다 먼저 추가해 `DebateScheduleIndex`, `RedisDebateScheduleIndex` 부재로 `compileTestJava`가 의도대로 실패했다. 인터페이스와 `StringRedisTemplate.opsForZSet()` 구현을 추가한 뒤 컴파일과 통합 테스트가 성공했다.
- 영향: Deadline 인덱스를 독립적으로 사용할 수 있게 됐지만 아직 운영 scheduler는 기존 `findAll()` 경로를 사용하므로 성능과 런타임 동작은 바뀌지 않는다. 기본 `test`는 외부 Redis가 필요한 `redis-integration` 태그를 제외하며 기존 65 suites·264 tests가 failure/error 0으로 통과했다.
- 관련 파일/명령: `backend/build.gradle`, `backend/src/main/java/com/ssafy/MalhaeBom/debate/repository/DebateScheduleIndex.java`, `backend/src/main/java/com/ssafy/MalhaeBom/debate/repository/RedisDebateScheduleIndex.java`, `backend/src/test/java/com/ssafy/MalhaeBom/debate/repository/RedisDebateScheduleIndexTests.java`; `backend\gradlew.bat compileTestJava`, `backend\gradlew.bat redisIntegrationTest`, `backend\gradlew.bat test`, `redis-cli EXISTS`, `redis-cli DBSIZE`.
- 다음 작업: EVT-0010에서 scheduler가 due room ID만 조회하도록 전환 경로를 분리하고, room lock 안에서 실제 `DebateRoomSession.stageEndsAtEpochMillis`를 재검증한 뒤 성공·종료·실패 backoff에 맞춰 ZSET score를 갱신한다.

### EVT-0010 — Redis 통합 테스트 직접 실행 안전 경계 보강

- 시각: 2026-08-04T18:47:04+09:00
- 유형: REVIEW | FIX | TEST
- 단계: Phase 2
- 상태: SUCCESS
- 작업: Gradle 전용 태스크를 거치지 않고 IDE에서 `RedisDebateScheduleIndexTests`를 직접 실행할 때도 격리 Redis 확인값을 요구하도록 테스트 클래스의 Dynamic Property 초기화 경계에 검증을 추가했다.
- 근거: 통합 테스트는 전체 DB를 비우지는 않지만 실제 `debate:schedule:stage-deadline` 키를 전후 삭제한다. Gradle `doFirst` 가드만으로는 IDE 직접 실행을 막지 못하므로 테스트 자체도 방어해야 한다.
- 결과: `debate.scheduler.redis.flush-ack=ISOLATED_REDIS_ONLY`를 포함한 격리 Redis 통합 테스트 4개가 다시 통과했고 종료 후 deadline key 0건, `DBSIZE=0`을 확인했다. 임시 컨테이너를 삭제한 뒤 기본 65 suites·264 tests도 failure/error 0으로 재검증했다.
- 영향: 운영 구현과 저장소 계약은 바뀌지 않았고 테스트 실행 안전성만 강화됐다. 다음 scheduler 연결 이벤트 ID는 `EVT-0011`로 이어간다.
- 관련 파일/명령: `backend/src/test/java/com/ssafy/MalhaeBom/debate/repository/RedisDebateScheduleIndexTests.java`; `backend\gradlew.bat redisIntegrationTest`, `redis-cli EXISTS`, `redis-cli DBSIZE`, `backend\gradlew.bat test`.
- 다음 작업: EVT-0011에서 due room 기반 자동 전환과 성공·종료·실패 backoff의 deadline 갱신을 연결한다.

### EVT-0011 — Stage Deadline 생명주기 동기화 연결

- 시각: 2026-08-04T19:06:03+09:00
- 유형: DECISION | CHANGE | TEST | FAILURE | FIX
- 단계: Phase 2
- 상태: SUCCESS
- 작업: `DebateRoomSession` 저장 결과를 Deadline ZSET에 반영하는 `DebateStageDeadlineSynchronizer`를 추가하고 토론 시작, 자동·수동 단계 전환, 일시정지·재개, 토론방 삭제 경로에 연결했다. 활성 상태(`PREPARING`, `IN_PROGRESS`)이면서 일시정지가 아니고 deadline이 존재할 때만 등록하며, 나머지 상태와 삭제 시에는 member를 제거한다.
- 근거: scheduler를 곧바로 due-room 조회로 전환하면 기존 진행 세션이나 갱신 누락 세션이 ZSET에 없어서 자동 전환이 멈출 수 있다. 먼저 권위 있는 Redis session의 저장이 성공한 뒤 파생 인덱스를 동기화하고, 현재 전체 scan scheduler를 fallback으로 유지하는 순서가 안전하다.
- 결과: 시작 성공 후 deadline 등록, 단계 전환 성공 후 score 갱신 또는 종료 시 제거, pause 시 제거와 resume 시 재등록, 방 삭제 시 제거가 연결됐다. LiveKit 또는 RDB 반영 실패로 session 저장이 취소되는 경로와 deadline과 무관한 참가자 media override 변경은 인덱스를 건드리지 않는다. 실제 Redis에서 `speech 등록 → pause 제거 → resume 재등록` 생명주기를 포함한 통합 테스트 5개가 통과했다.
- 실패 및 수정: 구현 전 계약 테스트는 동기화 클래스 부재로 의도대로 컴파일 실패했다. 첫 서비스 연결 패치에서 media override 저장 직후 동기화 호출이 잘못 들어간 것을 코드 점검으로 발견해 제거하고 pause/resume 저장 경로로 이동했다. 파생 인덱스 장애가 이미 저장된 권위 session과 사용자 요청까지 실패시키지 않도록 동기화 예외는 로그만 남기고 기존 전체 scan fallback이 처리하게 했다. 최종 검증을 묶은 첫 PowerShell 명령은 Git의 LF→CRLF 경고를 terminating error로 취급해 중단됐고, 검증 항목을 분리해 실제 종료 코드 기준으로 `git diff --check`, conflict marker 0건, 임시 Redis container 0건을 재확인했다.
- 영향: Deadline ZSET이 실제 session 생명주기를 따라 채워지기 시작하지만 scheduler는 아직 `findAll()`을 사용하므로 런타임 성능은 바뀌지 않는다. 전체 scan을 제거하기 전에는 동기화 실패나 기존 세션의 인덱스 누락을 복구하는 60초 integrity scan 또는 동등한 fallback을 먼저 보강해야 한다.
- 관련 파일/명령: `DebateStageDeadlineSynchronizer.java`, `DebateStartService.java`, `DebateStageTransitionService.java`, `DebateControlService.java`, `DebateRoomService.java`, `DebateStageDeadlineSynchronizerTests.java`, `RedisDebateScheduleIndexTests.java`; 관련 서비스 테스트 성공, 격리 Redis 통합 테스트 1 suite·5 tests 성공, `backend\gradlew.bat test` 66 suites·268 tests failure/error 0, 1방·2 tick counting 성능 하네스 smoke 성공.
- 다음 작업: EVT-0012에서 deadline 누락 복구 안전장치를 먼저 추가한 뒤 scheduler가 batch 단위 due room ID를 조회하도록 전환하고, room lock 내부에서 권위 session의 상태·deadline을 재검증한다.

### EVT-0012 — Due-room scheduler 전환과 Deadline integrity scan 추가

- 시각: 2026-08-04T19:34:16+09:00
- 유형: DECISION | CHANGE | TEST | BENCHMARK | FAILURE | FIX
- 단계: Phase 2·3·5·6 일부
- 상태: SUCCESS
- 작업: 500ms 자동 전환 hot path를 `DebateRoomSessionRepository.findAll()` 전체 조회에서 `debate:schedule:stage-deadline` ZSET의 due room ID batch 조회로 교체했다. 기본 batch는 100이며 `debate.state.scheduler-batch-size`로 조정할 수 있다. 후보마다 기존 striped room lock 안에서 권위 session을 다시 읽어 상태·pause·실제 deadline을 재검증하고, 삭제된 session은 ZSET에서 제거하며 future deadline과 inactive 상태는 현재 session 기준으로 인덱스를 덮어쓴다. 자동 전환 실패는 기존 지수 backoff의 retry 시각을 ZSET score로 등록해 같은 실패 방이 매 tick 제어를 재시도하지 않게 했다.
- integrity scan: `DebateStageDeadlineIntegrityService`와 60초 scheduler를 추가했다. 전체 session ID와 전체 ZSET member의 합집합을 만든 뒤 각 room lock 안에서 session을 다시 조회하므로 scan snapshot 이후 생성·변경·삭제 경합에서도 최신 session을 기준으로 등록하거나 제거한다. 이 서비스는 LiveKit 제어 의존성을 갖지 않으며 파생 인덱스만 복구한다. 기본 주기와 최초 지연은 각각 `debate.state.integrity-scan-delay-ms`, `debate.state.integrity-scan-initial-delay-ms`로 조정할 수 있다.
- 상태 전환 결과: 성공하면 EVT-0011 synchronizer가 다음 stage deadline을 등록하고 종료 시 제거한다. stale due candidate가 현재 future deadline을 가진 경우 score만 바로잡고 전환하지 않는다. 한 room의 session 조회나 전환이 실패해도 retry score를 등록한 뒤 같은 batch의 다음 room을 계속 처리한다. 수동 전환과 자동 후보가 경합해도 lock 내부 재조회에서 새 deadline을 확인하므로 중복 전환하지 않는다.
- 미디어 경계: 기존 500ms 전체 scan에 섞여 있던 `enforceCurrentPolicy` 반복 호출을 hot path에서 제거했다. 시작·단계 전환·pause/resume·교사 제어 시 정상 미디어 정책은 기존 경로에서 즉시 적용된다. 주기적 drift 복구는 다음 media reconcile 단계에서 저빈도 별도 인덱스로 복원한다.
- 성능 결과: 1·10·100·500방, 6 tick counting smoke에서 모든 시나리오의 `findAll=0`, due index 조회=6을 확인했다. 500개 WAITING/비만료 진행 방은 `findById=0`, `enforceCurrentPolicy=0`이었고, 동시 만료 500방은 batch 100으로 6 tick 안에 `findById=500`, media apply=500, 실제 전환=500을 완료했다. 격리 Redis의 500방·5 tick 보조 표본은 WAITING과 비만료 진행 모두 `ZRANGEBYSCORE=5`, `SMEMBERS=0`, `HGETALL=0`, 전체 command=6이었다. 같은 Before 표본은 전체 command=5,006, `SMEMBERS=5`, `HGETALL=5,000`이었다. WAITING tick p50은 849.610ms에서 0.682ms, 비만료 진행은 817.187ms에서 0.594ms로 감소했다. 이 수치는 동일 로컬 격리 Redis의 1회 short smoke 비교이며 최종 Phase 7 반복 측정값은 아니다.
- 실패 및 수정: 구현 전 테스트는 `DebateStageDeadlineIntegrityService`, `findAllStageIds`, retry score API 부재로 의도대로 컴파일 실패했다. 제품 코드 연결 직후에는 기존 counting/Redis 하네스 생성자가 새 `DebateScheduleIndex` 의존성을 전달하지 않아 컴파일이 실패했고, 하네스를 due-room 기준 카운터와 실제 ZSET 조회로 갱신해 해결했다. 이후 제품 테스트 실패는 없었다.
- 검증: due/stale/pause/backoff/room별 실패 격리와 scheduler 위임 단위 테스트 성공, 격리 Redis 통합 테스트 1 suite·6 tests 성공 후 `DBSIZE=0`·deadline key 0건 확인, Backend 전체 68 suites·275 tests failure/error 0, counting·실제 Redis 성능 smoke 성공, 임시 Redis 컨테이너 삭제 확인.
- 영향 및 한계: 자동 전환 idle 비용은 전체 방 수가 아니라 due 후보 수에 비례한다. batch 100은 이번 기준값이며 대규모 동시 만료와 실제 LiveKit 지연을 포함한 최종값은 아니다. 60초 integrity scan 자체의 500방 duration과 단일 Spring scheduler thread에서의 지연 영향은 아직 별도 측정하지 않았다. 완전한 Backend 재시작 복구와 다중 replica 중복 처리는 계속 비범위다.
- 관련 파일: `DebateScheduleIndex.java`, `RedisDebateScheduleIndex.java`, `DebateStageDeadlineSynchronizer.java`, `DebateStageDeadlineIntegrityService.java`, `DebateStageTransitionService.java`, `DebateStateScheduler.java`, 각 단위·Redis 통합·성능 하네스 테스트, `docs/ai/ARCHITECTURE.md`.
- 다음 작업: EVT-0013에서 stage deadline과 분리된 media reconcile 인덱스를 추가하고 1초·2초·5초 후보 주기를 비교해 정상 즉시 제어를 유지하면서 저빈도 drift 복구 비용을 측정한다.

### EVT-0013 — Media reconcile 인덱스 분리와 1·2·5초 비교

- 시각: 2026-08-04T19:57:36+09:00
- 유형: DECISION | CHANGE | TEST | BENCHMARK | FAILURE | FIX
- 단계: Phase 2·5
- 상태: SUCCESS
- 작업: `DebateScheduleIndex`에 `debate:schedule:media-reconcile` ZSET 계약을 추가하고 `DebateMediaReconcileScheduler`를 stage 전환 scheduler와 분리했다. LiveKit participant activate 또는 reconcile 성공 시에만 방을 등록하며, 기본 1초 poll·batch 100으로 due room만 권위 `DebateRoomSession`과 함께 재조회한다. 활성 상태는 `WAITING`, `PREPARING`, `IN_PROGRESS`이고, 성공 시 기본 5초 뒤로 score를 갱신하며 실패·예외는 500ms부터 최대 5초까지 backoff한다. 종료·삭제·stale session은 media member를 제거한다. 외부 LiveKit 호출이 500ms stage tick을 같은 실행 thread에서 막지 않도록 Spring scheduling pool 기본값을 2로 설정했다.
- 호출 분산: 최초 등록 시 room ID 기반 결정적 offset을 5초 구간에 적용해 여러 방의 첫 LiveKit 호출이 같은 tick에 몰리지 않게 했다. 정상적인 시작·단계 전환·pause/resume·교사 media override·participant reconcile은 기존 즉시 제어 경로를 유지하고, 새 scheduler는 클라이언트 누락이나 임의 track 변경으로 생긴 drift만 안전망으로 복구한다. 주기 검증에서 실제 track 제어 실패는 재시도 대상이지만 LiveKit 방에서 이탈한 사용자는 정상적인 비접속 상태로 보고 다음 저빈도 검사로 넘긴다.
- 1·2·5초 비교: 1초 scheduler, batch 100, 60초 논리 구간의 counting harness를 1·10·100·500방에 실행했다. 100방에서는 1초 6,000회, 2초 3,000회, 5초 1,200회로 모두 이상 호출량을 충족해 5초가 1초 대비 LiveKit 정책 호출을 80% 줄였다. 500방에서는 1초가 이상 30,000회 중 6,000회(20%, 종료 시 due 400방), 2초가 15,000회 중 6,000회(40%, due 300방)로 batch 처리량을 초과했다. 5초는 이상·실제 모두 6,000회이고 종료 시 due 0방으로 기본 처리량 안에서 포화 없이 동작했다. 따라서 현재 기본값은 5초로 유지한다.
- 측정 경계: wall-clock 수치는 Redis와 LiveKit을 mock한 동일 JVM counting 값이며 실제 RoomService HTTP 지연을 뜻하지 않는다. 이번 비교의 결정 근거는 due index 조회 60회, room 재조회·정책 적용 호출량, 이상 호출 대비 완료율, 종료 시 backlog다. 기본 5초에서는 scheduler poll 양자화까지 포함한 선택 시점 최대 지연이 약 1.028초였으므로 drift 복구 목표는 대략 5~6초 범위다.
- 실패 및 수정: 구현 전 계약 테스트는 신규 properties·synchronizer·scheduler 부재로 의도대로 컴파일 실패했다. 격리 Redis 첫 실행은 PowerShell이 인용되지 않은 `127.0.0.1` Gradle 인수를 분리해 테스트 전에 실패했으며, native argument를 각각 quoting해 재실행했다. 임시 컨테이너는 첫 실패의 `finally`에서도 정리됐다. 제품 로직 구현 후 관련 테스트와 전체 회귀에서는 추가 실패가 없었다.
- 검증: media due score 정렬·limit·덮어쓰기·멱등 제거와 전체 member 조회를 포함한 격리 Redis 통합 테스트 1 suite·9 tests 성공, 종료 후 `DBSIZE=0`·stage/media key 0건 확인, Backend 전체 70 suites·285 tests failure/error 0, media counting harness 12개 조합 성공. 실제 다중 브라우저·LiveKit 서버를 사용한 drift 복구 시간은 이번 로컬 counting 범위에서 검증하지 않았다.
- 영향 및 한계: 기존 500ms stage deadline hot path는 계속 LiveKit 안전 재조정을 호출하지 않으며, media 비용은 활성화된 LiveKit 방과 선택한 reconcile 주기에 비례한다. 파생 media ZSET 자체가 유실된 Backend/Redis 재시작 복구와 다중 replica 중복 실행은 기존 비범위를 유지한다.
- 관련 파일: `DebateScheduleIndex.java`, `RedisDebateScheduleIndex.java`, `DebateMediaReconcileProperties.java`, `DebateMediaReconcileSynchronizer.java`, `DebateMediaReconcileScheduler.java`, `DebateControlExecutor.java`, LiveKit activate/reconcile 서비스, 토론 종료·삭제 경로, 단위·Redis 통합·성능 하네스 테스트, `application.properties`, `docs/ai/ARCHITECTURE.md`.
- 다음 작업: EVT-0014에서 stage/media 파생 인덱스의 저주기 무결성 점검 범위와 Backend 재시작 복구 필요성을 현재 비범위 정책 안에서 정리한 뒤, Phase 7 반복 측정 여부를 결정한다.

### EVT-0014 — 최종 반복 성능 측정 및 로컬 범위 작업 종료

- 시각: 2026-08-04T20:21:32+09:00
- 유형: DECISION | CHANGE | TEST | BENCHMARK | FAILURE | COMPLETE
- 단계: Phase 7
- 상태: SUCCESS
- 작업: Stage와 media counting harness에 설정 가능한 5회 반복과 `run` 출력 필드를 추가했다. Before 제품 코드인 `df03b2a`에 하네스만 추가된 `b18a4d1` 임시 worktree와 현재 After HEAD `7d9480a`를 같은 격리 Redis에서 순서대로 실행했다. 실제 Redis 조건은 1·10·100·500방, WAITING·비만료 진행, 20 tick, warm-up 10 tick, 조합별 5회로 통일했다. After counting은 120 tick·5회, media 1·2·5초 비교는 60 tick·5회로 실행했다.
- 근거: 기존 500방 Before Redis 값은 5 tick·1회 short sample이라 최종 비교로 일반화할 수 없었다. 현재 제품 코드와 같은 환경에서 Before를 재실행해 500방까지 5회 표본을 확보하고, deterministic 호출 수와 wall-clock percentile을 구분해 판정했다.
- 결과: 500방·20 tick의 Redis 명령 중앙값은 WAITING과 비만료 진행 모두 `20,021 → 21`로 99.895% 감소했다. WAITING tick p50은 `789.215ms → 0.576ms`, 비만료 진행은 `795.539ms → 0.635ms`였다. 모든 After Redis 40행에서 `SMEMBERS=0`, `HGETALL=0`, `ZRANGEBYSCORE=20`을 확인했다. 5초 media reconcile은 500방·5회 모두 이상 호출 6,000회를 처리하고 pending 0을 유지했지만 1초는 완료율 20%·pending 400, 2초는 40%·pending 300으로 포화됐다.
- 무결성 결정: Stage deadline은 기존 60초 integrity scan을 유지한다. Media index는 세션만으로 LiveKit activation 성공 여부를 재구성할 수 없으므로 전체 session scan을 추가하지 않는다. 누락 member는 participant activate/reconcile 성공 시 재등록하고, stale member는 종료·삭제 또는 due 처리에서 제거한다. Backend/Redis 재시작 후 진행 토론의 media index 완전 복구는 기존 비범위를 유지한다.
- 한계: 100방 동시 만료는 batch 100 한 tick 안에서 처리되지만 500방 동시 만료는 5 tick이 필요하다. 실제 LiveKit RoomService와 네트워크가 제외되어 모든 burst 조건의 전환 p99 1초는 확립하지 않았다. 이 부분은 현재 성능개선 범위를 확대하지 않고 별도 E2E 성능 티켓 후보로 남긴다.
- 실패 및 수정: 반복 하네스 smoke와 Java 컴파일은 성공했지만 프로젝트에 `spotlessCheck` Gradle task가 없어 해당 명령은 `Task 'spotlessCheck' not found`로 실패했다. 이후 `git diff --check`, 하네스 실행, 전체 테스트로 검증을 대체한다. 첫 CSV 요약 PowerShell은 foreach 결과를 바로 pipe에 연결해 parser error가 발생했고, 결과를 배열 변수로 받은 뒤 재실행해 40·40·60·60행과 run 1~5를 확인했다.
- 검증: Backend 기본 테스트 70 suites·285 tests, performanceTest 2 tests, redisPerformanceTest 1 test, redisIntegrationTest 9 tests가 모두 failure/error 0으로 통과했다. 격리 Redis 통합 테스트 종료 후 `DBSIZE=0`, stage deadline key 0, media reconcile key 0을 확인했다. 원시 CSV의 행 수·run 1~5·Before/After Redis 명령 공식·counting 호출 불변식·5초 media backlog 0을 별도 스크립트로 검산했다.
- 영향: 운영 코드는 변경하지 않았다. 측정 하네스의 기본 반복 가능성과 원시 Before/After/Media 결과, 최종 판정 문서를 추가했다. 기본 media 설정은 5초·batch 100을 유지한다.
- 관련 파일/명령: `backend/build.gradle`, `DebateSchedulerPerformanceTests.java`, `DebateMediaReconcilePerformanceTests.java`, `final-before-redis-results.csv`, `final-after-redis-results.csv`, `final-after-counting-results.csv`, `final-media-reconcile-results.csv`, `final-results.md`; `performanceTest`, `redisPerformanceTest`, `redis-cli DBSIZE`, `git worktree`, `git diff --check`.
- 다음 작업: 현재 티켓의 로컬 성능개선은 종료한다. 실제 LiveKit을 포함한 500방 burst p99 또는 재시작 복구가 필요하면 별도 범위와 부하 환경을 정의한다.

### EVT-0015 — 홈서버 full-stack Before/After 실측 (실제 LiveKit 포함 idle 경로)

- 시각: 2026-08-05T07:31:33+09:00
- 유형: BENCHMARK
- 단계: Phase 7 후속 (별도 환경 보조 검증)
- 상태: SUCCESS
- 작업: EVT-0014가 별도 E2E 티켓 후보로 남긴 "실제 LiveKit 포함 검증" 중 idle 경로를 개인 홈서버(Intel N100 4코어/15GiB, Ubuntu 24.04.4, Docker 29.6.1)에서 측정했다. 저장소 로컬 compose 스택(backend `gradlew bootRun`, PostgreSQL, Redis 7, LiveKit v1.13.3, dummy auth)에 Before(dev `f0dfbbe`)와 After(`8e40ea8`) 각각 동일한 계측 패치 1커밋(Actuator/Micrometer, 스케줄러 코드 무변경, 저장소 미포함)을 얹어 REST로 생성한 WAITING 방 10/50/100/200개를 단계당 30초 안정화 + 240초 창으로 측정했다. 수집은 Prometheus 5초 scrape(`tasks_scheduled_execution` 히스토그램, redis_exporter commandstats, LiveKit twirp counter)다.
- 결과: 200방 기준 tick p50 `3,087.0ms → 1.2ms`, 240초당 tick `66 → 478회`, LiveKit ListParticipants `13,417 → 0회`, backend JVM CPU `29.9% → 0.7%`. Before는 실제 LiveKit 왕복이 포함되자 200방에서 실효 tick 주기가 약 3.64초로 포화됐고 100방 이상에서 HGETALL·LiveKit 호출량이 처리량 한계로 정체했다. After는 모든 방 수에서 `ZRANGEBYSCORE 718회/240초` 상수와 500ms 주기를 유지했으며, 방 수 비례 성분(HGETALL 8×방 수, ZREM 4×방 수, SMEMBERS 4회)은 전부 60초 integrity scan 4회분이다. 측정 내내 두 스케줄 ZSET 크기는 0을 유지했다.
- 한계: 개인 홈서버 절대값이므로 운영 지연이 아니며 동일 호스트 상대 비교만 유효하다. WAITING idle 전용으로 전환 burst p99, IN_PROGRESS 대량, 실참가자 미디어, media reconcile 실동작은 미측정. Before의 LiveKit 호출은 참가자 없는 방의 ListParticipants(200 OK)라 실제 비용의 하한선이다. 조합별 1회 실행이다.
- 관련 파일: `homeserver-e2e-results.md`, `homeserver-e2e-results.csv`.
- 다음 작업: 500방 burst p99와 실참가자 포함 시나리오가 필요하면 기존 결정대로 별도 E2E 성능 티켓에서 다룬다.
