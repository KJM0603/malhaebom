# 프론트엔드 토론방 연동 가이드

토론방 **입장 → 대기방 → 토론 시작 → 단계 진행 → 종료**까지, 백엔드(`feat/S15P11A605-199` 기준)가 제공하는
계약(REST + STOMP + LiveKit)을 프론트가 어떻게 소비해야 하는지 정리한 문서다.

현재 프론트의 `DiscussionLobbyPage`, `DiscussionLivePage`는 전부 목(mock) 데이터로 동작하고,
LiveKit 연결은 `LiveKitDevPage`(개발용 토큰 엔드포인트)에만 존재한다. 이 문서는 그 목 코드를
실제 서버 상태로 교체하기 위한 작업 목록과 코드 수정 방향을 담는다.

---

## 1. 백엔드가 제공하는 계약 요약

### 1.1 REST API (대기방 액션)

모든 액션은 Redis 세션을 변경한 뒤 **결과 스냅샷을 응답으로 주고, 동시에 STOMP로 방 전체에 broadcast**한다.
행위자 식별은 `CurrentUserIdProvider`(로컬: 더미 헤더, 운영: JWT Bearer)로 이루어지므로 요청 바디에 userId를 넣지 않는다.

| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/api/debate-rooms/{id}/participants` | 대기방/토론 전체 상태 스냅샷 조회 (broadcast 없음) |
| POST | `/api/debate-rooms/{id}/enter` | 참여자로 입장 |
| POST | `/api/debate-rooms/{id}/spectate` | 관전자로 참여 |
| PATCH | `/api/debate-rooms/{id}/spectate/toggle` | 참여자 ↔ 관전자 전환 |
| POST | `/api/debate-rooms/{id}/role` | 발언 순서(slot) 선택 — body `{ "stepOrder": number }` |
| POST | `/api/debate-rooms/{id}/role/reset` | 내 역할/팀/준비 상태 일괄 해제 |
| POST | `/api/debate-rooms/{id}/ready` | 준비 완료/해제 — body `{ "ready": boolean }` |
| POST | `/api/debate-rooms/{id}/start` | 토론 시작 (방장 전용, `canStart == true`일 때) |
| POST | `/api/debate-rooms/{id}/livekit/token` | LiveKit 접속 토큰 발급 (참여자·그룹 관전자) |

모든 대기방 API의 응답 타입은 동일하게 `WaitingRoomStateRes`(아래 1.3)다.
LiveKit 토큰 응답은 `ApiResponse<LiveKitTokenResponse>` 래핑: `{ serverUrl, token, roomName, identity, expiresInSeconds }`.

### 1.2 WebSocket (STOMP over SockJS)

- 접속 엔드포인트: **`/ws`** (SockJS)
- 브로커 prefix: `/topic`, 앱 prefix: `/app`

| 용도 | destination | payload |
|---|---|---|
| 상태 이벤트 구독 | `/topic/debate-rooms/{id}/state` | `DebateRoomStateEvent` |
| 채팅 구독 | `/topic/debate-rooms/{id}/chat` | `ChatMessageRes` `{ senderId, senderName, content, sentAt }` |
| 채팅 전송 | `/app/debate-rooms/{id}/chat` | `{ senderId: number, content: string }` |

채팅 욕설 필터는 **서버**(`BannedWordFilter`)가 수행한다. 현재 `DiscussionLobbyPage`에 있는
클라이언트 필터(`maskInappropriateChatText`)는 서버 연동 후 제거한다.

### 1.3 상태 이벤트 envelope

```ts
interface DebateRoomStateEvent {
  eventId: string;
  type: DebateRoomStateEventType;
  debateRoomId: number;
  stateVersion: number;      // 단조 증가. 이보다 낮거나 같은 버전의 이벤트는 무시
  occurredAt: string;        // ISO Instant
  serverNow: string;         // 서버 기준 현재 시각 → 클라이언트 시계 보정용
  state: WaitingRoomState;   // 이벤트 발생 "후"의 전체 스냅샷
}

type DebateRoomStateEventType =
  | 'WAITING_ROOM_UPDATED'  // 입장/역할선택/준비/관전 등 대기방 변경
  | 'DEBATE_CONNECTING'
  | 'DEBATE_PREPARING'      // 시작 직후 5초 준비 + 단계 사이 작전시간
  | 'DEBATE_STARTED'
  | 'TURN_STARTED'          // 발언 단계 시작 (status IN_PROGRESS)
  | 'TURN_ENDED'
  | 'TRANSCRIPT_UPDATED'
  | 'CONTROL_RETRYING'      // LiveKit 권한 반영 재시도 중 (상태는 이전 스냅샷)
  | 'CONTROL_FAILED'        // 권한 반영 최종 실패
  | 'DEBATE_FINISHED'       // 모든 단계 종료
  | 'DEBATE_ABORTED';

interface WaitingRoomState {
  debateRoomId: number;
  status: 'WAITING' | 'PREPARING' | 'IN_PROGRESS' | 'FINISHED';
  stateVersion: number;
  hostUserId: number;
  participantCount: number;
  canStart: boolean;                    // 방장 시작 버튼 활성 조건 (서버가 판정)
  currentStageOrder: number | null;
  currentSpeakerIds: number[];          // 지금 발언(마이크 송출) 가능한 유저들
  remainingStageTimeSeconds: number | null;
  stageElapsedSeconds: number | null;
  stageEndsAt: string | null;           // ISO Instant. 타이머는 이 값 기준으로 계산
  teamTotalTimeSeconds: Record<string, number>;      // 팀별 전체 발언 시간. 같은 stage는 1회만 합산
  remainingTeamTimeSeconds: Record<string, number>;  // 서버가 계산한 팀별 남은 발언 시간
  participants: { userId: number; userName: string; team: string | null;
                  ready: boolean; slotOrders: number[] }[];
  spectators: { userId: number; userName: string }[];
  slots: { stepOrder: number; side: string; roleLabel: string;
           speechSeconds: number; occupantUserId: number | null;
           occupantName: string | null }[];
}
```

`teamTotalTimeSeconds`와 `remainingTeamTimeSeconds`의 key는 슬롯의 `side` 값(`pro`, `con`)이다.
같은 `stepOrder`에 여러 슬롯이 있어도 그룹 전체가 하나의 제한시간을 공유하므로 해당 stage의 시간은 팀별로 한 번만 합산한다.
`remainingTeamTimeSeconds`는 준비 시간은 차감하지 않고, 종료된 stage의 시간과 현재 발언 stage의 경과 시간만 차감한 서버 계산값이다.
따라서 프론트는 `myParticipant.team`을 key로 사용해 `remainingTeamTimeSeconds[myParticipant.team]`을 표시하면 된다.

핵심 원칙: **화면은 항상 `event.state` 스냅샷으로 렌더링**하고, `event.type`은
네비게이션·사운드·토스트 같은 1회성 UX 트리거로만 쓴다. 그러면 이벤트 하나를 놓쳐도 다음
스냅샷으로 자동 복구된다.

### 1.4 서버 상태 머신 흐름

```
WAITING ──(방장 start)──▶ PREPARING(5초, DEBATE_PREPARING)
   ▲                            │ 스케줄러(100ms 폴링)가 stageEndsAt 만료 감지
   │                            ▼
   │                    IN_PROGRESS (TURN_STARTED, 단계 N)
   │                            │ 만료
   │              ┌─────────────┴─────────────┐
   │       작전시간 ON                  작전시간 OFF
   │              ▼                           ▼
   │   PREPARING (DEBATE_PREPARING)   다음 단계 TURN_STARTED
   │              │ 만료
   │              ▼
   │      다음 단계 TURN_STARTED ─ ... ─▶ 마지막 단계 만료
   │                                          ▼
   └───────────────────────────── FINISHED (DEBATE_FINISHED)
```

- 단계 전환은 **전부 서버 주도**다. 프론트는 타이머가 0이 되어도 아무 API를 호출하지 않는다.
  다음 이벤트가 올 때까지 기다린다(늦어도 수백 ms 안에 온다).
- 같은 `stepOrder`를 여러 명이 가지면 `currentSpeakerIds`에 여러 명이 들어온다(동시 발언).

### 1.5 LiveKit 권한 규칙 (서버가 제어)

- room 이름: `malhaebom-debate-{debateRoomId}`, identity: `user-{userId}` — 원격 참가자와
  앱 유저 매핑은 identity에서 `user-` prefix를 떼어 얻는다.
- 토큰 발급 시점의 `canPublish`:
  - `WAITING` / `PREPARING` / `IN_PROGRESS`: 토론 참여자 전원 publish 가능
  - 관전자: 항상 subscribe만 가능
- 단계 전환 때 서버는 `updateParticipant`를 호출하지 않는다. publish 권한을 회수하면 기존 트랙이 unpublish되어 카메라가 사라질 수 있으므로, 참가자 권한은 토론 중 유지한다.
- 서버는 LiveKit Room Service의 `mutePublishedTrack`으로 참가자의 audio/video 트랙만 mute/unmute한다. 프론트는 재연결하거나 트랙을 재발행하지 않고 LiveKit의 mute/unmute 이벤트로 UI를 갱신한다.
- mute 이후 `ListParticipants`에서 트랙이 누락될 수 있으므로 Backend는 participant SID와 audio/video track SID를 Redis에 6시간 보관하고, 같은 participant가 다시 조회되면 보이는 SID만 갱신하면서 누락된 SID는 유지한다.
- 필요한 audio/video 트랙이 없으면 `CONTROL_RETRYING`을 최대 3회 발행하고, 최종 실패 시 `CONTROL_FAILED` 이벤트와 함께 이전 토론 상태를 유지한다.

---

## 2. 입장 순간부터 프론트가 해야 할 일 (타임라인)

### 단계 0 — 방 목록에서 입장 버튼 클릭
1. `POST /enter` (또는 관전이면 `POST /spectate`) 호출.
2. 성공하면 `/rooms/{id}/device-check`로 이동 (현 라우팅 유지).
   - 실패(정원 초과, 진행 중 등)는 에러코드별 안내 후 목록에 머무름.

### 단계 1 — 대기방(`/rooms/{id}/lobby`) 마운트
순서가 중요하다. **구독 → 스냅샷 조회** 순으로 해야 사이 이벤트를 놓치지 않는다.

1. STOMP 연결 후 `/topic/debate-rooms/{id}/state`, `/topic/debate-rooms/{id}/chat` 구독.
2. `GET /participants`로 초기 스냅샷 확보.
3. 이후 수신하는 모든 이벤트는 `stateVersion`이 현재 보유 버전보다 **클 때만** 반영.
4. LiveKit 토큰 발급(`POST /livekit/token`) 후 room 접속 — 대기방에서 미리 연결해 두면
   토론 시작 시 끊김이 없다. `WAITING`에서는 참여자 전원이 publish 가능하므로 캠 프리뷰도 가능.
5. 재연결(네트워크 단절 후 STOMP reconnect) 시에는 반드시 `GET /participants`를 다시 호출해
   스냅샷을 재동기화한다.

### 단계 2 — 대기방 상호작용
모든 버튼은 REST 호출만 하고, **화면 갱신은 STOMP 스냅샷으로만** 한다(응답으로 낙관적 갱신을 하면
버전 관리가 이중화된다. 응답은 에러 처리용으로만 사용).

- 역할 카드 클릭 → `POST /role { stepOrder }` (해제는 같은 stepOrder 재선택이 아니라 서버 정책 확인 필요 — 현재는 `role/reset`으로 일괄 해제)
- 다시 선택하기 → `POST /role/reset`
- 준비 완료/취소 → `POST /ready { ready }`
- 관전 전환 → `PATCH /spectate/toggle`
- 시작 버튼: `isHost = user.id === state.hostUserId`, 활성화는 **`state.canStart`** 사용
  (프론트가 자체 계산하던 `startBlockedReason` 로직은 보조 안내문 용도로만 유지)
- 채팅: `/app/debate-rooms/{id}/chat`로 publish, 수신은 chat topic. 클라이언트 필터 제거.

### 단계 3 — 토론 시작
1. 방장이 `POST /start` 호출.
2. 전원이 `DEBATE_PREPARING` 이벤트 수신 (`status: 'PREPARING'`, `stageEndsAt = 지금+5초`,
   `currentStageOrder = 첫 단계`, `currentSpeakerIds = 첫 발언자들`).
3. **이 이벤트가 카운트다운 트리거다.** 현재 로비의 로컬 `COUNTDOWN_SECONDS` 카운트다운은
   방장 화면에서만 돌기 때문에 제거하고, 전원이 이벤트 기반으로 오버레이를 띄운다.
   남은 시간은 `stageEndsAt` 기준으로 계산(4.3 타이머 유틸 참고).
4. 카운트다운 오버레이를 띄운 채 `/rooms/{id}/debate`로 이동하거나, 이동 후 오버레이를 유지한다.
   (라우트 이동 시 STOMP·LiveKit 연결이 끊기지 않도록 연결 소유자를 페이지 밖으로 올릴 것 — 3.2 참고)

### 단계 4 — 토론 진행 (`/rooms/{id}/debate`)
`TURN_STARTED` 이벤트마다:

1. `state.currentStageOrder`로 현재 단계 정보(`slots`에서 해당 stepOrder의 side/roleLabel) 표시.
2. `state.currentSpeakerIds`로 발언자 하이라이트.
3. `stageEndsAt` + `serverNow` 시계 보정으로 남은 시간 타이머 구동.
4. **내가 발언자가 된 경우**: 서버가 내 audio/video 트랙을 unmute한다. 프론트는 서버 이벤트를 기준으로 UI를 갱신한다.
5. **발언권을 잃은 경우**: 서버가 내 audio/video 트랙을 mute한다. `TrackMuted` 수신 시 마이크·카메라 UI를 꺼진 상태로 표시한다.
6. `DEBATE_PREPARING`(단계 사이 작전시간)이 오면 "작전 시간" UI + 타이머.
7. `CONTROL_RETRYING`: "연결 안정화 중" 같은 가벼운 안내. `CONTROL_FAILED`: 진행 불가 안내
   (이 경우 상태 전환이 일어나지 않으므로 스냅샷은 이전 것이 유지된다).

### 단계 5 — 종료
- `DEBATE_FINISHED` 수신 → 서버가 참가자 audio/video 트랙을 mute한 뒤 `/rooms/{id}/result`로 이동.
- `DEBATE_ABORTED` 수신 → 안내 모달 후 방 목록으로.

### 단계 6 — 새로고침/재입장 복구
어느 페이지든 마운트 시 `GET /participants`의 `status`로 라우팅을 보정한다:

| status | 올바른 화면 |
|---|---|
| `WAITING` | lobby |
| `PREPARING` / `IN_PROGRESS` | debate |
| `FINISHED` | result |

LiveKit 토큰은 재발급(`POST /livekit/token`)할 수 있지만 단계 전환마다 재발급할 필요는 없다. 토론 참여자는 `WAITING`·`PREPARING`·`IN_PROGRESS` 동안 publish 권한을 유지하고, 관전자는 subscribe만 할 수 있다.

---

## 3. 프론트 코드 수정 가이드

### 3.1 사전 작업: 의존성과 공통 API 클라이언트

```bash
npm i @stomp/stompjs sockjs-client
npm i -D @types/sockjs-client
```

- `src/api/http.ts` (신규): `ApiResponse<T>` 언래핑 + 인증 헤더를 한곳에서 처리.
  현재 로컬 인증은 더미 헤더(`X-Dummy-User-Id`)이므로, `useCurrentUser`의 userId를 헤더에 싣는
  구현을 두고 운영 JWT로 갈아끼울 수 있게 함수 하나로 격리한다.
- `src/api/livekit.ts` 수정: 개발용 `/api/dev/livekit/token` 대신 정식
  `POST /api/debate-rooms/{id}/livekit/token` 사용. (기존 함수는 `LiveKitDevPage` 전용으로 남겨도 됨)
- `src/api/debateRoom.ts` (신규): 1.1의 대기방 액션 함수들.
- `src/types/debate.ts` (신규): 1.3의 `WaitingRoomState`, `DebateRoomStateEvent`, `ChatMessage` 타입.

### 3.2 상태 소유 구조: 페이지가 아니라 "방 세션"이 연결을 소유

lobby → debate로 라우트가 바뀌어도 STOMP/LiveKit 연결이 유지되어야 하므로, 연결과 상태를
페이지 컴포넌트 위로 올린다. 권장 구조:

```
src/
  hooks/
    useDebateRoomSocket.ts   # STOMP 연결/구독/재연결 (연결 라이프사이클만)
    useLiveKitRoom.ts        # LiveKit Room 연결/트랙/권한 이벤트
    useServerClock.ts        # serverNow 기반 시계 오프셋
    useStageTimer.ts         # stageEndsAt → 남은 초 (250ms 간격 재계산)
  contexts/
    DebateRoomProvider.tsx   # roomId 단위로 위 훅들을 묶어 제공
```

라우팅을 중첩 라우트로 바꿔 Provider가 lobby/debate/result를 감싸게 한다:

```tsx
// App.tsx
<Route path="/rooms/:roomId" element={<DebateRoomProvider />}>
  <Route path="device-check" element={<DiscussionDeviceCheckPage />} />
  <Route path="lobby" element={<DiscussionLobbyPage />} />
  <Route path="debate" element={<DiscussionLivePage />} />
  <Route path="result" element={<TeamResultPage />} />
</Route>
```

### 3.3 `DebateRoomProvider` 핵심 로직 (의사코드)

```tsx
function DebateRoomProvider() {
  const { roomId } = useParams();
  const [state, setState] = useState<WaitingRoomState | null>(null);
  const versionRef = useRef(-1);

  const applySnapshot = (snap: WaitingRoomState) => {
    if (snap.stateVersion <= versionRef.current) return; // 역전/중복 무시
    versionRef.current = snap.stateVersion;
    setState(snap);
  };

  useDebateRoomSocket(roomId, {
    onStateEvent: (event) => {
      syncServerClock(event.serverNow);        // 시계 오프셋 갱신
      applySnapshot(event.state);
      handleTransition(event.type, event.state); // 네비게이션/사운드 등 1회성 처리
    },
    onConnected: async () => {
      applySnapshot(await fetchWaitingRoomState(roomId)); // 최초/재연결 동기화
    },
  });

  // handleTransition: DEBATE_PREPARING(WAITING에서 처음) → navigate('debate'),
  //                   DEBATE_FINISHED → navigate('result')
  return <Outlet context={{ state, ... }} />;
}
```

`stateVersion` 가드 덕분에 REST 응답과 STOMP 이벤트가 어떤 순서로 도착해도 안전하다.

### 3.4 타이머: `remainingStageTimeSeconds`가 아니라 `stageEndsAt`을 쓴다

이벤트에 담긴 남은 초는 발행 시점 값이라 지연만큼 어긋난다. 오프셋 보정 방식으로 계산한다:

```ts
// useServerClock.ts
let offsetMs = 0; // serverNow - clientNow
export const syncServerClock = (serverNow: string) => {
  offsetMs = new Date(serverNow).getTime() - Date.now();
};
export const serverTimeNow = () => Date.now() + offsetMs;

// useStageTimer.ts
const remaining = stageEndsAt
  ? Math.max(0, Math.ceil((new Date(stageEndsAt).getTime() - serverTimeNow()) / 1000))
  : null;
```

타이머가 0에 도달해도 단계 전환 UI는 **서버 이벤트가 왔을 때만** 바꾼다.

### 3.5 `DiscussionLobbyPage` 수정 매핑

현재 코드(전부 목)에서 서버 상태로의 대응표:

| 현재 목 코드 | 대체 |
|---|---|
| `MOCK_PARTICIPANTS` / `MOCK_SPECTATORS` | `state.participants` / `state.spectators` |
| `MOCK_ROLE_SLOTS` (id 문자열, title/description) | `state.slots` (`stepOrder`, `side`, `roleLabel`, `occupantUserId`) — 설명문/이모지 같은 표시 전용 텍스트는 `stepOrder`·`side` 키의 프론트 상수 맵으로 유지 |
| `selectedRoleIds` / `releasedRoleIds` 로컬 상태 | 삭제. 내 선택 여부는 `slot.occupantUserId === myUserId`로 파생 |
| `ready` 로컬 상태 | `state.participants.find(p => p.userId === myUserId)?.ready` |
| `lobbyMode` (participant/spectator) | 내 userId가 participants/spectators 어느 쪽에 있는지로 파생 |
| `ROOM_INFO.hostUserId` | `state.hostUserId` |
| `startBlockedReason` 계산 후 버튼 비활성 | 버튼 활성은 `state.canStart && isHost`, 계산 로직은 안내문 용도로만 |
| 로컬 카운트다운(`lobbyPhase`, `setInterval`, `navigate`) | 삭제. `DEBATE_PREPARING` 이벤트 + `stageEndsAt` 타이머로 대체 |
| `maskInappropriateChatText` + 로컬 chat state | STOMP chat 구독/발행으로 대체 (필터는 서버) |
| `side: 'pro' | 'con'` 소문자 타입 | 서버 `side` 문자열 확인 후 매핑 함수 한 곳에서 변환 |

주의: 현재 `useCurrentUser`의 `user.id`는 문자열(`'u1'`)이다. 서버 userId는 `number`이므로
사용자 타입 정리가 선행되어야 한다(더미 로그인 단계에서라도 숫자 id 부여).

### 3.6 `DiscussionLivePage` 구현 포인트

현재 정적 목업(141줄)이므로 사실상 신규 구현. 필요한 요소:

1. **참가자 그리드**: `state.participants` × LiveKit 원격 트랙 매칭
   (`participant.identity === 'user-' + userId`). `LiveKitDevPage`의 `TrackView` 패턴 재사용.
2. **현재 단계 배너**: `currentStageOrder` → `slots`에서 side/roleLabel, `status === 'PREPARING'`이면 "작전 시간".
3. **타이머**: `useStageTimer`.
4. **팀 전체 남은 시간**: `remainingTeamTimeSeconds[myParticipant.team]`을 오른쪽 팀 타이머에 표시하고,
   전체 기준이 필요하면 `teamTotalTimeSeconds[myParticipant.team]`을 사용한다.
5. **슬롯별 제한 시간**: 현재 단계의 `slots[].speechSeconds`를 사용한다.
6. **발언자 하이라이트 + 서버 mute 상태 반영**:

```ts
room.on(RoomEvent.TrackMuted, syncMutedUi);
room.on(RoomEvent.TrackUnmuted, syncUnmutedUi);
```

7. **이벤트 토스트/사운드**: `TURN_STARTED`(단계 시작 알림), `CONTROL_RETRYING`/`CONTROL_FAILED`,
   `DEBATE_FINISHED`(결과 화면 이동).

### 3.7 `useDebateRoomSocket` 스켈레톤

```ts
import { Client } from '@stomp/stompjs';
import SockJS from 'sockjs-client';

export function useDebateRoomSocket(roomId, { onStateEvent, onChat, onConnected }) {
  useEffect(() => {
    const client = new Client({
      webSocketFactory: () => new SockJS('/ws'),
      reconnectDelay: 3000,
      onConnect: () => {
        client.subscribe(`/topic/debate-rooms/${roomId}/state`, (m) =>
          onStateEvent(JSON.parse(m.body)));
        client.subscribe(`/topic/debate-rooms/${roomId}/chat`, (m) =>
          onChat(JSON.parse(m.body)));
        onConnected(); // 여기서 GET /participants로 스냅샷 재동기화
      },
    });
    client.activate();
    return () => void client.deactivate();
  }, [roomId]);

  const sendChat = (senderId: number, content: string) =>
    client.publish({
      destination: `/app/debate-rooms/${roomId}/chat`,
      body: JSON.stringify({ senderId, content }),
    });
}
```

Vite dev 서버라면 `vite.config.ts`의 proxy에 `/ws`(ws: true)와 `/api`를 추가한다.

---

## 4. 구현 순서 제안 (PR 쪼개기)

1. **기반**: 타입(`types/debate.ts`) + API 클라이언트(`api/http.ts`, `api/debateRoom.ts`) + STOMP 훅. 로비에서 상태 조회·구독만 붙여 콘솔로 검증.
2. **대기방 액션 연동**: enter/role/ready/spectate/start 버튼을 실제 API로 교체, 목 데이터 제거, 채팅 STOMP 연동.
3. **시작 흐름**: `DEBATE_PREPARING` 기반 카운트다운 + debate 라우트 전환 + `DebateRoomProvider` 도입(중첩 라우트).
4. **토론 화면**: LiveKit 연결(정식 토큰), 참가자 그리드, 타이머, 발언자 마이크 제어.
5. **마감**: FINISHED/ABORTED 처리, 새로고침 복구 라우팅, CONTROL_* 안내, 에러 코드별 UX.

## 5. 놓치기 쉬운 것들

- **이벤트보다 스냅샷**: 모든 렌더링은 `event.state`로. `type`은 트리거로만.
- **stateVersion 가드**: REST 응답·STOMP 이벤트 도착 순서는 보장되지 않는다.
- **타이머 0 ≠ 단계 종료**: 전환은 항상 서버 이벤트로. 0초에서 몇백 ms 머무는 것이 정상.
- **CONTROL_RETRYING/FAILED의 `state`는 이전 스냅샷**이다(전환 실패 상황). 버전 가드가 있으면 자연스럽게 무시되고, 안내 UI만 `type`으로 처리하면 된다.
- **LiveKit 토큰 TTL**(`expiresInSeconds`): 대기방 체류가 길어질 수 있으므로 연결 실패/만료 시 재발급 로직을 넣는다. 이미 연결된 세션은 토큰 만료와 무관하게 유지된다.
- **관전자**는 LiveKit publish 불가 + ready/role API 사용 불가. UI에서 해당 버튼을 숨기거나 비활성.
- **`user.id` 타입 불일치**(현재 문자열 목 유저 vs 서버 숫자 id)를 먼저 정리해야 이후 작업이 수월하다.
