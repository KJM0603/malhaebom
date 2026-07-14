# 7.13 Study - WebSocket 기초와 HTTP Upgrade

## 오늘 공부한 내용

WebSocket과 WebRTC를 직접 구현해보기 전에, 먼저 브라우저가 서버에 접속하는 기본 흐름과 WebSocket 연결이 어떻게 시작되는지 공부했다.

이번 실습 서버는 두 가지 역할을 한다.

1. HTTP 서버 역할
   - `public/index.html`, `public/style.css`, `public/app.js` 같은 정적 파일을 브라우저에 내려준다.
2. WebSocket 서버 역할
   - 브라우저와 실시간으로 메시지를 주고받기 위한 연결을 만든다.

## HTTP 정적 파일 서버 흐름

브라우저가 `http://localhost:3001`로 접속하면 서버는 먼저 일반 HTTP 요청을 받는다.

```js
const server = http.createServer((req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);
  const requestedPath = url.pathname === "/" ? "/index.html" : url.pathname;
  const filePath = path.normalize(path.join(PUBLIC_DIR, requestedPath));
});
```

여기서 `/` 요청은 `/index.html`로 바뀐다.

예를 들면 다음과 같다.

```text
/          -> public/index.html
/style.css -> public/style.css
/app.js    -> public/app.js
```

즉 HTTP 서버는 브라우저에서 실행될 화면과 JavaScript 파일을 내려주는 역할을 한다.

## public 파일의 역할

WebSocket 자체가 `public` 파일을 사용하는 것은 아니다.

정확한 흐름은 다음과 같다.

```text
1. 브라우저가 HTTP로 접속한다.
2. 서버가 public/index.html, style.css, app.js를 내려준다.
3. 브라우저에서 app.js가 실행된다.
4. app.js 안에서 new WebSocket(...)이 실행된다.
5. 그때 WebSocket 연결이 시작된다.
```

즉 `public/app.js`는 WebSocket 연결을 시작하는 클라이언트 코드가 들어있는 파일이다.

## HTTP 연결과 WebSocket 연결의 차이

HTTP는 기본적으로 요청과 응답이 한 쌍이다.

```text
클라이언트 요청 -> 서버 응답 -> 종료
```

반면 WebSocket은 처음 연결이 열리면 계속 유지된다.

```text
브라우저 <-> 서버
브라우저 <-> 서버
브라우저 <-> 서버
```

그래서 채팅, 알림, 실시간 게임처럼 서버와 클라이언트가 계속 메시지를 주고받아야 하는 상황에 WebSocket이 잘 맞는다.

## WebSocket은 HTTP Upgrade로 시작된다

브라우저에서 다음 코드가 실행되면:

```js
const ws = new WebSocket("ws://localhost:3001");
```

브라우저는 처음부터 WebSocket 프레임을 보내는 것이 아니라 HTTP 요청을 먼저 보낸다.

```http
GET / HTTP/1.1
Host: localhost:3001
Upgrade: websocket
Connection: Upgrade
Sec-WebSocket-Key: 랜덤값
Sec-WebSocket-Version: 13
```

서버에서는 이 요청이 `server.on("upgrade", ...)` 이벤트로 들어온다.

```js
server.on("upgrade", (req, socket) => {
  // WebSocket handshake 처리
});
```

## Sec-WebSocket-Key

`Sec-WebSocket-Key`는 브라우저가 WebSocket 연결을 시작할 때 자동으로 만들어서 서버에 보내는 값이다.

서버는 이 값을 그대로 돌려주는 것이 아니라, WebSocket 표준에서 정한 magic string을 붙이고 SHA-1 해시 후 base64로 변환해야 한다.

```js
const accept = crypto
  .createHash("sha1")
  .update(`${req.headers["sec-websocket-key"]}258EAFA5-E914-47DA-95CA-C5AB0DC85B11`)
  .digest("base64");
```

이렇게 만든 값이 `Sec-WebSocket-Accept`이다.

## 101 Switching Protocols 응답

서버는 브라우저에게 다음과 같은 응답을 보내야 한다.

```js
socket.write([
  "HTTP/1.1 101 Switching Protocols",
  "Upgrade: websocket",
  "Connection: Upgrade",
  `Sec-WebSocket-Accept: ${accept}`,
  "",
  ""
].join("\r\n"));
```

`101 Switching Protocols`는 현재 HTTP 연결을 WebSocket 프로토콜로 바꾸겠다는 의미다.

마지막의 빈 문자열 두 개는 HTTP 헤더가 끝났다는 빈 줄을 만들기 위해 필요하다.

## 정리

오늘 이해한 전체 흐름은 다음과 같다.

```text
브라우저가 HTTP로 접속
-> 서버가 public 파일 제공
-> app.js 실행
-> app.js에서 WebSocket 연결 요청
-> 브라우저가 HTTP Upgrade 요청 전송
-> 서버가 Sec-WebSocket-Accept 계산
-> 서버가 101 Switching Protocols 응답
-> HTTP 연결이 WebSocket 연결로 전환
```

오늘은 WebSocket의 문을 여는 단계, 즉 handshake 과정을 중심으로 공부했다.
