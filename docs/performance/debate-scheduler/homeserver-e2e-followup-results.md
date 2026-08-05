# 토론 스케줄러 홈서버 E2E 후속 실측 — 전 시나리오 (S1~S6)

[homeserver-e2e-scenarios.md](./homeserver-e2e-scenarios.md)의 6개 시나리오를 모두 실측했다.
정합 계열(S1·S4·S5·S6)과 부하 계열(S2 다수 방 유지 비용, S3 동시 만료 burst)을 포함한다.

## 1. 결론

| 시나리오 | 판정 | 핵심 수치 |
| --- | --- | --- |
| S1 단계 전환 정확도 | PASS | 14표본 지연 +86~+347ms, p50 +335ms (기준 p99<1,000ms) |
| S2 다수 방 유지 비용 | PASS | IN_PROGRESS 5→10방에서 tick p50 0.9ms 불변, 스캔(zrangebyscore) 호출 수 방 수와 무관 |
| S3 동시 만료 burst | PASS | 10건 동시 만료를 단일 tick이 일괄 처리, 전환 지연 +345~+382ms |
| S4 pause/resume 인덱스 정합 | PASS | ZSET 제거→30초 동결→rebase 재등록(ms 일치)→재개 전환 +484ms |
| S5 무결성 스캔 복구 | PASS | 고의 ZREM 복구 지연 35.3초(≤60초), stale 엔트리 ≤25초 정리 |
| S6 media reconcile 실동작 | PASS | 정책 위반(강제 unmute) 교정 지연 354ms, 원격 관찰자 확인 |

전제였던 full-stack IN_PROGRESS 파이프라인(참가자 LiveKit 접속 → recorder prepare/activate →
시작 → 단계 전환 → 녹음 finalize → STT 시도 → 종료)도 매 방에서 완주했다.

## 2. 측정 환경

- 기존 [homeserver-e2e-results.md](./homeserver-e2e-results.md) 2절과 동일 스택(After `8e40ea8` + 계측 패치, 전 컨테이너 compose).
  호스트: Intel N100 4코어 / 15GiB.
- 참가자: AI 컨테이너 안에서 실행한 livekit python SDK 시뮬레이터
  (`token → connect → activate → publish(mic/cam 소스) → reconcile` — 실제 프론트와 동일 플로우,
  identity `user-{id}`, 48kHz 사인파 송출). 방당 2명(pro/con), dummy auth.
- GMS 키 미설정 → STT는 `GMS_NOT_CONFIGURED`로 실패하지만 단계 전환·인덱스 검증과 무관
  (오히려 실패 콜백 경로 포함). watchdog 타임아웃(`RECORDER_RESULT_TIMEOUT`) 오탐과는 코드로 구분됨.
- 사전 스키마 보정 1건: 이 DB 볼륨에 다른 브랜치 잔재인 `debate_transcript.section_id NOT NULL`이
  남아 있어 시작이 실패 → `DROP NOT NULL`로 해제(측정 환경 전용 조치).

### 2.1 참가자 시뮬레이터의 CPU 한계 (S2·S3 규모 제약)

부하 계열에서 병목은 측정 대상(backend)이 아니라 **측정 장비(시뮬레이터)** 였다.
초기 버전은 참가자 10프로세스에 AI 컨테이너 295% CPU를 소모해, 다음 3단계로 최적화했다.

1. 오디오 프레임 사전 렌더 + 10ms→100ms 프레임(파이썬-SDK 왕복 1/10): 295→200%
2. mute-aware 송출(실브라우저처럼 muted 동안 공급 중단): 인코딩은 발언자 1인으로 축소
3. `auto_subscribe=False`(상대 트랙 디코딩 제거): 200→180%

그럼에도 참가자 1프로세스당 7%(발언자)~16%(대기자)가 남는다. 프로파일 결과 지배 항은
인코딩이 아니라 libwebrtc 스택 상주 비용이었다. 결과적으로 4코어 호스트에서
**IN_PROGRESS 10방(참가자 20)까지가 신뢰 가능한 상한**이며, 시나리오 문서의
20방·burst 25방은 미측정으로 남긴다(시스템 한계가 아니라 측정 장비 한계 —
backend는 10방에서도 CPU 1% 미만이었다). 그 이상은 다중 부하 발생기를 갖춘
스테이징 환경의 검증 항목으로 이관한다.

## 3. 시나리오별 결과 — 정합 계열

### S4 — pause/resume (방 401, 2단계×60초)

1. stage1 IN_PROGRESS에서 pause: `paused=true`, 남은 시간 19초로 동결(경과 41초 정확 반영),
   `stageEndsAt=null`, **deadline ZSET에서 제거**(ZCARD 0).
2. 30초 방치: 상태·남은 시간 불변, 전환 없음.
3. resume: 응답 `stageEndsAt`(00:14:25.189Z)과 ZSET score(1785888865189)가 **ms 단위 일치** —
   resume 시각 + 19초로 정확히 rebase.
4. 예정 만료 대비 **+484ms**에 stage2 전환(500ms 폴링 주기 이내).
5. 자연 종료 후 ZCARD 0, transcript에 watchdog 오탐 없음.

### S5 — 무결성 스캔 복구 (방 402·403)

- **run 1 (방 402, 2단계×20초)**: stage1 진행 중 `ZREM` + 존재하지 않는 방 99999를 과거 score로
  `ZADD`(stale). 첫 관찰(파괴 후 25초)에 이미 stage2 전환 완료 — stage2 deadline 역산 시 전환은
  예정 만료 대비 +0.33초(스캔이 deadline 이전에 복구). stale 99999도 동일 창 안에서 정리됨
  (due 처리의 세션-부재 자가 정리 경로).
- **run 2 (방 403, 2단계×90초, 1초 해상도)**: `ZREM` 00:21:23.608 → 재등장 00:21:58.899 =
  **복구 지연 35.3초**(60초 주기 상한 내). 복원 score가 세션의 실제 stageEndsAt과 ms 일치.
  이후 방은 끝까지 정상 완주.

### S1 — 단계 전환 정확도 (방 404·405, 6단계×15초 × 2회)

`debate_transcript.spoken_at`(TIMESTAMP(3), 전환 트랜잭션 시각) 기반. stage1은 시작 응답의
준비 만료 시각 대비, 이후는 직전 spoken_at + 15초 대비, finish는 마지막 ended_at 기준.

| 표본 | run1 | run2 |
| --- | --- | --- |
| stage1 | +86ms | +250ms |
| stage2 | +314ms | +300ms |
| stage3 | +343ms | +347ms |
| stage4 | +335ms | +334ms |
| stage5 | +346ms | +340ms |
| stage6 | +337ms | +334ms |
| finish | +346ms | +334ms |

n=14, min +86ms / p50 +335ms / max +347ms. 전환 누락 0. Before 하네스가 보인 포화 시
3.6초+ 지연과 대비된다. (측정 스크립트는 KST naive timestamp 보정 포함.)

### S6 — media reconcile 실동작 (방 406·407, 2단계×120초)

- IN_PROGRESS 진입 시 `debate:schedule:media-reconcile` ZSET에 방 등록 확인.
- 서버 정책 실동작: PREPARING 진입 시 전원 audio mute → stage1 시작 시 발언자만 unmute
  (참가자 이벤트 로그로 확인).
- 위반 주입: stage1 한중간에 비발언자(user-3)가 `LocalAudioTrack.unmute()`로 강제 unmute →
  **354ms 후 서버가 재mute**. 발언자(user-2) 측 이벤트 로그에서도 unmuted→muted 왕복을
  동일 시각에 관찰(원격 반영 확인).
- 1차 시도의 교훈: rebel 시점이 자기 발언 차례와 겹치면 위반이 아니므로 교정도 없다 —
  정책 엔진이 발언자 여부를 정확히 반영한다는 부수 확인.
- 방 종료 후 `media-reconcile`·`stage-deadline` 두 ZSET 모두 잔존 엔트리 0 (해제 확인).

## 4. 시나리오별 결과 — 부하 계열

### S2 — IN_PROGRESS 다수 방 유지 비용 (방 508~517)

배경 WAITING 100방(Redis DBSIZE 215) 위에 IN_PROGRESS 방을 5개(508~512), 이어서 10개
(513~517 추가)로 늘리고, 전환이 없는 구간에서 240초 창을 측정했다(안정화 30초 선행).
10방 창은 재현 확인을 위해 2회 실행했다.

| 항목 (240초 창) | 5방 (참가자 10) | 10방 run1 | 10방 run2 |
| --- | --- | --- | --- |
| tick 수 (`advanceExpiredStages`) | 496 | 497 | 499 |
| tick p50 / p99 | 0.91 / 2.7ms | 0.90 / 3.7ms | 0.98 / 3.5ms |
| tick max | 329ms* | 278ms* | **4.7ms** |
| redis `zrangebyscore` | 742 | 741 | 745 |
| redis `hgetall` | 1,648 | 2,424 | 2,429 |
| redis `zadd` / `zrem` | 266 / 435 | 531 / 435 | 532 / 437 |
| LiveKit `ListParticipants` | 246 | 493 | 491 |
| LiveKit `MutePublishedTrack` | 0 | 0 | 0 |
| backend 프로세스 CPU 평균 | 0.99% | 0.86% | 0.89% |
| deadline / media ZSET 카디널리티 | 5 / 5 유지 | 10 / 10 유지 | 10 / 10 유지 |

\* run2(창 전후로 전환이 전혀 없는 유일한 창)의 max 4.7ms가 순수 유지 비용이다. 5방 창과
10방 run1의 높은 max는 창 직전 발생한 단계 전환·방 setup의 잔상이 Micrometer max 게이지의
롤링 창에 남은 것으로, 두 창 모두 p99는 4ms 미만이었다.

해석:

- **스캔 비용이 방 수와 무관함이 실증됐다.** `zrangebyscore`(stage 500ms + media 1초 폴링)는
  5방과 10방에서 동일(±0.5%)하다. Before의 `findAll` 전수 스캔이라면 방 수에 비례해
  늘었을 비용이다.
- 방 수에 비례하는 것은 활성 방의 실작업뿐이다: `hgetall`(세션 로드 — media reconcile
  1초 주기 방당 1회 + 60초 무결성 전수 스캔분)과 `ListParticipants`(방당 5초 1회 페이스)가
  정확히 2배 스케일링.
- backend CPU는 두 규모 모두 1% 미만, tick 주기 결손 0 (240초/500ms = 480 + 무결성·기타
  주기 포함 관측치와 부합). 500ms 폴링을 유지하기 위한 여유가 충분하다.
- 부수 확보 표본: 900초 스테이지의 실만료에서 stage1→2 전환 지연 5건
  +0 / +323 / +378 / +428 / +433ms — 장주기 스테이지에서도 폴링 주기 이내.

### S3 — 동시 만료 burst (방 518~527, 2단계×600초, B=10)

**방법**: 10방을 순차 시작(600초 스테이지) → 전방 pause(잔여 시간 동결, 방별 3~598초)
→ 잔여 시간이 큰 방부터 `target − remaining` 시각에 순차 resume → 모든 deadline이
단일 시각으로 정렬(**실측 spread 37ms**, ZSET score 01:29:16.117~.154).

**결과**:

- 만료 시각에 due 방 10건이 **단일 tick에서 일괄 처리**됐다. `debate_transcript` 기준
  10건의 전환 커밋이 모두 동일 ms(x:29:16.499)에 기록 — 정렬된 deadline 대비
  **+345~+382ms** (n=10: stage1→2 9건 + prep→stage1 1건, 아래 527 참고).
- 만료 직전 deadline ZSET 카디널리티 10 → 전환 후 차기 단계로 전원 재등록 → cleanup 후
  두 ZSET 모두 0.
- burst를 포함한 57초 창의 tick 분포: p50 0.94ms 유지, p99 2,520ms / max **2,683ms** —
  10건의 전환 오케스트레이션(recorder rotate, LiveKit 정책 적용 `MutePublishedTrack` 22회)을
  수행한 단일 tick이다. 상태 전환(트랜잭션 커밋)은 +382ms 안에 모두 끝났고, 긴 tick이
  지연시키는 것은 다음 폴링 1주기뿐이다. burst 순간 backend 컨테이너 CPU 5.5%,
  창 평균 프로세스 CPU 0.94%.
- **엣지 케이스(방 527)**: pause가 PREPARING 단계(잔여 3초)에 걸린 방. resume 후 prep
  deadline이 동일 시각으로 정렬됐고, 같은 tick에서 prep→stage1 전환이 처리됐다(+375ms).
  pause/resume이 준비 단계에서도 인덱스 정합을 유지함을 부수 확인. 이 방의 stage2
  transcript 행은 시작 시점에 미리 생성되는 계획 시각(planned schedule)이라 전환 표본에서
  제외했다 — spoken_at은 실전환 시 갱신되며, 518~526의 값이 실전환 시각임은 정렬
  deadline과의 ms 단위 부합으로 교차 검증된다.

Before 아키텍처와의 대비: due 판정이 전수 스캔이 아니라 `ZRANGEBYSCORE` 1회로 끝나므로,
동시 만료 규모가 커져도 판정 비용은 상수이고 증가하는 것은 실제 전환 작업뿐이다.
B=10에서 전환 지연이 S1 단건(+335ms p50)과 사실상 동일(+345~+382ms)하다는 것이 그 증거다.

## 5. 해석 제한

- 부하 계열의 상한은 IN_PROGRESS 10방·동시 만료 10건이다(2.1절 — 시뮬레이터 CPU 한계).
  20방·B=25 이상은 스테이징/운영 부하 테스트 항목으로 이관.
- 조합별 1~2회 실행. burst tail(p99)은 B=10 단일 실행 기준이다.
- STT 실경로(GMS)와 평가 생성은 키 부재로 범위 밖.
- 백엔드의 `stageEndsAt` 직렬화가 API마다 KST 벽시계에 `Z` 접미사를 붙이는 형태라
  측정 스크립트에서 +09:00 보정이 필요했다(DB naive timestamp 포함). 측정 산식은 전부
  상대 차이 기반이라 결과에는 영향 없음.
