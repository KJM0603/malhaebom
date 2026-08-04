# 토론 상태 스케줄러 홈서버 full-stack Before/After 실측

## 1. 결론

실제 Spring 스케줄러 스레드, 실제 Redis, 실제 LiveKit 서버, REST API로 생성한 토론방을 사용한 full-stack 환경에서 `S15P11A605-284` 개선 효과가 재현됐다.

- WAITING 방 200개 기준 stage 스케줄러 tick p50은 `3,087.0ms → 1.2ms`, 240초당 tick 처리 횟수는 `66 → 478회`다.
- Before는 실제 LiveKit 왕복이 포함되자 **200방에서 실효 tick 주기가 약 3.64초로 포화**됐다. mock 기반 로컬 하네스(500방에서 p50 약 790ms)보다 훨씬 이른 규모에서 한계에 도달한다. 이 상태에서는 단계 만료 감지가 최대 3.6초 이상 지연된다.
- After의 hot path 비용은 방 수와 무관하다: 모든 방 수에서 `ZRANGEBYSCORE 718회/240초`(stage 2회/s + media 1회/s) 상수, tick p99 4ms 미만.
- 유휴 상태 LiveKit RoomService 호출은 `13,417 → 0회/240초`(100% 제거), backend JVM CPU는 `29.9% → 0.7%`다.
- 이 측정은 [final-results.md](./final-results.md) 7절에서 NOT ESTABLISHED로 남긴 "실제 LiveKit 포함 검증" 중 **idle 경로**를 보완한다. 전환 burst p99와 실참가자 미디어 시나리오는 여전히 미측정이며 별도 E2E 티켓 범위로 남는다.

## 2. 측정 기준

| 항목 | 값 |
| --- | --- |
| 측정 시각 | 2026-08-05 00:20~00:58 KST |
| Before 제품 코드 | dev `f0dfbbe689a2d71bdbfa8b8eb8e934e8adb2e478` (구 스케줄러) |
| After 제품 코드 | `perf/S15P11A605-284` `8e40ea8cf92856b663d6a4d80f1887e4bc18ab95` |
| 계측 패치 | 양쪽에 동일한 1커밋 — Actuator + `micrometer-registry-prometheus` 의존성, `management.endpoints` 노출, LiveKit `prometheus.port`, 모니터링 compose. **스케줄러 코드 무변경**, 측정 전용 로컬 브랜치로만 존재하며 저장소에 미포함 |
| 하드웨어 | 개인 홈서버 — Intel N100 4코어, 15GiB RAM, Ubuntu 24.04.4, Docker 29.6.1 (측정 전 유휴 상태, 외부 접근 불가) |
| 스택 | 저장소 로컬 compose(`docker-compose.yaml`) — backend `gradlew bootRun`, PostgreSQL 16, `redis:7-alpine`, `livekit/livekit-server:v1.13.3`, dummy auth 활성 |
| 수집 | Prometheus 5초 scrape — Spring Boot 4 자동 계측 `tasks_scheduled_execution` 히스토그램(`advanceExpiredStages`), redis_exporter `INFO commandstats`, LiveKit 자체 Prometheus twirp counter |
| 부하 | `POST /api/debate-rooms`(dummy auth)로 WAITING 방 누적 생성 10 → 50 → 100 → 200 |
| 프로토콜 | 단계마다 30초 안정화 후 240초 측정 창, Before/After 사이 `FLUSHDB`로 초기화 후 동일 반복, 조합별 1회 |

수치 산출: p50/p99는 창 구간 히스토그램 분위수, 호출량은 counter increase, CPU는 `process_cpu_usage` 평균. 원시 집계는 [`homeserver-e2e-results.csv`](./homeserver-e2e-results.csv).

## 3. 결과

### Before — 구 스케줄러 (500ms마다 전체 세션 스캔 + 방마다 LiveKit 정책 확인)

| 방 수 | tick 수/240s | p50 (ms) | p99 (ms) | max (ms) | JVM CPU | SMEMBERS | HGETALL | LiveKit 호출 |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 10 | 407 | 91.2 | 111.6 | 269.5 | 4.9% | 407 | 8,150 | 4,078 |
| 50 | 258 | 422.5 | 617.3 | 596.7 | 17.2% | 258 | 25,807 | 12,885 |
| 100 | 128 | 1,345.5 | 1,779.2 | 1,749.0 | 27.1% | 128 | 25,566 | 12,797 |
| 200 | 66 | 3,087.0 | 3,704.4 | 3,588.1 | 29.9% | 67 | 26,877 | 13,417 |

### After — 신 스케줄러 (ZSET due 조회 + 60초 무결성 스캔 + 5초 media reconcile)

| 방 수 | tick 수/240s | p50 (ms) | p99 (ms) | max (ms) | JVM CPU | ZRANGEBYSCORE | HGETALL | SMEMBERS | ZREM | LiveKit 호출 |
| ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 10 | 479 | 1.4 | 3.2 | 11.8 | 0.8% | 718 | 82 | 4 | 31 | 0 |
| 50 | 479 | 1.2 | 2.1 | 2.9 | 0.7% | 718 | 409 | 4 | 204 | 0 |
| 100 | 478 | 1.2 | 2.8 | 3.0 | 0.7% | 719 | 817 | 4 | 409 | 0 |
| 200 | 478 | 1.2 | 2.6 | 3.9 | 0.7% | 718 | 1,634 | 4 | 817 | 0 |

## 4. 관찰

- **Before의 포화 메커니즘**: 100방 이상에서 HGETALL·LiveKit 호출 총량이 약 26k/13k에서 정체하는 것은 개선이 아니라 처리량 한계다. tick 소요가 주기(500ms)를 초과하면 fixed-delay 특성상 초당 tick 수가 무너지고(2회/s → 0.27회/s), 시스템은 방 수가 늘어도 더 처리하지 못한다.
- **After의 상수 hot path**: `ZRANGEBYSCORE 718회/240초`는 stage tick 2회/s + media reconcile 1회/s와 일치하며 방 수와 무관하다. 방 수 비례 성분(HGETALL = 8×방 수, ZREM = 4×방 수, SMEMBERS = 4회)은 전부 60초 주기 무결성 스캔 4회분으로, 설계된 저주기 비용이다.
- **LiveKit 호출 0의 근거**: WAITING 방은 stage deadline이 없어 deadline ZSET에 등록되지 않고, media reconcile 인덱스는 participant activate/reconcile 성공 시에만 등록되므로 유휴 방에 대한 LiveKit 호출이 구조적으로 발생하지 않는다. 측정 내내 두 ZSET 크기(redis_exporter ZCARD)는 0을 유지했다.

## 5. 해석 제한

- 개인 홈서버(N100) 절대값이며 운영 EC2 지연이 아니다. 같은 호스트·같은 프로토콜의 **상대 비교만 유효**하다.
- WAITING 방 idle 경로 전용이다. 단계 전환 burst, IN_PROGRESS 대량 방, 실제 참가자 미디어 연결, media reconcile 실동작은 포함하지 않는다.
- Before의 LiveKit 호출은 참가자 없는 방에 대한 `ListParticipants`(200 OK, 빈 응답)라 실제 운영 호출보다 가볍다. 즉 Before 비용 수치는 하한선이다.
- backend는 프로덕션 jar가 아닌 `gradlew bootRun`(devtools 포함)으로 구동했다. 양쪽 동일 조건이므로 비교에는 영향이 없다.
- 조합별 1회 실행이다(로컬 하네스의 5회 반복과 다름). 각 240초 창의 시계열이 안정 구간을 형성함을 확인하고 창 전체를 집계했다.
- 계측 패치·모니터링 compose·부하 스크립트는 저장소에 포함하지 않았다. 재현하려면 2절 구성대로 Actuator 의존성과 Prometheus/redis_exporter를 추가하고 dummy auth 환경에서 방 생성 API를 반복 호출한다.

## 6. 판정

| 기준 | 판정 | 근거 |
| --- | --- | --- |
| 실제 LiveKit 포함 환경에서 idle 비용이 방 수와 무관 | PASS | 10~200방 모두 ZRANGEBYSCORE 718회/240s, tick p99 < 4ms |
| 유휴 방 LiveKit 정책 확인 제거 | PASS | 모든 After 창에서 RoomService 호출 0회 |
| 500ms 스케줄 주기 유지 | PASS | 모든 After 창에서 240초당 478회 이상 |
| 전환 burst p99 (실제 LiveKit 포함) | 미측정 | WAITING idle 시나리오만 실행 — 기존 결정대로 별도 E2E 티켓 범위 |
