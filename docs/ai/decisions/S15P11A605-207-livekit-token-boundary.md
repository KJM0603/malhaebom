# LiveKit 자동 room 생성과 Backend 토큰 경계

## 상태

제안

## 결정 내용

개발용 화상토론 SFU로 로컬 Docker Compose의 LiveKit Server를 사용한다. Backend는 LiveKit Server SDK의 `AccessToken`으로 토론방 ID와 사용자별 join JWT를 서명하고, LiveKit RoomService의 명시적인 `createRoom`·`deleteRoom` API는 호출하지 않는다.

유효한 join token을 가진 첫 참가자가 접속하면 LiveKit이 `malhaebom-debate-{debateRoomId}` room을 자동 생성한다. API Key와 Secret은 Backend 환경변수로만 주입하며 브라우저에 전달하지 않는다.

현재 결정의 구현 범위는 내부 `LiveKitTokenService`, 설정, Compose의 LiveKit 서비스, 더미 인증 기반 개발용 `POST /api/dev/livekit/token`, `/dev/livekit` 테스트 페이지와 관련 테스트다. 실제 토론방 REST API, 토론방 권한 검증, 기존 토론 화면 통합, 토론 상태·room 영속화는 후속 작업이다.

## 선택 이유

- 첫 접속 시 자동 생성되는 LiveKit room 특성을 활용해 별도 room 생성 API와 DB 상태 변경을 줄인다.
- LiveKit 권한을 Backend에서 서명하므로 참여자와 관전자의 publish 권한을 분리할 수 있다.
- LiveKit API Secret이 브라우저와 저장소에 노출되지 않는다.

## 한계와 후속 논의

- 개발용 Controller와 Frontend 테스트 페이지로 로컬 브라우저 접속을 검증할 수 있지만, 이 API는 `DUMMY_AUTH_ENABLED=true`에서만 노출되며 운영 인증·토론방 권한 검증에는 사용하지 않는다.
- 로컬 Docker 개발은 `LIVEKIT_NODE_IP`로 WebRTC 후보 주소를 지정하고 고정 WebRTC 포트를 사용한다. 외부 인터넷, HTTPS, TURN은 별도 인프라 작업이 필요하다.
- 팀 승인 후 상태를 `확정`으로 변경한다.
