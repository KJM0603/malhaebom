# 토론 상태 스케줄러 최종 성능 측정 결과

## 1. 결론

`S15P11A605-284`의 토론 상태 스케줄러 개선은 **로컬 격리 Redis 및 counting harness 범위에서 성공**으로 판정한다.

- Stage idle hot path의 비용이 활성 방 수에 비례하는 전체 scan에서 tick당 ZSET due 조회 1회로 바뀌었다.
- 500방·20 tick에서 Redis 명령 수는 `20,021 → 21`로 99.895% 감소했다.
- 500방의 실제 Redis tick p50 중앙값은 WAITING `789.215ms → 0.576ms`, 비만료 진행 `795.539ms → 0.635ms`로 감소했다.
- 기존 500ms마다 실행되던 LiveKit 정책 확인은 5초 media reconcile로 분리되어 60초 기준 90% 감소했다.
- media reconcile 기본값 `5초 / batch 100`은 500방에서 이상 호출을 모두 처리했고 종료 시 backlog가 없었다.

운영 LiveKit RoomService 지연과 실제 네트워크를 포함한 자동 전환 p99는 이번 측정에 포함하지 않았다. 특히 500방이 정확히 동시에 만료되면 batch 100 정책상 5 scheduler tick이 필요하므로 모든 burst 조건에서 1초 이내라고 일반화하지 않는다.

## 2. 측정 기준

| 항목 | Before | After |
| --- | --- | --- |
| 제품 코드 기준 | `df03b2a9f7a7c0590c9db36df9dcc77200ff68f4` | `7d9480a261c2a5153bb9c98666b0a9ec7ba3c70e` |
| 실행 지점 | `b18a4d1` 임시 worktree | 현재 브랜치 |
| 실제 Redis 조건 | 1·10·100·500방, 20 tick, warm-up 10 tick, 조합별 5회 | 동일 |
| scheduler 논리 주기 | 500ms | 500ms |
| Redis | 동일한 `redis:7-alpine` 임시 컨테이너 | 동일 |

`b18a4d1`은 Before 제품 코드에 측정 하네스와 문서만 추가한 커밋이다. Before와 After를 같은 임시 Redis에서 연속 실행했으며, 각 측정 반복 전 `FLUSHDB`, warm-up 후 `CONFIG RESETSTAT`을 적용했다. 전체 실행 후 `DBSIZE=0`을 확인하고 컨테이너와 임시 worktree를 삭제했다.

원시 결과:

- [`final-before-redis-results.csv`](./final-before-redis-results.csv)
- [`final-after-redis-results.csv`](./final-after-redis-results.csv)
- [`final-after-counting-results.csv`](./final-after-counting-results.csv)
- [`final-media-reconcile-results.csv`](./final-media-reconcile-results.csv)

표의 시간값은 조합별 5회 결과의 중앙값이다.

## 3. 실제 Redis Before/After

| 상태 | 방 수 | Before 명령 | After 명령 | 감소율 | Before p50 | After p50 | Before p99 | After p99 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| WAITING | 1 | 61 | 21 | 65.574% | 2.053ms | 0.702ms | 3.501ms | 1.037ms |
| WAITING | 10 | 421 | 21 | 95.012% | 17.225ms | 0.690ms | 21.679ms | 0.844ms |
| WAITING | 100 | 4,021 | 21 | 99.478% | 158.567ms | 0.581ms | 196.994ms | 1.009ms |
| WAITING | 500 | 20,021 | 21 | 99.895% | 789.215ms | 0.576ms | 952.388ms | 0.970ms |
| IN_PROGRESS_NOT_EXPIRED | 1 | 61 | 21 | 65.574% | 2.208ms | 0.652ms | 3.354ms | 0.997ms |
| IN_PROGRESS_NOT_EXPIRED | 10 | 421 | 21 | 95.012% | 17.010ms | 0.596ms | 22.428ms | 0.875ms |
| IN_PROGRESS_NOT_EXPIRED | 100 | 4,021 | 21 | 99.478% | 156.795ms | 0.566ms | 199.724ms | 0.831ms |
| IN_PROGRESS_NOT_EXPIRED | 500 | 20,021 | 21 | 99.895% | 795.539ms | 0.635ms | 960.424ms | 0.882ms |

Before 명령은 `SMEMBERS 20회 + HGETALL (2 × 방 수 × 20회) + CONFIG RESETSTAT 1회`다. After는 방 수와 무관하게 `ZRANGEBYSCORE 20회 + CONFIG RESETSTAT 1회`이며 모든 40개 After 표본에서 `SMEMBERS=0`, `HGETALL=0`이었다.

## 4. Stage counting 결과

60초 논리 구간인 120 tick을 조합별 5회 실행했다.

| 시나리오 | 방 수 | Before `findAll` | Before `findById` | Before policy | After due 조회 | After `findById` | After policy |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| WAITING | 100 | 120 | 12,000 | 12,000 | 120 | 0 | 0 |
| WAITING | 500 | 120 | 60,000 | 60,000 | 120 | 0 | 0 |
| IN_PROGRESS_NOT_EXPIRED | 100 | 120 | 12,000 | 12,000 | 120 | 0 | 0 |

After의 500방 비만료 진행 표본도 `findAll=0`, due 조회 120회, `findById=0`, policy 확인 0회였다. 500방 동시 만료 표본은 batch 100으로 500개 전환을 모두 처리했으며 실행 tick p99 중앙값은 16.788ms, max 중앙값은 22.933ms였다. 이 시간은 Redis·LiveKit·JPA를 mock한 JVM 내부 처리 시간이다.

## 5. Media reconcile 1·2·5초 반복 비교

60초 논리 구간, scheduler 1초, batch 100 조건을 조합별 5회 실행했다.

| 방 수 | 주기 | 실제/이상 policy 호출 | 완료율 | 종료 시 due 방 | 최대 선택 지연 중앙값 |
| ---: | ---: | ---: | ---: | ---: | ---: |
| 100 | 1초 | 6,000 / 6,000 | 100% | 0 | 994ms |
| 100 | 2초 | 3,000 / 3,000 | 100% | 0 | 994ms |
| 100 | 5초 | 1,200 / 1,200 | 100% | 0 | 994ms |
| 500 | 1초 | 6,000 / 30,000 | 20% | 400 | 4,197ms |
| 500 | 2초 | 6,000 / 15,000 | 40% | 300 | 3,392ms |
| 500 | 5초 | 6,000 / 6,000 | 100% | 0 | 1,028ms |

따라서 기본값은 `5초 / batch 100`을 유지한다. 100방 기준 기존 500ms policy 확인 12,000회가 1,200회로, 500방 기준 60,000회가 6,000회로 줄어 목표인 90% 감소를 충족한다.

## 6. 파생 인덱스 무결성 범위

- Stage deadline ZSET은 60초 저주기 integrity scan으로 권위 `DebateRoomSession`과 비교해 누락·잘못된 score·stale member를 복구한다.
- Media reconcile ZSET에는 별도 전체 scan을 추가하지 않는다. 세션 상태만으로 해당 방의 LiveKit participant 활성화 성공 여부를 판별할 수 없어 모든 활성 세션을 무조건 등록하면 아직 연결되지 않은 방까지 RoomService 호출 대상으로 만든다.
- Media member 누락은 participant activate/reconcile 성공 시 다시 등록한다.
- FINISHED·삭제는 정상 경로에서 media member를 제거하며, session이 없거나 비활성인 stale member는 due 처리 시 제거한다.
- Backend 또는 Redis 재시작 후 진행 중 토론의 media 인덱스를 완전히 복구하는 기능은 기존 비목표를 유지한다.

## 7. 완료 기준 판정

| 기준 | 판정 | 근거 |
| --- | --- | --- |
| 자동 전환 hot path 전체 session scan 제거 | PASS | 모든 After Redis 표본에서 `SMEMBERS=0`, `HGETALL=0` |
| idle 비용을 방 수와 무관한 due 조회로 제한 | PASS | 1~500방 모두 20 tick에 Redis 명령 21회 |
| 불필요한 LiveKit 정책 확인 90% 이상 감소 | PASS | 100·500방에서 60초 기준 정확히 90% 감소 |
| 5초 media reconcile의 500방 backlog 제거 | PASS | 5회 모두 완료율 100%, pending 0 |
| batch 범위 내 자동 전환 1초 이내 | PASS | 100방 burst가 한 batch에 포함되고 로컬 JVM 처리 max 중앙값 18.034ms |
| 모든 500방 동시 만료 및 실제 LiveKit 포함 p99 1초 | NOT ESTABLISHED | batch 100은 5 tick이 필요하고 실제 RoomService 지연은 미측정 |
| 상태 전환 정합성 회귀 | PASS | 전체 Backend 및 격리 Redis 통합 테스트 결과는 작업 로그에 기록 |

## 8. 해석 제한

- 실제 Redis 측정은 repository와 scheduler 경로를 사용하지만 LiveKit, JPA, recorder는 mock이다.
- counting harness의 wall-clock 값은 동일 JVM 내 비교용이며 운영 지연으로 해석하지 않는다.
- Spring fixed-delay thread의 장시간 실행, 실제 다중 브라우저, 실제 LiveKit 서버, 네트워크 장애는 포함하지 않았다.
- 다중 Backend replica의 분산 claim과 Backend 재시작 복구는 이번 티켓 범위가 아니다.

이 범위에서 추가 운영 코드 변경 없이 성능개선 작업을 종료한다. 실제 LiveKit을 포함한 부하 검증이 필요하면 별도 E2E 성능 티켓으로 분리한다.
