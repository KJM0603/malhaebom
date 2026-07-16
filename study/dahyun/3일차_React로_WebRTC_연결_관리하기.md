# 3일차 (7/15) - React로 WebRTC 연결 관리하기

## 학습 주제

토론 서비스의 실시간 음성·영상 기능을 구현한다고 가정하고, Vue 대신 React를 선택할 수 있는 이유와 React에서 WebRTC 연결을 관리하는 방법을 학습한다.

## 학습 이유

WebRTC는 브라우저 API를 이용하는 기술이므로 Vue와 React 모두에서 구현할 수 있다. 두 프레임워크의 성능 차이 때문에 React를 선택하는 것은 아니다.

다만 화상 토론 기능에서는 카메라와 마이크, WebSocket, `RTCPeerConnection`처럼 화면 렌더링과 별개로 오래 유지되어야 하는 객체가 많다. React는 `useRef`와 `useEffect`를 이용해 이런 외부 시스템을 컴포넌트 생명주기에 맞춰 연결하고 해제하는 구조를 만들기 좋다.

이번 학습에서는 React를 사용했을 때 WebRTC 연결 상태를 어떻게 분리하고 관리할 수 있는지 정리한다.

## Vue 대신 React를 선택하는 이유

### React가 항상 더 좋은 것은 아니다

Vue는 템플릿 문법이 직관적이고, Composition API의 `ref`, `onMounted`, `onUnmounted`를 사용하면 WebRTC를 충분히 구현할 수 있다. 팀 프로젝트가 이미 Vue를 사용한다면 기술 통일성과 유지보수 측면에서 Vue를 선택하는 것이 더 적절하다.

이번 서비스에서 React를 선택하는 이유는 "Vue보다 무조건 우수해서"가 아니라, 실시간 연결 객체와 화면 상태를 분리하는 방식을 학습하고 적용하기에 적합하기 때문이다.

### 1. 외부 시스템 연결을 `useEffect`로 관리할 수 있다

WebRTC는 React 밖에 있는 브라우저 API와 통신한다. 카메라를 켜고, WebSocket을 연결하고, PeerConnection을 생성하는 작업은 화면을 그리는 작업과 다르다.

React의 `useEffect`는 이런 외부 시스템과 연결할 때 사용할 수 있다.

```tsx
useEffect(() => {
  // 입장 시: 카메라, 마이크, WebSocket, WebRTC 연결 준비

  return () => {
    // 퇴장 시: 스트림과 연결 해제
  };
}, []);
```

토론방 컴포넌트가 화면에서 사라질 때 정리 함수가 실행되므로, 연결 종료 로직을 한곳에 모을 수 있다.

### 2. 렌더링과 관계없는 WebRTC 객체를 `useRef`에 보관할 수 있다

`RTCPeerConnection`, `WebSocket`, `MediaStream`은 값이 변경되었다고 화면을 다시 그릴 필요가 없는 객체이다. 이런 객체를 `useState`에 넣으면 불필요한 렌더링이 발생하거나 관리가 복잡해질 수 있다.

`useRef`는 렌더링 사이에 값을 유지하지만, 값이 바뀌어도 화면을 다시 렌더링하지 않는다. 따라서 다음과 같이 사용할 수 있다.

```tsx
const localVideoRef = useRef<HTMLVideoElement | null>(null);
const peerConnectionRef = useRef<RTCPeerConnection | null>(null);
const socketRef = useRef<WebSocket | null>(null);
const localStreamRef = useRef<MediaStream | null>(null);
```

- `localVideoRef`: 내 카메라 영상을 보여줄 video 요소
- `peerConnectionRef`: 상대방과 연결하는 WebRTC 객체
- `socketRef`: signaling 메시지를 보내는 WebSocket 객체
- `localStreamRef`: 카메라와 마이크로부터 받은 미디어 스트림

반대로 마이크 음소거 여부, 현재 참여자 수, 연결 상태처럼 화면에 표시해야 하는 값은 `useState`로 관리한다.

```tsx
const [isMuted, setIsMuted] = useState(false);
const [connectionStatus, setConnectionStatus] = useState<'idle' | 'connecting' | 'connected'>('idle');
```

## React에서 WebRTC 연결 흐름

```text
토론방 입장
  → getUserMedia로 카메라·마이크 권한 요청
  → 로컬 영상을 video 요소에 표시
  → WebSocket 연결 후 방 입장 메시지 전송
  → RTCPeerConnection 생성
  → 내 미디어 트랙 추가
  → WebSocket으로 offer, answer, ICE candidate 교환
  → 상대방 스트림 수신 및 화면 표시
  → 퇴장 시 모든 트랙과 연결 종료
```

### 1. 카메라와 마이크 가져오기

브라우저의 `navigator.mediaDevices.getUserMedia()`를 호출하면 사용자에게 권한을 요청하고, 허용되면 `MediaStream`을 반환한다.

```tsx
const stream = await navigator.mediaDevices.getUserMedia({
  video: true,
  audio: true,
});

localStreamRef.current = stream;

if (localVideoRef.current) {
  localVideoRef.current.srcObject = stream;
}
```

`video` 요소에는 `autoPlay`, `playsInline`, `muted` 속성을 설정한다. 자신의 영상은 음성이 다시 입력되는 것을 막기 위해 `muted`가 필요하다.

```tsx
<video ref={localVideoRef} autoPlay playsInline muted />
```

### 2. `RTCPeerConnection` 생성 및 미디어 트랙 추가

`RTCPeerConnection`은 상대 브라우저와의 WebRTC 연결을 관리하는 객체이다. STUN 서버 정보와 함께 생성하고, 로컬 스트림의 각 트랙을 연결에 추가한다.

```tsx
const peerConnection = new RTCPeerConnection({
  iceServers: [{ urls: 'stun:stun.l.google.com:19302' }],
});

peerConnectionRef.current = peerConnection;

localStreamRef.current?.getTracks().forEach((track) => {
  peerConnection.addTrack(track, localStreamRef.current!);
});
```

STUN 서버는 브라우저가 외부 네트워크에서 연결 가능한 후보 주소를 찾도록 돕는다. 실제 서비스에서는 직접 연결에 실패하는 환경까지 고려해 TURN 서버도 준비해야 한다.

### 3. 상대방 미디어 스트림 받기

상대방이 보낸 트랙은 `ontrack` 이벤트로 받을 수 있다. 받은 스트림을 상대방 video 요소의 `srcObject`에 연결하면 화면에 영상이 출력된다.

```tsx
const remoteVideoRef = useRef<HTMLVideoElement | null>(null);

peerConnection.ontrack = (event) => {
  const [remoteStream] = event.streams;

  if (remoteVideoRef.current) {
    remoteVideoRef.current.srcObject = remoteStream;
  }
};
```

### 4. WebSocket으로 signaling 메시지 교환하기

WebRTC는 실제 미디어 전송을 담당하지만, 처음에 offer, answer, ICE candidate를 상대방에게 전달하는 방법은 제공하지 않는다. 이 정보를 전달하는 과정을 signaling이라고 하며, 보통 WebSocket을 사용한다.

```text
사용자 A                         signaling 서버                         사용자 B
  | ---- offer ----------------------> | ---- offer --------------------> |
  | <--- answer ---------------------- | <--- answer ------------------- |
  | ---- ICE candidate --------------> | ---- ICE candidate ----------> |
  | <--- ICE candidate -------------- | <--- ICE candidate ----------- |
  |================ WebRTC 연결 ================================>|
```

React에서는 WebSocket 객체도 `useRef`에 보관하고, 수신 메시지 종류에 따라 PeerConnection 메서드를 호출한다.

```tsx
socket.onmessage = async (event) => {
  const message = JSON.parse(event.data);
  const peerConnection = peerConnectionRef.current;

  if (!peerConnection) return;

  if (message.type === 'offer') {
    await peerConnection.setRemoteDescription(message.offer);
    const answer = await peerConnection.createAnswer();
    await peerConnection.setLocalDescription(answer);
    socket.send(JSON.stringify({ type: 'answer', answer }));
  }

  if (message.type === 'answer') {
    await peerConnection.setRemoteDescription(message.answer);
  }

  if (message.type === 'ice-candidate') {
    await peerConnection.addIceCandidate(message.candidate);
  }
};
```

또한 ICE candidate가 생성될 때마다 signaling 서버를 거쳐 상대방에게 전달해야 한다.

```tsx
peerConnection.onicecandidate = (event) => {
  if (event.candidate) {
    socket.send(JSON.stringify({
      type: 'ice-candidate',
      candidate: event.candidate,
    }));
  }
};
```

## 퇴장 시 반드시 정리할 것

토론방을 나갔는데 카메라 표시등이 계속 켜지거나, 연결이 남아 있다면 리소스가 해제되지 않은 것이다. 컴포넌트가 사라질 때 아래 작업을 수행해야 한다.

```tsx
useEffect(() => {
  return () => {
    localStreamRef.current?.getTracks().forEach((track) => track.stop());
    peerConnectionRef.current?.close();
    socketRef.current?.close();
  };
}, []);
```

- `track.stop()`: 카메라와 마이크 사용 종료
- `peerConnection.close()`: 상대방과의 WebRTC 연결 종료
- `socket.close()`: signaling용 WebSocket 연결 종료

## 화면 상태와 연결 객체를 구분하기

| 구분 | 예시 | React에서 관리 방식 |
| --- | --- | --- |
| 화면에 보여줄 상태 | 음소거 여부, 연결 상태, 참여자 목록 | `useState` |
| 화면과 직접 관계없는 연결 객체 | WebSocket, `RTCPeerConnection`, `MediaStream`, video DOM | `useRef` |
| 외부 시스템 연결·해제 | 카메라 권한 요청, 소켓 연결, 리소스 정리 | `useEffect` |

이 구분을 지키면 UI를 수정하더라도 WebRTC 연결 코드가 불필요하게 다시 생성되는 일을 줄일 수 있다.

## 프로젝트 적용 방향

우리 프로젝트의 토론방은 다음 역할로 나눌 수 있다.

```text
DebateRoomPage
  ├─ useWebRTC: 카메라·마이크, PeerConnection, ICE candidate 관리
  ├─ useSignaling: WebSocket 연결 및 offer·answer 메시지 처리
  ├─ LocalVideo: 내 영상 및 음소거·카메라 제어 UI
  ├─ RemoteVideo: 상대방 영상 출력
  └─ ParticipantPanel: 참여자 목록과 연결 상태 표시
```

처음에는 한 명의 상대와 연결하는 1:1 구조로 구현하고, 이후 여러 참여자가 있는 토론방으로 확장하는 것이 좋다. 여러 참여자를 지원할 때는 참여자마다 `RTCPeerConnection`을 만들거나, SFU 기반 구조를 검토해야 한다.

## 정리

React를 선택한 핵심 이유는 WebRTC 기능 자체가 React에서만 가능해서가 아니다. `useEffect`로 연결과 해제 시점을 관리하고, `useRef`로 WebRTC·WebSocket 같은 외부 객체를 유지하며, `useState`로 화면 상태를 분리할 수 있기 때문이다.

이 구조를 사용하면 토론방 입장부터 퇴장까지의 실시간 연결 흐름을 컴포넌트 생명주기에 맞춰 관리할 수 있다.
