# 프론트엔드 토론방 연동 가이드

토론방의 입장, 대기, 시작, 발언자 전환, 종료까지 백엔드가 제공하는 REST·STOMP·LiveKit 계약을 정리한 문서다.
프론트는 상태를 자체 계산해 확정하지 않고, 서버가 전달하는 전체 상태 스냅샷을 기준으로 화면을 갱신한다.

## 1. REST API

행위자 식별은 요청 바디의 `userId`가 아니라 인증 정보로 처리한다. 로컬 테스트에서는 `X-Dummy-User-Id`, 운영에서는 Bearer JWT를 사용한다.
액션 성공 응답은 `WaitingRoomStateRes`이며, 대부분의 액션은 같은 상태를 STOMP로 방 전체에 broadcast한다.

| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/api/debate-rooms/{id}/participants` | 현재 대기방·토론 상태 조회. broadcast하지 않음 |
| POST | `/api/debate-rooms/{id}/enter` | 참여자로 입장 |
| DELETE | `/api/debate-rooms/{id}/leave` | 대기 중인 참여자/관전자, 진행 중인 관전자 또는 현재 발언 대상이 아닌 교사 참여자 퇴장 |
| POST | `/api/debate-rooms/{id}/spectate` | 관전자로 입장 |
| PATCH | `/api/debate-rooms/{id}/spectate/toggle` | 참여자와 관전자 전환 |
| POST | `/api/debate-rooms/{id}/role` | 발언 슬롯 선택. body `{ "stepOrder": number, "side": "pro" \| "con" }` |
| POST | `/api/debate-rooms/{id}/role/reset` | 내 역할·팀·준비 상태 초기화 |
| POST | `/api/debate-rooms/{id}/ready` | 준비 상태 변경. body `{ "ready": boolean }` |
| POST | `/api/debate-rooms/{id}/start` | 방장이 토론 시작 |
| POST | `/api/debate-rooms/{id}/advance` | 현재 단일 발언자가 제한시간 전에 다음 단계로 이동 |
| POST | `/api/debate-rooms/{id}/livekit/token` | 참여자 또는 그룹 관전자의 발행 불가 LiveKit 연결 토큰 발급 |
| POST | `/api/debate-rooms/{id}/livekit/activate` | 연결된 사용자가 현재 참가자인지 다시 검증하고 해당 연결에 publish 권한 부여. 성공 시 `204` |
| POST | `/api/debate-rooms/{id}/livekit/reconcile` | 참가자의 연결·재연결 후 현재 서버 mute 정책을 새 track에 재적용. 성공 시 `204` |

`/advance`는 현재 발언자만 호출할 수 있다. 같은 순서에 여러 발언자가 있는 교차토론 단계는 제한시간 전 수동 전환을 허용하지 않는다.
모든 조회·대기실 액션·LiveKit API는 `debate_room.group_id`의 그룹 소유자 또는 구성원에게만 허용된다. 참여자 정원을 초과한 `/enter`·관전자→참여자 전환은 `DEBATE_ROOM_FULL`로 거부된다. 참여자 역할·준비 상태와 참여자/관전자 전환은 `WAITING`에서만 바꿀 수 있지만, 같은 그룹의 신규 관전자는 `PREPARING`·`IN_PROGRESS`에도 입장할 수 있다.

주요 `/advance` 오류는 다음과 같다.

| 에러 코드 | 의미 |
|---|---|
| `DEBATE_NOT_IN_PROGRESS` | 현재 토론 중이 아님 |
| `DEBATE_NOT_CURRENT_SPEAKER` | 현재 발언자가 아닌 사용자가 호출함 |
| `DEBATE_EARLY_ADVANCE_NOT_ALLOWED` | 동시 발언 단계는 제한시간까지 진행해야 함 |
| `DEBATE_MEDIA_CONTROL_FAILED` | LiveKit mute/unmute 반영에 3회 모두 실패함 |

## 2. STOMP 상태 구독

- WebSocket endpoint: `/ws`
- 상태 destination: `/topic/debate-rooms/{debateRoomId}/state`
- 서버가 상태 변경 시 push하며, 프론트가 상태 변경 요청을 보내기 위해 상태 topic에 publish하지 않는다.
- 운영 모드 STOMP `CONNECT` header: `Authorization: Bearer {accessToken}`
- 더미 인증 테스트 STOMP `CONNECT` header: `X-Dummy-User-Id: {userId}`
- 상태·채팅 destination은 해당 토론방 그룹의 소유자·구성원만 접근할 수 있다.

상태 이벤트 envelope:

```json
{
  "eventId": "uuid",
  "type": "TURN_STARTED",
  "debateRoomId": 10,
  "stateVersion": 4,
  "occurredAt": "2026-07-30T08:00:00Z",
  "serverNow": "2026-07-30T08:00:00Z",
  "state": {
    "status": "IN_PROGRESS",
    "currentStageOrder": 2,
    "currentSpeakerIds": ["3"],
    "remainingStageTimeSeconds": 60,
    "stageElapsedSeconds": 0,
    "stageEndsAt": "2026-07-30T08:01:00Z",
    "teamTotalTimeSeconds": { "pro": 180, "con": 180 },
    "remainingTeamTimeSeconds": { "pro": 120, "con": 180 },
    "participants": [],
    "spectators": [],
    "slots": []
  },
  "message": null
}
```

토론방이 교사에 의해 삭제되면 동일한 state topic으로 `DEBATE_ABORTED` 이벤트가 전송된다. 이 이벤트의 `state`는 삭제 직전에 만든 terminal snapshot이며 `message`는 `토론이 종료되었습니다`이다. 프론트는 이 이벤트를 일반 `DEBATE_FINISHED`보다 먼저 처리해 안내 후 메인 페이지(`/`)로 이동한다. `DEBATE_FINISHED`는 기존처럼 결과 페이지로 이동한다.

프론트는 `stateVersion`이 현재 상태보다 큰 이벤트만 반영한다. 화면은 항상 `event.state` 전체 스냅샷으로 렌더링하고 `type`은 카운트다운, 토스트, 라우팅 같은 일회성 UI 트리거로만 사용한다.

상태의 주요 필드는 다음과 같다.

| 필드 | 설명 |
|---|---|
| `currentSpeakerIds` | 현재 audio/video 송출이 허용된 발언자 ID 목록. 동시 발언이면 여러 명 |
| `remainingStageTimeSeconds` | 현재 단계에 남은 그룹 전체 제한시간 |
| `stageElapsedSeconds` | 현재 단계에서 경과한 시간 |
| `stageEndsAt` | 서버 기준 단계 종료 예정 시각. 타이머의 기준값 |
| `teamTotalTimeSeconds` | 팀별 전체 발언시간. 같은 stage는 한 번만 합산 |
| `remainingTeamTimeSeconds` | 서버가 계산한 팀별 남은 발언시간 |
| `slots[].speechSeconds` | 해당 슬롯의 발언 제한시간 |

`teamTotalTimeSeconds`와 `remainingTeamTimeSeconds`의 key는 `pro`, `con`이다. 팀 전체 제한시간은 동시 발언자 수와 무관하게 한 번만 차감한다. 준비시간은 팀 시간에서 차감하지 않는다.

JavaScript의 정수 정밀도 손실을 방지하기 위해 사용자 식별자는 모두 문자열로 전달한다. 대상 필드는 `hostUserId`, `currentSpeakerIds[]`, `participants[].userId`, `spectators[].userId`, `slots[].occupantUserId`이며, `occupantUserId`는 미배정 슬롯에서 `null`이다.

## 3. 상태 진행 순서

```text
WAITING
  └─ 방장 POST /start
       └─ PREPARING (최초 5초)
            └─ TURN_STARTED / IN_PROGRESS
                 ├─ 제한시간 만료 → 다음 단계
                 ├─ 현재 단일 발언자 POST /advance → 다음 단계
                 └─ 동시 발언 단계 → 제한시간까지 유지
                      └─ 모든 단계 종료 → FINISHED
```

단계 사이 준비시간이 설정되어 있으면 `DEBATE_PREPARING` 이벤트를 먼저 보낸다. 설정이 없으면 바로 `TURN_STARTED`를 보낸다. 단계 전환은 500ms 주기의 서버 스케줄러가 자동 처리하므로 사용자에게 보이는 오차는 1초 이내이며, 프론트 타이머가 0이 된 뒤 별도 자동 전환 API를 호출하지 않는다.

토론 시작 시 서버는 역할 정의, 방 역할, transcript 레코드를 미리 생성한다. 각 transcript의 `spokenAt`·`endedAt`은 예정 시각으로 먼저 기록된다. 단계가 실제로 시작되면 시작·예정 종료 시각을 현재 흐름에 맞추고, 끝나면 `endedAt`을 실제 전환 시각으로 갱신한다. 따라서 수동 조기 전환 뒤에도 `endedAt < spokenAt`인 구간이 생기지 않는다.

## 4. LiveKit 미디어 제어

방 이름은 `malhaebom-debate-{debateRoomId}`, 참여자 identity는 `user-{userId}` 형식이다.

- 실제 토론방 join token은 일반 참가자·관전자에게 `canPublish=false`, `canSubscribe=true`로 발급한다. 담당 교사 관전자는 일시정지 중에만 `canPublish=true`로 발급되고, 교사 참여자는 일반 참가자 토큰을 사용한다.
- 일반 참가자와 교사 참여자는 LiveKit 연결 후 `/livekit/activate`를 호출한다. 서버가 현재 Redis 역할과 토론 상태를 다시 확인한 뒤 현재 연결에만 `canPublish=true`를 부여한다.
- 일반 관전자는 `/livekit/activate`를 호출하지 않으며 계속 subscribe만 가능하다. 담당 교사 관전자는 일시정지 중에만 publish 권한을 받고, 일시정지가 해제되면 권한과 기존 track registry가 회수된다. 권한 회수 후에는 이미 unpublish될 수 있는 stale SID에 별도 mute 요청을 보내지 않는다.
- 단계 전환 때 publish 권한을 회수하거나 참가자를 재연결하지 않는다.
- 서버가 LiveKit Room Service의 audio/video track mute·unmute만 변경한다.
- video track은 참여자 화면이 항상 보이도록 토론 내내(`WAITING`·`PREPARING`·`IN_PROGRESS`) unmute를 유지하고, `FINISHED`에서만 mute한다.
- audio track은 발언자 정책을 따른다.
  - `WAITING`에서는 대기실 미디어 확인을 위해 참여자 전원 unmute한다.
  - `PREPARING`에서는 모든 참여자를 mute한다.
- `IN_PROGRESS`에서는 현재 `currentSpeakerIds`의 참여자만 unmute하고, 나머지 참여자는 mute한다.
- 담당 교사 관전자의 audio/video는 일시정지 중에만 unmute한다. 교사 참여자는 일반 참여자와 동일하게 처리되므로 자신의 userId가 `currentSpeakerIds`에 포함되면 일시정지하지 않은 상태에서도 audio가 unmute된다.
- 교사가 다른 참여자의 마이크를 제어하는 API는 일시정지 중에만 허용된다.
- 프론트는 local audio/video track을 먼저 muted 상태로 publish한다. 서버 reconcile이 성공하면 video는 즉시 원격 unmute되고, audio는 `WAITING` 또는 현재 발언자 정책에 해당할 때만 원격 unmute된다.
- 필요한 트랙 제어에 실패하면 최대 3회 재시도한다. 실제 track 제어 실패는 `CONTROL_FAILED`를 보내고 이전 Redis 상태를 유지한다.
- 담당 교사 관전자가 resume으로 publish 권한을 잃으면 성공한 권한 회수 직후 해당 교사의 track registry를 삭제한다. 다음 pause에서 새로 publish된 track만 다시 registry에 기록한다.
- 토론 시작 전 미접속 참가자는 시작 실패로 처리한다. 진행 중 브라우저 종료 등으로 LiveKit 방에서 이탈한 참가자는 3회 확인 후 제어 대상에서 제외하고 단계 전환을 계속한다.
- 프론트는 일반 참가자·교사 참여자의 최초 연결과 LiveKit 재연결 때 `/livekit/activate`로 publish 권한을 다시 받은 뒤 muted audio/video track을 준비하고 `/livekit/reconcile`을 호출한다. 담당 교사 관전자는 일시정지 상태 변화에 맞춰 토큰을 다시 받고 audio/video track을 준비하거나 정리한다.
- 대기실에서 참가자가 관전자로 전환되면 Backend가 현재 LiveKit 연결의 publish 권한을 회수한 뒤 Redis 역할 변경을 저장한다. Frontend는 바뀐 관전자 토큰으로 다시 연결한다.

따라서 프론트는 단계마다 카메라를 끊었다가 다시 publish하지 않는다. LiveKit의 track muted/unmuted 이벤트를 받아 미디어 UI만 갱신한다.

## 5. 종료 처리

마지막 단계가 끝나면 서버는 다음 순서로 처리한다.

1. 모든 참여자의 audio/video track을 mute한다.
2. 성공한 참가자의 LiveKit track registry를 Redis에서 삭제한다.
3. 마지막 단계 transcript의 실제 `endedAt`을 저장한다.
4. `debate_room.ended_at`에 실제 종료 시각을 저장한다.
5. Redis 세션을 `FINISHED`로 저장한다.
6. DB transaction 커밋 후 `DEBATE_FINISHED`를 broadcast한다.

종료 후 새로고침한 클라이언트는 `GET /participants`의 `status: FINISHED`를 보고 결과 화면으로 이동한다. `DEBATE_FINISHED` 이벤트의 `state`에는 `currentSpeakerIds: []`, 팀별 남은 시간이 0으로 포함된다.

## 6. 연결 및 재동기화 권장 순서

1. STOMP 연결 후 상태 topic을 구독한다.
2. `GET /participants`로 초기 snapshot을 조회한다.
3. LiveKit 토큰을 발급받고 방에 연결한다. 토론 시작 전에 연결해 두는 것을 권장한다.
4. 일반 참가자·교사 참여자는 `POST /livekit/activate` 성공과 LiveKit permission 반영을 확인한 뒤 local audio/video track을 muted 상태로 publish하고 `POST /livekit/reconcile`을 호출한다. 일반 관전자는 이 과정을 건너뛰고, 담당 교사 관전자는 일시정지 중에만 local track을 publish한다.
5. 수신 이벤트의 `stateVersion`을 비교해 최신 snapshot만 반영한다.
6. STOMP가 재연결되면 `GET /participants`를 다시 호출한다.
7. LiveKit이 재연결되면 참가자는 `/livekit/activate` → 누락 track publish → `/livekit/reconcile` 순서를 다시 수행한다.
8. 대기방을 나가거나 진행 중 관전자·교사가 화면을 떠날 때 `DELETE /leave`를 호출한다. 일반 참여자는 녹음·전사 보존을 위해 진행 중 세션에서 제거하지 않으며, 현재 발언 대상인 교사 참여자는 발언을 마친 뒤 퇴장할 수 있다.

Backend 재시작 중 토론 상태 복구는 현재 범위에 포함하지 않는다.
