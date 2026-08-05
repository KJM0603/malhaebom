# 토론 상태 스케줄러 Before 측정 환경 및 결과

## 1. 측정 식별 정보

| 항목 | 값 |
| --- | --- |
| 측정 시각 | 2026-08-04 KST |
| 브랜치 | `perf/S15P11A605-284-debate-session-performance` |
| Jira | `S15P11A605-284` |
| Before 기준 커밋 | `df03b2a9f7a7c0590c9db36df9dcc77200ff68f4` |
| scheduler 논리 주기 | 500ms |
| 참가자 수 | 방당 4명 |
| 원시 결과 | [`before-results.csv`](./before-results.csv) |

측정 중 운영 코드는 수정하지 않았다. 변경 범위는 opt-in 성능 테스트, Gradle 테스트 태스크, 측정 결과 문서뿐이다. 이 문서는 After 구현 전 기준선이며 Before/After 비교 결과는 아직 아니다.

## 2. 실행 환경

| 항목 | 값 |
| --- | --- |
| OS | Windows 11 Enterprise 10.0.26200, build 26200 |
| CPU | Intel Core Ultra 9 185H, logical processor 22개 |
| 메모리 | 68,186,861,568 bytes, 약 63.5 GiB |
| PowerShell | 5.1.26100.8875 |
| Java | Eclipse Temurin OpenJDK 17.0.19+10 |
| Gradle | 9.5.1 |
| Docker Engine | client/server 29.6.1 |
| Docker Compose | v5.3.0 |
| Redis image | `redis:7-alpine` |
| Redis server | 7.4.10 |

기존 개발 Redis에는 다른 세션과 누적 통계가 있어 측정에 사용하지 않았다. `127.0.0.1:53893`에 persistence와 resource limit이 없는 임시 Redis 컨테이너를 별도로 띄웠고, 측정 전후 해당 격리 DB만 비웠다. 종료 직전 `SLOWLOG LEN=0`, `DBSIZE=0`을 확인한 뒤 컨테이너를 삭제했다.

## 3. 측정 방법

### 3.1 Counting baseline

`DebateStageTransitionService.advanceExpiredStages()`의 현재 경로를 직접 반복 호출하고 저장소와 외부 협력 객체를 counting fake/mock으로 교체했다. 따라서 다음 호출량을 결정적으로 검증한다.

- 전체 세션 조회 `findAll`
- 방별 세션 재조회 `findById`
- 현재 미디어 정책 확인 `enforceCurrentPolicy`
- 상태 전환에 따른 media apply
- 실제 상태 전환 수

조건은 warm-up 60 tick, 측정 120 tick(500ms 주기의 60초 상당), 시나리오·방 수 조합별 5회 반복이다. sleep 없이 같은 호출 횟수를 재현하므로 tick 시간은 실제 Redis나 LiveKit 지연이 아니라 Before/After 하네스 내부 비교값이다.

```powershell
backend\gradlew.bat performanceTest `
  --tests "*DebateSchedulerPerformanceTests" `
  -PdebateSchedulerPerfTicks=120 `
  -PdebateSchedulerPerfWarmupTicks=60 `
  -PdebateSchedulerPerfBaselineCommit=df03b2a9f7a7c0590c9db36df9dcc77200ff68f4
```

### 3.2 Isolated Redis sample

실제 `DebateRoomSessionRepository`와 격리 Redis를 사용해 동일한 scheduler 경로를 호출했다. 외부 LiveKit, JPA, recorder 협력 객체는 mock이므로 Redis command와 JVM tick 시간만 측정한다.

- 1/10/100방: warm-up 10 tick, 측정 20 tick, 5회 반복
- 500방: warm-up 2 tick, 측정 5 tick, 1회 반복
- 시나리오: `WAITING`, `IN_PROGRESS_NOT_EXPIRED`
- 각 반복의 warm-up 후 `CONFIG RESETSTAT`으로 commandstats 초기화
- 측정 후 `INFO commandstats`와 tick duration 수집

```powershell
backend\gradlew.bat redisPerformanceTest `
  --tests "*DebateSchedulerRedisPerformanceTests" `
  -PdebateSchedulerRedisHost=127.0.0.1 `
  -PdebateSchedulerRedisPort=53893 `
  -PdebateSchedulerRedisFlushAck=ISOLATED_REDIS_ONLY `
  -PdebateSchedulerRedisRoomCounts=1,10,100 `
  -PdebateSchedulerRedisScenarios=WAITING,IN_PROGRESS_NOT_EXPIRED `
  -PdebateSchedulerRedisTicks=20 `
  -PdebateSchedulerRedisWarmupTicks=10 `
  -PdebateSchedulerRedisRepetitions=5 `
  -PdebateSchedulerRedisBaselineCommit=df03b2a9f7a7c0590c9db36df9dcc77200ff68f4
```

`redis_total_usec`는 Redis 내부 명령 실행 시간의 합이다. 네트워크 왕복, Spring Data 역직렬화, JVM 실행 시간을 포함하지 않는다.

`redisPerformanceTest`는 설정된 Redis DB에 `FLUSHDB`를 실행한다. 사고 방지를 위해 host, port, `-PdebateSchedulerRedisFlushAck=ISOLATED_REDIS_ONLY`를 모두 명시하지 않으면 Gradle task가 테스트 시작 전에 실패한다.

## 4. Counting baseline 결과

아래 tick 시간은 각 조합 5회의 해당 percentile 값을 다시 중앙값으로 집계했다.

| 시나리오 | 방 수 | `findAll` | `findById` | policy 확인 | media apply | 전환 | tick p50 (ms) | p95 (ms) | p99 (ms) | max (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| S1 `WAITING` | 1 | 120 | 120 | 120 | 0 | 0 | 0.176 | 0.329 | 0.498 | 0.582 |
| S1 `WAITING` | 10 | 120 | 1,200 | 1,200 | 0 | 0 | 0.464 | 0.859 | 1.168 | 1.350 |
| S1 `WAITING` | 100 | 120 | 12,000 | 12,000 | 0 | 0 | 2.064 | 3.415 | 6.844 | 7.928 |
| S1 `WAITING` | 500 | 120 | 60,000 | 60,000 | 0 | 0 | 8.471 | 14.453 | 32.882 | 34.988 |
| S2 `IN_PROGRESS_NOT_EXPIRED` | 1 | 120 | 120 | 120 | 0 | 0 | 0.207 | 0.389 | 0.524 | 0.667 |
| S2 `IN_PROGRESS_NOT_EXPIRED` | 10 | 120 | 1,200 | 1,200 | 0 | 0 | 0.407 | 0.921 | 1.133 | 1.320 |
| S2 `IN_PROGRESS_NOT_EXPIRED` | 100 | 120 | 12,000 | 12,000 | 0 | 0 | 1.823 | 3.282 | 6.860 | 7.637 |
| S4 `EXPIRED_PREPARING_BURST` | 10 | 120 | 1,200 | 1,190 | 10 | 10 | 0.489 | 0.973 | 1.497 | 7.513 |
| S4 `EXPIRED_PREPARING_BURST` | 50 | 120 | 6,000 | 5,950 | 50 | 50 | 1.135 | 1.913 | 16.196 | 24.558 |
| S4 `EXPIRED_PREPARING_BURST` | 100 | 120 | 12,000 | 11,900 | 100 | 100 | 2.393 | 3.849 | 7.837 | 32.678 |

코드에서 예상한 100방·60초 기준 `findAll=120`, `findById=12,000`, policy 확인 `12,000`이 5회 모두 동일하게 측정됐다. 즉 현재 비용은 활성 방 수에 선형으로 증가한다.

## 5. 실제 Redis 표본 결과

1/10/100방은 5회의 percentile 및 command 수치를 중앙값으로 집계했다. 500방은 1회 단기 표본이다.

| 시나리오 | 방 수 | 반복/측정 tick | Redis 총 명령 | Redis 총 실행시간 (µs) | `SMEMBERS` | `HGETALL` | tick p50 (ms) | p95 (ms) | p99 (ms) | max (ms) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| S1 `WAITING` | 1 | 5회/20 | 61 | 958 | 20 | 40 | 3.323 | 4.304 | 4.874 | 4.874 |
| S1 `WAITING` | 10 | 5회/20 | 421 | 8,438 | 20 | 400 | 25.494 | 31.048 | 35.777 | 35.777 |
| S1 `WAITING` | 100 | 5회/20 | 4,021 | 76,396 | 20 | 4,000 | 203.502 | 235.659 | 257.031 | 257.031 |
| S1 `WAITING` | 500 | 1회/5 | 5,006 | 87,003 | 5 | 5,000 | 849.610 | 1,008.158 | 1,008.158 | 1,008.158 |
| S2 `IN_PROGRESS_NOT_EXPIRED` | 1 | 5회/20 | 61 | 1,074 | 20 | 40 | 3.161 | 3.843 | 4.045 | 4.045 |
| S2 `IN_PROGRESS_NOT_EXPIRED` | 10 | 5회/20 | 421 | 7,523 | 20 | 400 | 20.812 | 25.597 | 25.665 | 25.665 |
| S2 `IN_PROGRESS_NOT_EXPIRED` | 100 | 5회/20 | 4,021 | 80,748 | 20 | 4,000 | 178.125 | 273.804 | 277.347 | 277.347 |
| S2 `IN_PROGRESS_NOT_EXPIRED` | 500 | 1회/5 | 5,006 | 92,194 | 5 | 5,000 | 817.187 | 841.769 | 841.769 | 841.769 |

현재 Redis repository의 한 tick은 `SMEMBERS 1회 + HGETALL (2 × 방 수)회`로 확인됐다. `CONFIG RESETSTAT` 1회가 commandstats 합계에 포함되므로 측정 합계 공식은 다음과 같다.

```text
redis_total_calls = ticks + (2 × room_count × ticks) + 1
```

100방을 실제 120 tick 동안 유지하면 코드와 표본으로부터 `SMEMBERS 120회`, `HGETALL 24,000회`가 예상된다. 500방 단기 표본의 tick p50은 약 0.82~0.85초로 scheduler 주기 500ms를 초과했다. 이는 현재 전체 scan이 backlog를 만들 수 있음을 보여주지만, 500방 결과는 1회 단기 표본이므로 안정적인 percentile로 일반화하지 않는다.

## 6. 자원 및 JFR 보조 측정

- 성공한 Redis 표본 실행 중 8회 수집한 `docker stats --no-stream` 기준 Redis CPU: 평균 8.509%, 최대 8.91%
- Redis RSS: 평균 8,837,005 bytes, 최대 9,215,934 bytes
- 테스트 JVM RSS 최대: 329,359,360 bytes, 약 314 MiB
- JFR: 83초, 5,775,454 bytes, `jfr summary` 판독 성공
- Redis slowlog: 측정 종료 시 0건

JFR 파일은 `backend/build/reports/performance/debate-scheduler/before-redis-sample-api.jfr`에 생성되며 build artifact이므로 Git에는 포함하지 않는다.

## 7. 측정 중 실패와 조치

1. `docker stats --no-stream` 20회 수집은 각 호출 지연으로 60초 제한을 초과했다. 성공 실행에서는 표본 수를 8회로 줄였다.
2. Gradle JVM argument로 JFR을 시작할 때 옵션 마지막 문자가 잘리는 문제가 두 차례 발생했다(`true` → `tru`, `profile` → `profil`).
3. JVM argument의 JFR 출력 경로가 MS949 환경에서 한글 workspace 경로를 손상시켜 파일 생성에 실패했다.
4. 테스트 내부에서 JDK `Recording` API를 사용하도록 변경한 뒤 smoke와 전체 Redis 표본 모두 JFR 생성·판독에 성공했다.

## 8. 해석 제한과 미측정 범위

- counting 결과는 실제 Redis, LiveKit, JPA, recorder 지연을 포함하지 않는다.
- Redis 표본은 실제 Redis repository를 사용하지만 LiveKit RoomService, DB transaction, recorder 호출은 mock이다.
- scheduler thread의 fixed delay와 sleep을 구동하지 않고 서비스 메서드를 직접 호출했다.
- 500방 Redis 결과는 5 tick·1회뿐이며 120 tick·5회 결과가 아니다.
- S3 분산 만료, S5 수동 전환 경합, S6 주입된 LiveKit 지연은 EVT-0006에서 측정하지 않았다.
- S4 burst는 counting baseline만 측정했고 실제 LiveKit/DB burst 부하는 측정하지 않았다.
- 실제 Backend 컨테이너나 운영 호스트가 아니라 로컬 테스트 JVM과 격리 Redis 기준이다.
- SSE 구독자를 만들지 않아 알림 heartbeat 부하는 포함하지 않았다.

따라서 Phase 1은 현재 `PARTIAL`이다. 이번 결과는 전체 scan과 중복 Redis 조회의 규모를 증명하는 Before 기준으로 사용할 수 있지만, 모든 시나리오의 운영 지연을 대표하지 않는다.
