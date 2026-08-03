# Debate Room State WebSocket Test

기존 `frontend/` 코드를 수정하지 않고 Backend의 토론방 상태 WebSocket을 검증하기 위한 독립 테스트 페이지입니다.

## 실행

저장소 루트에서 다음 명령을 실행합니다.

```powershell
cd tools/debate-room-state-test
python server.py
```

브라우저에서 다음 주소를 엽니다.

```text
http://localhost:5174
```

Backend는 기본적으로 `http://localhost:8080`에서 실행 중이어야 합니다. 다른 주소를
사용한다면 다음처럼 실행합니다.

```powershell
$env:DEBATE_BACKEND_URL = "http://localhost:8081"
python server.py
```

## 테스트 방법

1. 교사 권한이 있는 `X-Dummy-User-Id`를 입력합니다. 현재 그룹 생성 API는 교사만 허용합니다.
2. `그룹 생성 후 ID 적용`을 눌러 그룹을 생성합니다.
3. `토론방 생성 후 ID 적용`을 눌러 DB와 Redis 세션을 함께 생성합니다.
4. `WebSocket 연결`을 누릅니다.
5. 다른 브라우저 탭을 열어 같은 토론방 ID와 다른 사용자 ID로 연결합니다.
6. 한 탭에서 참여, 역할 선택, 준비 완료를 실행합니다.
7. 다른 탭의 이벤트 로그와 최근 상태가 갱신되는지 확인합니다.

기존 토론방을 테스트하려면 생성된 `debateRoomId`를 직접 입력할 수 있습니다. 단, DB에
방만 있고 Redis 세션이 없으면 상태 조회가 `DEBATE_ROOM_SESSION_NOT_FOUND`로 실패합니다.

현재 Backend의 상태 topic은 다음입니다.

```text
/topic/debate-rooms/{debateRoomId}/state
```

그룹 생성 API는 `POST /api/groups`에 `groupName`, `groupDescription`을 전송합니다.
방 생성 payload는 `roomName`, `debateTopic`, `debateType`, `groupId`,
`participantCount`, `steps`, `prepBetweenEnabled`, `prepBetweenSeconds`,
`prepFinalEnabled`, `prepFinalSeconds` 형식으로 전송합니다. 수신한 STOMP 프레임은
페이지의 `수신 STOMP 메시지` 영역에서 원문과 파싱 결과를 함께 확인할 수 있습니다.

CDN에서 SockJS와 `@stomp/stompjs`를 로드하므로 테스트 브라우저의 외부 네트워크 연결이
필요합니다. 로컬 프록시는 REST 호출만 전달하고, WebSocket은 입력한 Backend URL의
`/ws`에 직접 연결합니다.

단일 발언자 테스트에서는 토론 진행 중 `다음 단계` 버튼을 누르면
`POST /api/debate-rooms/{debateRoomId}/advance`가 호출됩니다. 현재 발언자가 아닌 사용자에게는
`DEBATE_NOT_CURRENT_SPEAKER`, 동일 단계에 여러 발언자가 있으면
`DEBATE_EARLY_ADVANCE_NOT_ALLOWED`가 반환됩니다.

## 로컬 OAuth stub

`kakao-stub.mjs`는 외부 카카오 호출 없이 Bearer 인증 흐름을 검증하기 위한 테스트 전용 서버입니다.

```powershell
node tools/debate-room-state-test/kakao-stub.mjs
```

기본 포트는 `18081`이며 `GET /health`로 상태를 확인할 수 있습니다. authorization code
`teacher`, `student`, `student2`를 지원합니다. `teacher`와 `student`는 각각 개발 seed
교사·학생에 대응하고, `student2`는 첫 로그인 때 로컬 DB에 세 번째 학생 사용자로 생성됩니다.
Backend에는
`KAKAO_TOKEN_URI=http://host.docker.internal:18081/oauth/token`과
`KAKAO_USER_INFO_URI=http://host.docker.internal:18081/v2/user/me`를 설정합니다.
실제 인증정보를 이 파일에 추가하거나 운영 환경에서 사용하지 않습니다.

실제 Frontend 대기방을 세 개의 세션으로 테스트하려면 Backend를 JWT 모드로 실행해야 합니다.
루트 `.env`에 다음 값을 설정하고 Compose를 재시작합니다.

```text
DUMMY_AUTH_ENABLED=false
DUMMY_AUTH_SEED_DATA=true
KAKAO_CLIENT_ID=local-integration-test
KAKAO_TOKEN_URI=http://host.docker.internal:18081/oauth/token
KAKAO_USER_INFO_URI=http://host.docker.internal:18081/v2/user/me
JWT_SECRET=change-this-local-development-secret-at-least-32-bytes
```

세 개의 브라우저 프로필에서 다음 URL을 각각 한 번씩 엽니다. 같은 프로필을 재사용하면
`localStorage`의 로그인 토큰이 덮어써집니다.

```text
http://localhost:5173/oauth/kakao/callback?code=teacher
http://localhost:5173/oauth/kakao/callback?code=student
http://localhost:5173/oauth/kakao/callback?code=student2
```

`teacher` 계정으로 그룹과 토론방을 만들고, `student`와 `student2` 계정을 같은 그룹에
가입시킨 뒤 대기방에서 두 학생을 참여자로 배치합니다. 마지막으로 `teacher` 계정을
`관전하기`로 전환한 상태에서 `토론 시작`을 눌러 방장 관전자 시작 시나리오를 검증합니다.
