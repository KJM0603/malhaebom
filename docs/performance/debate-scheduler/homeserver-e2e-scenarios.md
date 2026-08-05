# 토론 스케줄러 홈서버 E2E 후속 시나리오 (WAITING 외 경로)

[homeserver-e2e-results.md](./homeserver-e2e-results.md) 6절에서 미측정으로 남긴 영역을 검증한다.
측정 프로토콜(30초 안정화 + 240초 창, Prometheus 5초 scrape, 조합별 1회)과 계측 구성은 기존 실측과 동일하게 재사용한다.

## 0. 공통 전제

- 스택: 홈서버 로컬 compose 전체(backend, PostgreSQL, Redis, LiveKit, **AI 서비스 포함** — IN_PROGRESS 시나리오는 recorder prepare가 참가자 오디오 구독을 요구하므로 AI가 필수).
- 참가자 시뮬레이션: `lk`(livekit-cli)로 synthetic publisher를 접속시킨다.
  identity는 반드시 `user-{userId}` 형식이어야 recorder의 expected 목록과 일치한다.

  ```
  lk room join --url ws://localhost:7880 --api-key <key> --api-secret <secret> \
    --identity user-2 --publish-demo malhaebom-debate-<roomId>
  ```
- GMS 키가 없어도 무방: STT는 FAILED로 떨어지지만 단계 전환·스케줄러 측정에는 영향 없음(오히려 실패 콜백 경로까지 포함된 현실적 부하).
- 전환 지연 측정: STOMP `/topic/debate-rooms/{id}/state` 구독 로거(node 스크립트)로
  `TURN_STARTED 수신시각 - 직전 state.stageEndsAt`을 기록한다. 수신 지연이 섞이므로 보조로
  backend 로그/`debate_transcript.spoken_at`(TIMESTAMP(3))과 교차 확인한다.
- 각 시나리오 전 `FLUSHDB`(격리 확인 후) + 방 재생성으로 초기화한다.

## S1. 단계 전환 정확도 (기본 정합)

- **목적**: 만료 시각 대비 실제 전환 지연이 Before의 포화(최대 3.6초+)와 달리 스케줄 주기 이내인지.
- **구성**: 실참가자 2명(lk) 방 1개, 단계 6개 × 15초, 작전시간 off.
- **측정**: 전환 지연 p50/p99 (전환 ≥ 10회 표본), tick p99.
- **합격**: 전환 지연 p99 < 1,000ms (500ms 주기 + 처리 시간), 누락 전환 0.

## S2. IN_PROGRESS 다수 방 유지 비용

- **목적**: hot path 상수성이 진행 중 방에서도 유지되는지, media reconcile 비용이 예측식과 일치하는지.
- **구성**: 2인 방 5 → 10 → 20개를 순차 누적, 전부 IN_PROGRESS(긴 단계 600초로 전환 없이 유지).
  WAITING 방 100개를 배경으로 함께 두어 혼합 상태를 만든다.
- **측정**: tick p50/p99, `ZRANGEBYSCORE`(상수 여부), media reconcile로 인한 LiveKit 호출량
  (예측: 등록된 방 수에 비례, reconcile 주기당 방당 1회), reconcile ZSET ZCARD, JVM CPU.
- **합격**: stage tick p99 < 10ms 유지, LiveKit 호출이 IN_PROGRESS 방 수에만 비례(WAITING 100방 기여 0),
  예측식 ±20% 이내.

## S3. 동시 만료 burst

- **목적**: 같은 tick에 due가 몰릴 때(batch) 전환 지연 꼬리와 시스템 거동. 방별 lock + 순차 처리 구조의 한계 규모 확인.
- **구성**: 2인 방 B개(10 → 25 → 50)를 같은 단계 길이·거의 동시 start로 정렬해 동일 시각(±2초) 만료 유도.
  lk 참가자는 방당 2명 유지(총 100명 규모는 lk 프로세스 분산 주의).
- **측정**: 만료→전환 지연 분포(방별), 한 tick의 소요시간 max, batch size 소진 횟수(한 tick에 다 처리 못하고
  다음 tick으로 넘어간 방 수), LiveKit·recorder 왕복 포함 처리량, CONTROL_RETRYING/FAILED 발생 수.
- **합격**: B=25까지 전환 지연 p99 < 3초, 전환 누락·CONTROL_FAILED 0. B=50은 한계 특성 기록用(합격 기준 없음).
- **비고**: Before 코드로 동일 구성 1회 반복해 상대 비교를 남기면 개선 서사가 완성된다(선택).

## S4. pause/resume 인덱스 정합

- **목적**: 일시정지가 deadline ZSET에서 방을 제거하고, resume이 rebase된 deadline으로 재등록하는지.
- **구성**: S1 방 1개 진행 중 교사 pause 30초 → resume.
- **측정/확인**:
  1. pause 직후 `ZSCORE debate:schedule:stage-deadline <roomId>` = nil
  2. pause 30초 동안 전환 없음 (due 조회에 안 잡힘)
  3. resume 직후 ZSCORE = resume 시각 + 남은 시간
  4. 그 시각 ±1초에 실제 전환 발생
- **합격**: 4단계 모두 충족, watchdog 오탐(FAILED 전사) 0.

## S5. 무결성 스캔(60초) 복구

- **목적**: best-effort 쓰기 실패를 가정한 자가 치유 검증.
- **구성**: S1 방 진행 중 redis-cli로 고의 파괴 두 방향:
  - (a) 누락: `ZREM debate:schedule:stage-deadline <roomId>` → 방이 due 후보에서 사라짐
  - (b) stale: 존재하지 않는 roomId를 과거 score로 `ZADD`
- **측정/확인**: (a) 최대 60초 + 스캔 처리시간 내 인덱스 복원·전환 재개, 그동안 세션 상태 무손상.
  (b) 스캔 또는 due 처리에서 정리되어 반복 조회가 사라짐(commandstats로 확인).
- **합격**: (a) 복구 지연 ≤ 70초, (b) stale 엔트리가 다음 스캔 후 0.

## S6. media reconcile 실동작

- **목적**: 분리된 media reconcile 스케줄러가 실제 트랙 상태를 서버 정책으로 되돌리는지.
- **구성**: 실참가자 2명 IN_PROGRESS 방. 비발언자의 lk 클라이언트에서 마이크 트랙을 수동 unmute.
- **측정**: 정책 위반 상태 지속 시간(unmute → 서버 재mute까지), reconcile 인덱스 등록(activate/reconcile 성공 시)과
  방 종료 시 해제.
- **합격**: 재적용 지연 ≤ reconcile 주기 + 2초, 종료 후 reconcile ZSET에 잔존 엔트리 0.

## 실행 순서 권장

S4 → S5 → S1 (기능 정합, lk 2명이면 충분) → S6 → S2 → S3 (부하 규모 순).
정합 시나리오(S4·S5)에서 결함이 나오면 부하 측정 전에 수정하는 편이 재측정 비용을 아낀다.

## 결과 기록

`homeserver-e2e-results.md`와 같은 형식으로 시나리오별 표 + 판정(PASS/FAIL/미측정)을
`homeserver-e2e-followup-results.md`에 기록하고, 원시 집계는 CSV로 남긴다.
