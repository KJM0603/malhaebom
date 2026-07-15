# WebRTC 전반 정리

> 작성 기준: 2026-07-15
>
> 대상: WebRTC를 처음 접하는 개발자와 실시간 토론 서비스를 설계하는 팀
>
> 목적: WebRTC의 개념부터 연결 과정, 서버 구성, 보안, 다자간 확장, 운영 시 주의점까지 한 문서에서 이해한다.

---

## 문서 구성

- [기본 개념과 브라우저 API](#1-한눈에-보는-결론): 1~4장
- [연결 협상과 전송 원리](#5-webrtc-연결-과정): 5~8장
- [품질, 다자간 구조, 보안](#9-코덱과-실시간-품질): 9~12장
- [구현 예시와 토론 서비스 적용](#13-최소-구현-예시): 13~14장
- [운영, 문제 해결, 요약·참고 자료](#15-운영-전-체크리스트): 15~20장

---

## 1. 한눈에 보는 결론

WebRTC(Web Real-Time Communication)는 브라우저와 앱이 음성, 영상, 화면, 임의의 데이터를 낮은 지연 시간으로 주고받게 하는 **웹 API와 통신 프로토콜의 묶음**이다.

WebRTC를 이해할 때 가장 중요한 사실은 다음과 같다.

- WebRTC는 음성·영상·데이터의 실시간 전송을 담당한다.
- 상대를 찾고 방에 입장시키는 **시그널링(signaling)** 방식은 WebRTC 표준에 포함되지 않는다.
- WebRTC의 원격 종단은 다른 브라우저나 미디어 서버가 될 수 있으며, 1:1 P2P에서도 항상 직접 연결되는 것은 아니다.
- 기본 ICE 정책에서는 직접 후보를 선호하지만, 직접 경로가 성립하지 않거나 정책상 relay만 허용하면 TURN 후보가 선택된다.
- 여러 명이 참여하는 서비스는 보통 Mesh보다 SFU를 사용한다.
- 미디어는 SRTP/SRTCP로, DataChannel 데이터는 SCTP-over-DTLS로 암호화·보호된다.
- 운영 서비스에는 인증·시그널링·TURN·모니터링이 흔히 필요하고, 다자간·녹화 요구가 있으면 미디어 서버를 추가한다.

가장 단순한 형태는 다음과 같다.

~~~text
연결 준비
브라우저 A ←→ 시그널링 서버 ←→ 브라우저 B

연결 후 미디어 전송
브라우저 A ←──────────────→ 브라우저 B
              직접 연결

TURN relay 후보 선택 시
브라우저 A ←→ TURN 서버 ←→ 브라우저 B
~~~

> 핵심: WebRTC는 “서버가 필요 없는 기술”이 아니다. ICE로 사용 가능한 통신 경로를 찾고, 애플리케이션 제어 경로와 실시간 미디어 경로를 분리할 수 있게 하는 기술이다.

---

## 2. WebRTC란 무엇인가

### 2.1 제공하는 기능

WebRTC로 다음 기능을 구현할 수 있다.

- 음성 통화와 영상 통화
- 화상 회의와 온라인 수업
- 화면 공유
- 실시간 토론과 상담
- 원격 제어용 저지연 이벤트 전송
- P2P 파일 전송
- 게임 상태, 커서 위치, 센서 값과 같은 임의 데이터 전송

브라우저에서는 플러그인을 별도로 설치하지 않고 JavaScript API로 카메라와 마이크를 다루고, 상대와 실시간 연결을 만들 수 있다. 네이티브 모바일 앱과 서버도 WebRTC 구현체를 이용해 브라우저와 통신할 수 있다.

### 2.2 WebRTC가 하나의 프로토콜은 아닌 이유

WebRTC라는 이름 아래에는 역할이 다른 여러 기술이 함께 사용된다.

| 역할 | 대표 기술 |
|---|---|
| 카메라·마이크 캡처 | Media Capture and Streams API |
| 연결과 미디어 제어 | <code>RTCPeerConnection</code> |
| 기능 협상 | SDP Offer/Answer |
| 네트워크 경로 탐색 | ICE, STUN, TURN |
| 음성·영상 전송 | RTP, RTCP, SRTP, SRTCP |
| 암호화 키 협상 | DTLS-SRTP |
| 임의 데이터 전송 | <code>RTCDataChannel</code>, SCTP, DTLS |
| 연결 정보 교환 | 애플리케이션이 정하는 HTTP, WebSocket 등 |

따라서 WebRTC를 도입한다는 것은 단일 라이브러리를 추가하는 것보다 **실시간 통신 시스템 전체를 설계하는 일**에 가깝다.

### 2.3 WebRTC가 직접 제공하지 않는 것

다음 기능은 서비스가 별도로 구현해야 한다.

- 회원 인증과 권한 관리
- 방 생성, 입장, 퇴장
- 참가자 목록과 역할 관리
- Offer, Answer, ICE candidate 전달
- 통화 초대와 수락·거절
- 서버 녹화와 다시 보기
- 채팅 기록과 메시지 영속화
- 신고, 차단, 감사 로그
- 다자간 미디어 라우팅 정책
- 장애 모니터링과 품질 분석

---

## 3. 전체 구성 요소

### 3.1 기본 아키텍처

~~~mermaid
flowchart LR
    A[참가자 A 브라우저]
    B[참가자 B 브라우저]
    S[인증·방·시그널링 서버]
    I[STUN 서버]
    T[TURN 서버]

    A <-->|HTTPS 또는 WSS| S
    B <-->|HTTPS 또는 WSS| S
    A -.->|외부 주소 탐색| I
    B -.->|외부 주소 탐색| I
    A <-->|P2P 세션: 암호화된 미디어·데이터| B
    A <-->|ICE가 relay 후보 선택 시| T
    T <-->|패킷 중계| B
~~~

다자간 회의에서는 각 브라우저가 다른 브라우저 대신 SFU 같은 미디어 서버를 원격 WebRTC 종단으로 삼는 경우가 많다.

### 3.2 서버별 역할

| 구성 요소 | 하는 일 | 미디어를 계속 처리하는가 |
|---|---|---|
| 애플리케이션 서버 | 인증, 방, 참가자, 권한, 기록 관리 | 보통 아니오 |
| 시그널링 서버 | SDP와 ICE candidate 전달 | 아니오 |
| STUN 서버 | 클라이언트가 외부 매핑 주소를 발견하도록 Binding 요청에 응답 | 아니오 |
| TURN 서버 | ICE가 relay 후보를 선택할 때 패킷을 그대로 중계 | 예 |
| SFU | 참가자별 미디어 스트림을 선택해 다른 참가자에게 전달 | 예 |
| 믹싱 MCU | 여러 미디어를 디코딩·합성·재인코딩하여 전달 | 예 |

STUN, TURN, SFU는 서로 대체 관계가 아니다.

- STUN은 주소 발견과 ICE 연결·consent 검사에 쓰인다.
- TURN은 두 끝점 사이의 패킷을 중계한다.
- SFU는 참가자와 RTP 스트림·품질 레이어의 매핑을 바탕으로 적절한 미디어를 선택해 전달한다.

---

## 4. 브라우저의 핵심 API

### 4.1 MediaDevices

<code>navigator.mediaDevices</code>는 입력 장치를 찾고 미디어를 캡처하는 진입점이다.

| API | 역할 |
|---|---|
| <code>getUserMedia()</code> | 카메라와 마이크 캡처 |
| <code>getDisplayMedia()</code> | 화면, 창, 브라우저 탭 캡처 |
| <code>enumerateDevices()</code> | 사용 가능한 장치 목록 확인 |
| <code>devicechange</code> | 장치 연결·해제 변화 감지 |

예를 들어 다음 코드는 마이크와 카메라 사용 권한을 요청한다. <code>await</code>를 사용하므로 ES module, async 함수 또는 이를 지원하는 개발자 도구 콘솔에서 실행한다.

~~~javascript
const localStream = await navigator.mediaDevices.getUserMedia({
  audio: {
    echoCancellation: true,
    noiseSuppression: true,
  },
  video: {
    width: { ideal: 1280 },
    height: { ideal: 720 },
  },
});
~~~

<code>ideal</code>은 선호 조건이고, <code>exact</code>, <code>min</code>, <code>max</code>와 같은 필수 조건을 지나치게 강하게 지정하면 적합한 장치를 찾지 못해 <code>OverconstrainedError</code>가 발생할 수 있다.

### 4.2 MediaStream과 MediaStreamTrack

<code>MediaStream</code>은 여러 트랙을 묶는 컨테이너이고, <code>MediaStreamTrack</code>은 하나의 음성 또는 영상 흐름이다.

~~~text
MediaStream
├─ audio track
└─ video track
~~~

트랙 단위로 다음 작업을 할 수 있다.

- 마이크 음소거: <code>audioTrack.enabled = false</code>
- 카메라 끄기: <code>videoTrack.enabled = false</code>
- 캡처 완전 종료: <code>track.stop()</code>
- 장치 교체: <code>RTCRtpSender.replaceTrack()</code>
- 현재 설정 확인: <code>track.getSettings()</code>

<code>enabled = false</code>는 트랙 객체를 유지하면서 빈 오디오 샘플 또는 검은 영상 프레임을 생성하게 한다. 실제 네트워크 패킷 빈도는 DTX 같은 최적화에 따라 달라질 수 있다. <code>stop()</code>은 해당 트랙을 종료하며, 같은 장치를 쓰는 clone 등 다른 트랙이 없다면 장치 사용도 끝날 수 있다. 종료한 트랙은 다시 살릴 수 없으므로 새로 캡처해야 한다.

### 4.3 RTCPeerConnection

<code>RTCPeerConnection</code>은 WebRTC 연결의 중심 객체이다.

주요 역할은 다음과 같다.

- 로컬 트랙 송신과 원격 트랙 수신
- SDP Offer/Answer 생성과 적용
- ICE candidate 수집과 연결 검사
- DTLS와 SRTP 설정
- 네트워크 상태에 맞춘 혼잡 제어
- 연결 상태와 통계 제공

### 4.4 RTCRtpSender, RTCRtpReceiver, RTCRtpTransceiver

- <code>RTCRtpSender</code>: 로컬 트랙을 상대에게 보낸다.
- <code>RTCRtpReceiver</code>: 상대의 트랙을 받는다.
- <code>RTCRtpTransceiver</code>: sender와 receiver를 한 쌍으로 관리하며 송수신 방향을 나타낸다.

트랜시버의 방향은 <code>sendrecv</code>, <code>sendonly</code>, <code>recvonly</code>, <code>inactive</code> 중 하나가 될 수 있다. SFU 연결이나 “듣기만 하는 참가자”처럼 송수신 방향이 다른 구조에서 중요하다.

### 4.5 RTCDataChannel

<code>RTCDataChannel</code>은 문자열이나 바이너리 데이터를 낮은 지연으로 전송한다.

활용 예시는 다음과 같다.

- 손들기, 이모지 반응
- 게임 상태와 좌표
- 화이트보드의 임시 그리기 데이터
- 파일 조각
- P2P 채팅

기본값은 **순서 보장 + 신뢰성 있는 전송**이다. 지연이 더 중요한 데이터는 순서를 없애거나 재전송을 제한할 수 있다.

~~~javascript
const reactionChannel = peerConnection.createDataChannel("reactions", {
  ordered: false,
  maxRetransmits: 0,
});
~~~

큰 데이터를 보낼 때는 연결 후 <code>peerConnection.sctp?.maxMessageSize</code>로 허용 크기를 확인하고 메시지를 나누어야 한다. 또한 <code>bufferedAmountLowThreshold</code>, <code>bufferedAmount</code>, <code>bufferedamountlow</code> 이벤트를 이용해 송신 버퍼가 무한히 쌓이지 않게 한다. DataChannel이 데이터베이스 저장, 서버 권한 검증, 대규모 파일 배포를 자동으로 해결해 주는 것은 아니다.

### 4.6 getStats

<code>RTCPeerConnection.getStats()</code>는 실시간 품질과 경로를 분석하는 핵심 API이다.

주로 확인하는 값은 다음과 같다.

- 송수신 비트레이트
- 패킷 손실률
- 왕복 지연 시간(RTT)
- 지터
- 프레임 속도와 해상도
- 버린 프레임과 정지 시간
- 사용 중인 코덱
- 선택된 ICE candidate pair
- 직접 연결인지 TURN relay 연결인지

한 번의 값보다 일정 시간 동안의 변화량과 추세를 보는 것이 중요하다.

---

## 5. WebRTC 연결 과정

### 5.1 전체 순서

두 브라우저가 연결되는 일반적인 순서는 다음과 같다.

1. 사용자가 로그인하고 같은 방에 입장한다.
2. 브라우저가 카메라와 마이크 권한을 받고 로컬 트랙을 만든다.
3. <code>RTCPeerConnection</code>을 생성하고 STUN·TURN 정보를 설정한다.
4. 로컬 트랙을 PeerConnection에 추가한다.
5. 발신자가 SDP Offer를 생성해 로컬 설명으로 적용하면 ICE candidate 수집이 시작된다.
6. Offer와 발견되는 candidate를 시그널링 서버를 통해 상대에게 전달한다.
7. 수신자가 Offer를 원격 설명으로 적용하고, SDP Answer를 만들어 로컬 설명으로 적용한다.
8. 수신자도 Answer와 발견되는 candidate를 발신자에게 전달한다.
9. SDP 교환과 candidate 수집·전달은 겹쳐 진행되며, candidate pair가 준비되는 대로 연결 검사를 시작한다.
10. ICE controlling agent가 성공한 candidate pair를 최종 지명(nomination)한다.
11. 선택된 경로에서 DTLS 핸드셰이크와 암호화 키 설정이 이루어진다.
12. 음성·영상·데이터 전송이 시작되고, 이후에도 상대의 수신 동의(consent)를 주기적으로 확인한다.

### 5.2 시퀀스 다이어그램

~~~mermaid
sequenceDiagram
    participant A as 브라우저 A
    participant S as 시그널링 서버
    participant I as STUN·TURN
    participant B as 브라우저 B

    A->>S: 방 입장
    B->>S: 방 입장
    A->>A: getUserMedia, PeerConnection 생성
    B->>B: getUserMedia, PeerConnection 생성
    A->>A: Offer 생성·setLocalDescription
    A->>S: SDP Offer
    S->>B: SDP Offer 전달
    A->>I: STUN 조회·TURN 할당
    A->>S: Trickle ICE candidate
    S->>B: ICE candidate 전달
    B->>B: setRemoteDescription·Answer 생성
    B->>B: setLocalDescription
    B->>S: SDP Answer
    S->>A: SDP Answer 전달
    B->>I: STUN 조회·TURN 할당
    B->>S: Trickle ICE candidate
    S->>A: ICE candidate 전달
    Note over A,B: SDP 교환과 후보 수집·검사는 서로 겹쳐 진행될 수 있음
    A->>B: ICE 연결 검사 요청
    B->>A: ICE 연결 검사 응답
    A->>B: DTLS 핸드셰이크 메시지
    B->>A: DTLS 핸드셰이크 메시지
    A->>B: 암호화된 미디어·데이터
    B->>A: 암호화된 미디어·데이터
~~~

P2P 세션의 ICE 경로는 직접 또는 TURN relay일 수 있다. SFU 구조에서는 각 브라우저가 다른 브라우저가 아니라 SFU와 별도의 WebRTC 세션과 ICE 경로를 만든다.

### 5.3 연결 상태는 하나가 아니다

디버깅할 때 다음 상태를 구분해야 한다.

| 상태 | 확인 대상 |
|---|---|
| <code>signalingState</code> | Offer/Answer 협상 단계가 정상인지 |
| <code>iceGatheringState</code> | 로컬 ICE candidate 수집이 끝났는지 |
| <code>iceConnectionState</code> | ICE 경로 검사와 연결 상태가 어떤지 |
| <code>connectionState</code> | ICE와 DTLS를 합친 전체 연결 상태가 어떤지 |

<code>disconnected</code>는 일시적인 네트워크 흔들림일 수 있지만, <code>failed</code>는 연결 복구나 ICE restart가 필요한 상태일 가능성이 크다.

---

## 6. Signaling과 SDP

### 6.1 Signaling

시그널링은 연결 수립 전과 연결 수명 동안 두 참가자가 다음 정보를 교환하는 과정이다.

- 방과 참가자 정보
- SDP Offer
- SDP Answer
- ICE candidate
- 재협상과 종료 이벤트

WebRTC 표준은 시그널링 전송 방식을 정하지 않는다. 서비스는 다음 중 적절한 방법을 선택할 수 있다.

- WebSocket 또는 Socket.IO
- HTTP 요청과 폴링
- Server-Sent Events와 HTTP 조합
- 메시지 브로커
- 이미 연결된 DataChannel을 이용한 후속 협상 보조

실시간 방 상태와 candidate를 양방향으로 전달해야 하므로 WebSocket 계열이 흔히 사용된다.

### 6.2 SDP

SDP(Session Description Protocol)는 “어떤 방식으로 통신할 수 있는가”를 설명하는 텍스트이다. 미디어 자체가 들어 있는 것은 아니다.

SDP에는 보통 다음 정보가 포함된다.

- 음성·영상·데이터 섹션
- 지원 코덱과 payload type
- 송수신 방향
- ICE 자격 정보
- DTLS 인증서 fingerprint
- 미디어 식별자
- RTP 헤더 확장과 피드백 기능

애플리케이션이 SDP 문자열을 직접 수정하는 방식은 브라우저 간 호환성을 깨뜨리기 쉽다. 코덱 우선순위에는 <code>RTCRtpTransceiver.setCodecPreferences()</code>, 현재 송신 인코딩 조절에는 <code>RTCRtpSender.setParameters()</code>처럼 목적에 맞는 표준 API를 우선 사용한다.

### 6.3 Offer, Answer와 재협상

- Offer: 한쪽이 가능한 연결 조건을 제안한다.
- Answer: 상대가 공통으로 사용할 수 있는 조건을 응답한다.
- 재협상: 트랙 추가, 화면 공유, 송수신 방향 변경 등으로 새 협상이 필요한 과정이다.

양쪽이 동시에 Offer를 만들면 충돌(glare)이 발생할 수 있다. 실제 구현에서는 한쪽을 polite peer, 다른 쪽을 impolite peer로 정해 충돌을 처리하는 **Perfect Negotiation 패턴**을 사용하는 것이 안전하다.

### 6.4 시그널링 서버의 보안 책임

시그널링 서버는 단순 전달 서버처럼 보여도 연결 상대를 결정하므로 보안상 중요하다.

- 로그인한 사용자의 방 입장 권한을 확인한다.
- 메시지의 방 ID와 발신자 ID를 서버 기준으로 검증한다.
- 클라이언트가 보낸 사용자 ID를 그대로 신뢰하지 않는다.
- SDP와 candidate의 크기, 형식, 전송 빈도를 제한한다.
- 퇴장한 사용자의 시그널링을 거부한다.
- WSS를 사용하고 세션 탈취와 재전송 공격을 방어한다.

SDP에는 상대 DTLS 인증서의 fingerprint와 ICE 자격 정보가 들어 있다. 공격자가 이를 바꾸지 못하도록 WSS뿐 아니라 사용자 인증, 방 권한, 메시지 무결성, 기대한 상대와의 바인딩을 함께 보장해야 한다.

---

## 7. ICE, STUN, TURN과 NAT 통과

### 7.1 직접 연결이 어려운 이유

대부분의 사용자는 공유기, 사설 IP, 회사·학교 방화벽 뒤에 있다.

~~~text
노트북의 사설 주소: 192.168.x.x
        ↓ NAT
인터넷에서 보이는 공인 주소: 공유기가 만든 주소와 포트
~~~

상대는 사설 주소만으로 브라우저에 접근할 수 없다. 네트워크에 따라 UDP가 차단되거나 NAT 매핑 규칙이 엄격해 직접 연결 자체가 불가능할 수도 있다.

### 7.2 ICE

ICE(Interactive Connectivity Establishment)는 가능한 네트워크 주소 후보를 모아 양쪽 후보를 조합하고, 실제로 패킷이 오가는 경로를 검사해 최종 경로를 선택하는 절차이다.

대표 candidate 유형은 다음과 같다.

| 유형 | 의미 |
|---|---|
| host | 로컬 인터페이스에서 얻은 후보. 브라우저가 사설 IP를 mDNS 이름 등으로 가릴 수 있음 |
| srflx | 보통 STUN 조회로 얻는 server-reflexive 외부 매핑 후보. TURN 응답에서도 얻을 수 있음 |
| prflx | 연결 검사 중 새로 발견한 peer-reflexive 후보 |
| relay | TURN 서버가 할당한 중계 주소 후보 |

기본 ICE 우선순위는 대체로 직접 후보를 relay 후보보다 선호하지만, 후보 수집과 검사는 겹쳐 진행될 수 있다. 양쪽 ICE agent 중 controlling agent가 성공한 후보쌍을 지명하며, 최종 선택은 우선순위, 검사 결과, <code>iceTransportPolicy</code> 같은 애플리케이션 정책에 따른다. 연결 후에도 STUN 기반 consent 검사를 통해 상대가 계속 패킷 수신을 허용하는지 확인한다.

### 7.3 STUN

STUN(Session Traversal Utilities for NAT)은 외부에서 보이는 IP·포트 매핑을 알아내고, ICE 연결성 검사와 연결 후 consent 확인을 수행하는 데 사용된다.

> STUN은 주소 탐색과 연결 검사를 돕지만 음성·영상을 relay하지 않는다.

STUN만 설정한 개발 환경에서는 같은 네트워크에서 잘 되다가 학교, 회사, VPN, 이동통신망에서 연결에 실패할 수 있다.

### 7.4 TURN

TURN(Traversal Using Relays around NAT)은 직접 경로가 성립하지 않거나 정책상 relay만 허용할 때 선택할 수 있는 relay candidate를 제공하고 양쪽 패킷을 중계한다.

~~~text
Peer A → TURN relay → Peer B
Peer B → TURN relay → Peer A
~~~

TURN을 사용하면 연결 성공률이 높아지지만 다음 비용이 발생한다.

- 모든 중계 트래픽만큼 서버 대역폭이 필요하다.
- 서버 위치에 따라 지연 시간이 늘어난다.
- 인증 정보 발급과 만료 관리가 필요하다.
- UDP, TCP, TLS와 포트 정책을 운영해야 한다.

TURN은 암호화된 SRTP나 DTLS 패킷을 전달할 뿐 내용을 복호화할 필요는 없지만, 통신 상대 IP, 시간, 트래픽 양과 같은 메타데이터는 관찰할 수 있다.

운영 서비스에서는 TURN을 예외 기능으로 보지 말고 **필수 장애 대응 경로**로 준비하는 것이 좋다. 학교나 기업 네트워크처럼 UDP가 제한되는 환경을 고려하면 TURN/TLS의 TCP 443 대체 경로도 검토해야 한다.

### 7.5 Trickle ICE

모든 candidate 수집이 끝날 때까지 기다리지 않고, 하나가 발견될 때마다 상대에게 전달하는 방식을 Trickle ICE라고 한다. 연결 검사를 더 일찍 시작할 수 있어 통화 시작 시간을 줄인다. 완전한 구현에서는 candidate 수집 종료와 ICE generation을 식별해, ICE restart 이전 세대의 늦게 도착한 candidate를 버린다.

### 7.6 네트워크 변경과 ICE restart

노트북이 Wi-Fi를 바꾸거나 모바일 기기가 Wi-Fi에서 LTE·5G로 전환하면 기존 candidate가 더 이상 유효하지 않을 수 있다. 이때 새 Offer에서 ICE restart를 요청해 경로를 다시 탐색할 수 있다.

연결이 잠깐 <code>disconnected</code>가 되었다고 즉시 통화를 종료하지 말고, 짧은 복구 유예 시간과 <code>restartIce()</code> 전략을 둔다.

---

## 8. 실제 데이터는 어떻게 전송되는가

### 8.1 미디어 전송 계층

~~~text
음성·영상 코덱
      ↓
RTP + RTCP
      ↓
SRTP + SRTCP
      ↓
ICE가 선택한 UDP·TCP 경로
~~~

- RTP: sequence number, 미디어 clock 기준 timestamp, payload type, SSRC를 붙여 음성·영상 패킷을 전달한다.
- RTCP: 송수신 보고, 손실, 지터, 타이밍과 피드백을 제공해 RTT 계산과 품질 제어를 돕는다.
- SRTP/SRTCP: RTP와 RTCP를 암호화하고 무결성을 보호한다.
- DTLS-SRTP: DTLS 핸드셰이크를 이용해 SRTP 키를 합의한다.

SRTP 미디어가 DTLS 안에 그대로 들어가는 것은 아니다. DTLS로 키를 합의한 뒤 SRTP가 미디어를 별도로 보호한다.

### 8.2 DataChannel 전송 계층

~~~text
애플리케이션 데이터
        ↓
SCTP
        ↓
DTLS
        ↓
ICE가 선택한 경로
~~~

SCTP는 하나의 연결 안에 여러 스트림을 만들고, 채널별로 순서와 재전송 정책을 다르게 적용할 수 있게 한다. 모든 DataChannel 데이터는 DTLS로 보호된다.

### 8.3 BUNDLE과 다중화

현대 WebRTC는 RTP와 RTCP를 같은 포트에 다중화하고, BUNDLE을 통해 여러 SDP 미디어 섹션이 하나의 ICE/DTLS transport를 공유하는 구성을 일반적으로 사용한다. 이 때문에 STUN, DTLS, SRTP/SRTCP, SCTP 패킷이 같은 포트 쌍으로 오더라도 패킷 형식에 따라 구분할 수 있다.

이 절의 계층 그림은 논리적인 역할을 보여 주기 위한 것이며, 각 요소가 항상 별도 소켓이나 포트를 사용한다는 뜻은 아니다.

### 8.4 시그널링과 미디어 경로의 분리

~~~text
시그널링: HTTPS·WSS → 애플리케이션 서버
미디어:   SRTP/SRTCP → 원격 WebRTC 종단까지 직접 또는 TURN relay
데이터:   SCTP/DTLS  → 같은 ICE 경로
~~~

SFU 구조에서는 브라우저가 SFU를 원격 WebRTC 종단으로 삼는다. SFU가 DataChannel 메시지까지 종단하거나 참가자 사이에 전달하는 기능은 제품별로 다르다. WebSocket 연결이 정상이라고 WebRTC 경로도 정상이라는 뜻은 아니므로 두 경로의 상태와 로그를 따로 관찰해야 한다.

---

## 9. 코덱과 실시간 품질

### 9.1 코덱

코덱은 원본 음성과 영상을 네트워크로 보낼 수 있게 압축하고 복원한다.

- 음성: WebRTC 상호 운용을 위해 Opus와 PCMA·PCMU(G.711)를 필수 구현한다.
- 영상: 영상을 지원하는 WebRTC 브라우저는 VP8과 H.264 Constrained Baseline을 필수 구현한다.
- 환경에 따라 VP9, AV1과 같은 코덱도 사용할 수 있다.

표준상의 필수 구현 코덱과 실제 장치의 하드웨어 가속·브라우저 지원 범위는 다를 수 있다. 실행 시점에는 <code>RTCRtpSender.getCapabilities()</code>와 실제 협상 결과를 확인해야 한다.

### 9.2 실시간 통신의 우선순위

파일 다운로드는 늦더라도 모든 바이트를 받는 것이 중요하지만, 대화에서는 너무 늦게 도착한 음성 패킷의 가치가 낮다.

~~~text
일반 파일 전송: 완전성 우선
실시간 통화:    시간 안에 도착하는 것 우선
~~~

따라서 WebRTC는 네트워크 상황에 따라 비트레이트, 해상도, 프레임 속도를 조절하고 일부 손실을 감수해 대화 지연을 낮춘다.

### 9.3 품질을 유지하는 주요 기법

- 혼잡 제어와 전송 비트레이트 조절
- 지터 버퍼
- 손실 패킷 피드백(NACK)과 재전송 스트림(RTX)
- 디코더 갱신점·키 프레임 요청(PLI, FIR)
- 오류 복원(FEC)
- 오디오 에코 제거와 잡음 억제
- simulcast와 scalable video coding

애플리케이션이 이 동작을 모두 직접 구현하는 것은 아니며 브라우저와 미디어 서버가 많은 부분을 담당한다. 서비스는 적절한 캡처 조건, 레이어 정책, 우선순위와 관찰 지표를 제공해야 한다.

### 9.4 Simulcast와 SVC

- Simulcast: 송신자가 같은 영상을 여러 해상도·비트레이트로 동시에 인코딩한다.
- SVC(Scalable Video Coding): 하나의 코덱 비트스트림을 시간·공간·화질 레이어로 구성한다.

SFU는 수신자의 화면 크기와 네트워크 상태에 맞는 레이어를 선택해 전달할 수 있다. 다만 송신자의 인코딩 부하와 업로드 사용량, SFU 정책, 브라우저·코덱 호환성을 함께 검토해야 한다.

---

## 10. P2P, TURN, SFU, MCU 비교

### 10.1 Mesh P2P

모든 참가자가 서로 PeerConnection을 만드는 구조이다.

~~~text
A ↔ B
A ↔ C
B ↔ C
~~~

참가자 수가 <code>N</code>이면 연결 수는 최대 <code>N × (N - 1) ÷ 2</code>가 된다. 각 사용자의 업로드, 다운로드, 인코딩, 디코딩 부담이 참가자 수에 따라 빠르게 증가한다.

### 10.2 SFU

SFU(Selective Forwarding Unit)는 참가자가 보낸 RTP 스트림을 받아 필요한 수신자에게 선택적으로 전달한다.

~~~text
          ┌→ B
A → SFU ─┼→ C
          └→ D
~~~

IETF의 RTP 토폴로지 문서는 유사한 개념을 SFM(Selective Forwarding Middlebox)이라고 부르며, 업계에서는 SFU라는 이름을 널리 사용한다. 일반적으로 영상을 하나로 합치지 않으므로 믹싱 MCU보다 서버의 인코딩 부담이 낮고, 참가자별 스트림을 유지할 수 있다. 다자간 화상 회의에서 가장 흔한 구조이다.

### 10.3 MCU

MCU(Multipoint Control Unit)는 중앙에서 다자간 미디어를 제어하는 장치이다. 이 문서에서는 대표적인 형태인 **미디어 믹싱 MCU**, 즉 여러 참가자의 미디어를 디코딩하고 하나의 화면이나 음성으로 섞은 뒤 다시 인코딩하는 구조를 뜻한다.

~~~text
A ─┐
B ─┼→ MCU → 합쳐진 하나의 스트림
C ─┘
~~~

클라이언트 부담은 낮아질 수 있지만 서버의 CPU·GPU 비용과 처리 지연이 크고, 참가자별 원본 트랙 활용이 제한될 수 있다.

### 10.4 비교표

| 구조 | 장점 | 단점 | 적합한 상황 |
|---|---|---|---|
| 1:1 P2P | 단순하고 서버 미디어 비용이 낮음 | 선택 경로에 따라 TURN 대역폭이 필요 | 1:1 통화 |
| Mesh | 소규모에서 구현이 직관적 | 참가자 증가 시 클라이언트 부하 급증 | 아주 소규모의 실험 |
| TURN relay | 연결 성공률과 relay-only 정책 지원 | 대역폭 비용, 미디어 선택 기능 없음 | 직접 경로가 없거나 relay 정책을 쓸 때 |
| SFU | 다자간 확장, 참가자별 트랙 유지 | 서버 구축·운영 필요 | 수업, 회의, 토론 |
| MCU | 클라이언트가 받는 스트림 수를 줄일 수 있음 | 높은 서버 연산과 추가 지연 | 고정 합성 화면, 레거시 연동 |

> TURN 서버는 SFU의 저비용 대체품이 아니다. TURN은 연결 패킷을 중계할 뿐 참가자, 트랙, 해상도 레이어를 이해해 선택적으로 전달하지 않는다.

---

## 11. WebSocket과 WebRTC의 차이

| 항목 | WebSocket | WebRTC |
|---|---|---|
| 기본 연결 | 클라이언트 ↔ 서버 | Peer ↔ Peer 또는 Peer ↔ 미디어 서버 |
| 주요 목적 | 이벤트, 채팅, 방 상태, 알림 | 음성, 영상, 화면, 저지연 데이터 |
| 전송 특성 | TCP 기반의 신뢰성·순서 보장 메시지 | 미디어는 지연 우선, DataChannel은 신뢰성·순서 설정 가능 |
| 서버 역할 | 메시지를 계속 수신·처리 | P2P는 직접·TURN 경로, SFU 구조는 서버가 WebRTC 종단 |
| 브라우저 API | <code>WebSocket</code> | <code>RTCPeerConnection</code>, <code>RTCDataChannel</code> |
| 일반적인 사용 | 시그널링과 권위 있는 서비스 상태 | 실제 미디어와 실시간 P2P 데이터 |

두 기술은 경쟁 관계가 아니라 함께 쓰이는 경우가 많다.

~~~text
WebSocket
├─ 방 입장과 참가자 목록
├─ Offer, Answer, ICE candidate
├─ 서버 기준 타이머와 발언 순서
└─ 저장이 필요한 채팅·이벤트

WebRTC
├─ 학생 음성
├─ 학생 영상
├─ 화면 공유
└─ 저장이 필요 없는 저지연 반응 데이터
~~~

서버가 최종 판단해야 하는 토론 시간, 역할, 점수, 출석 상태를 DataChannel에만 의존하면 안 된다. 연결 상대가 임의로 값을 바꿀 수 있고 서버 기록과 불일치할 수 있기 때문이다.

---

## 12. 보안과 개인정보 보호

### 12.1 WebRTC의 기본 암호화

WebRTC 미디어는 SRTP/SRTCP로, DataChannel 메시지는 SCTP-over-DTLS로 보호된다. 브라우저 간 표준 WebRTC는 평문 RTP 미디어를 협상해 보내는 방식을 허용하지 않는다.

그러나 “암호화되어 있다”는 사실만으로 다음 문제가 해결되지는 않는다.

- 상대가 실제로 허가된 사용자인지
- 방에 들어올 권한이 있는지
- 악성 스크립트가 카메라 데이터를 읽는지
- 녹화 서버가 데이터를 어떻게 보관하는지
- SFU 운영자가 복호화된 미디어에 접근할 수 있는지

전송 암호화와 사용자 인증·권한·보관 정책은 별도로 설계해야 한다.

### 12.2 SFU와 종단간 암호화

일반적인 WebRTC 연결은 각 WebRTC 구간을 암호화한다. SFU가 WebRTC 종단으로 동작하면 브라우저와 SFU 사이, SFU와 수신자 사이 전송은 암호화되지만 SFU가 미디어 처리 경계가 될 수 있다.

SFU도 내용을 알 수 없는 진정한 종단간 암호화(E2EE)가 필요하면 SFrame, WebRTC Encoded Transform과 같은 별도 구조 및 참가자 키 관리를 검토해야 한다. SFrame은 IETF 표준 RFC이지만 브라우저 프레임 변환을 위한 W3C WebRTC Encoded Transform 문서는 작성 기준일 현재 Working Draft이므로 대상 브라우저 지원을 확인해야 한다. 이 구조는 서버 녹화, STT, 콘텐츠 검사와 충돌하므로 요구사항을 먼저 결정해야 한다.

### 12.3 브라우저 권한

- 카메라와 마이크 캡처 API는 secure context에서만 노출된다. 일반 배포는 HTTPS를 사용하며, localhost 같은 신뢰 가능한 로컬 환경에는 개발용 예외가 있다. iframe에서는 camera·microphone Permissions Policy도 충족해야 한다.
- 사용자가 명시적으로 권한을 허용해야 한다.
- 브라우저의 녹화·공유 표시를 숨기려고 해서는 안 된다.
- 화면 공유는 사용자가 매번 공유할 대상을 직접 선택한다.
- 사용이 끝나면 모든 트랙을 <code>stop()</code>하고 PeerConnection을 닫는다.

### 12.4 운영 보안

- 시그널링은 HTTPS/WSS와 인증된 세션을 사용한다.
- TURN을 공개 익명 릴레이로 운영하지 않는다.
- TURN 자격 증명은 짧은 만료 시간을 가진 임시 값으로 발급한다.
- SDP와 ICE 로그에는 네트워크 정보가 들어갈 수 있으므로 접근과 보존을 제한한다.
- ICE candidate를 상대에게 전달하면 공인 IP와 네트워크 메타데이터가 노출될 수 있다. 높은 프라이버시가 필요하면 <code>iceTransportPolicy: "relay"</code>를 검토하되 TURN 비용과 지연 증가를 함께 고려한다.
- XSS가 발생하면 허용된 카메라·마이크 데이터가 노출될 수 있으므로 CSP, 입력 검증, 의존성 관리를 적용한다.
- 녹화와 STT 시작 전 사용자에게 목적, 범위, 보존 기간을 알리고 동의를 받는다.
- 학생과 같은 미성년자 데이터는 최소 수집, 역할별 접근, 삭제 정책을 더 엄격하게 적용한다.

---

## 13. 최소 구현 예시

다음은 1:1 P2P의 핵심 흐름을 보여 주는 **브라우저 ES module 또는 async 초기화 함수 내부용 축약 코드**이다. <code>signaling</code>은 JavaScript 객체를 JSON으로 직렬화해 보내고, 받은 JSON을 객체로 역직렬화해 콜백에 전달하는 애플리케이션 래퍼이며 <code>remoteVideo</code>도 준비되어 있다고 가정한다. 네이티브 <code>WebSocket</code>을 직접 쓰면 <code>JSON.stringify()</code>와 <code>JSON.parse(event.data)</code>가 필요하다.

<code>example.com</code> 주소와 <code>short-lived-*</code> 값은 모두 교체해야 하는 placeholder이며 실제 자격 증명이 아니다.

~~~javascript
const configuration = {
  iceServers: [
    {
      urls: "stun:stun.example.com:3478",
    },
    {
      urls: [
        "turn:turn.example.com:3478?transport=udp",
        "turns:turn.example.com:443?transport=tcp",
      ],
      username: "short-lived-username",
      credential: "short-lived-password",
    },
  ],
};

const peerConnection = new RTCPeerConnection(configuration);
const pendingCandidates = [];

const localStream = await navigator.mediaDevices.getUserMedia({
  audio: {
    echoCancellation: true,
    noiseSuppression: true,
  },
  video: {
    width: { ideal: 1280 },
    height: { ideal: 720 },
  },
});

for (const track of localStream.getTracks()) {
  peerConnection.addTrack(track, localStream);
}

peerConnection.addEventListener("track", (event) => {
  const [remoteStream] = event.streams;
  if (remoteStream) {
    remoteVideo.srcObject = remoteStream;
  }
});

peerConnection.addEventListener("icecandidate", (event) => {
  signaling.send({
    type: "candidate",
    candidate: event.candidate,
  });
});

peerConnection.addEventListener("connectionstatechange", () => {
  console.log("connectionState:", peerConnection.connectionState);
});

async function startCall() {
  const offer = await peerConnection.createOffer();
  await peerConnection.setLocalDescription(offer);

  signaling.send({
    type: "description",
    description: peerConnection.localDescription,
  });
}

signaling.onmessage = async (message) => {
  if (message.type === "description") {
    await peerConnection.setRemoteDescription(message.description);

    while (pendingCandidates.length > 0) {
      await peerConnection.addIceCandidate(pendingCandidates.shift());
    }

    if (message.description.type === "offer") {
      const answer = await peerConnection.createAnswer();
      await peerConnection.setLocalDescription(answer);

      signaling.send({
        type: "description",
        description: peerConnection.localDescription,
      });
    }
  }

  if (message.type === "candidate") {
    if (peerConnection.remoteDescription) {
      await peerConnection.addIceCandidate(message.candidate);
    } else {
      pendingCandidates.push(message.candidate);
    }
  }
};
~~~

이 코드만으로 운영 서비스가 완성되지는 않는다. 다음 항목을 추가해야 한다.

- Perfect Negotiation을 이용한 동시 Offer 충돌 처리
- 인증과 방 권한 검증
- 시그널링 메시지 스키마 검증
- candidate 수집 종료, ICE generation, 이전 세대의 stale candidate 처리
- 재접속, ICE restart, 퇴장 처리
- 여러 PeerConnection 또는 SFU 연결 관리
- <code>event.streams</code>가 비어 있는 streamless 원격 트랙 처리
- 같은 media kind와 협상 범위 안에서의 장치 변경·<code>replaceTrack()</code>
- 자동 재생 정책과 모바일 백그라운드 처리
- 통계 수집, 타임아웃, 오류 UI

---

## 14. 토론·STT 서비스에 적용하는 권장 구조

### 14.1 권장 아키텍처

3명 이상이 참여하는 학생 토론과 서버 측 STT가 필요하다면 다음 구조가 적합하다.

~~~mermaid
flowchart LR
    C1[학생 A]
    C2[학생 B]
    C3[학생 C]
    W[방·시그널링 서버]
    F[SFU]
    R[녹화·미디어 처리]
    T[STT]
    D[(발언·전사 DB)]
    E[AI 평가]
    V[교사 검토 화면]

    C1 <-->|WSS: 입장·역할·타이머| W
    C2 <-->|WSS: 입장·역할·타이머| W
    C3 <-->|WSS: 입장·역할·타이머| W
    C1 <-->|WebRTC| F
    C2 <-->|WebRTC| F
    C3 <-->|WebRTC| F
    F -->|학생별 오디오 트랙| R
    R --> T
    T --> D
    D --> E
    E --> V
    D --> V
~~~

### 14.2 설계 원칙

#### 학생별 오디오 트랙을 유지한다

서버에서 모든 학생 음성을 하나로 합치기 전에 참가자별 트랙과 사용자 ID의 매핑을 보존한다.

~~~text
roomId + participantId + trackId + timestamp
~~~

이 정보가 있어야 화자 분리의 불확실성을 줄이고, 발언 시간과 STT 결과를 실제 학생에게 연결할 수 있다. 재접속이나 장치 교체로 track ID가 바뀔 수 있으므로 세션 이력도 남긴다.

#### 서버 기준 시간을 사용한다

발언 시작·종료, 제한 시간, 역할, 토론 단계는 WebSocket을 통해 서버가 권위 있게 관리한다. 미디어 패킷의 도착 시간만으로 발언 규칙을 판정하지 않는다.

#### 음성 품질을 영상보다 우선한다

토론 평가에서 핵심 데이터는 음성이다. 네트워크가 나빠지면 영상 화질이나 프레임 속도를 먼저 낮추고 음성의 연속성을 우선하는 정책이 적절하다.

#### STT 불확실성을 기록한다

- 원본 음성 구간과 전사 문장을 연결한다.
- STT 신뢰도가 낮은 구간을 표시한다.
- 중복 발화와 무음 구간을 별도로 표시한다.
- 교사가 전사 내용을 수정할 수 있게 한다.
- 수정 전·후 이력을 구분한다.

#### 녹화·분석 동의를 분리한다

실시간 통화 참여 동의가 곧 서버 녹화와 AI 분석 동의를 의미하지는 않는다. 녹화, STT, AI 평가, 장기 보관 목적과 기간을 화면에서 명확히 구분한다.

### 14.3 단계별 도입안

| 단계 | 권장 범위 |
|---|---|
| 1단계 | 1:1 또는 소수 P2P, 시그널링, TURN, 기본 통계 |
| 2단계 | SFU 기반 다자간 토론, 학생별 오디오 트랙 |
| 3단계 | 서버 녹화·STT, 교사 전사 수정 |
| 4단계 | 발언 근거 기반 AI 피드백, 품질·공정성 검증 |
| 5단계 | 장애 복구, 다지역 TURN/SFU, 장기 품질 모니터링 |

---

## 15. 운영 전 체크리스트

### 15.1 연결과 네트워크

- [ ] STUN뿐 아니라 인증된 TURN 서버를 설정했는가
- [ ] UDP가 차단된 학교·회사 네트워크를 시험했는가
- [ ] TURN/TLS와 TCP 443 대체 경로를 검토했는가
- [ ] Wi-Fi 전환과 모바일 네트워크 변경을 시험했는가
- [ ] ICE restart와 재접속 정책이 있는가
- [ ] 사용자의 실제 candidate pair와 relay 사용률을 수집하는가

### 15.2 미디어

- [ ] 카메라·마이크 권한 거부 UI가 있는가
- [ ] 장치가 없거나 사용 중일 때 오류를 안내하는가
- [ ] 마이크 음소거와 트랙 종료를 구분하는가
- [ ] 카메라·마이크 교체 시 같은 media kind와 협상 범위 안에서 <code>replaceTrack()</code>을 처리하는가
- [ ] 화면 공유 종료 이벤트를 처리하는가
- [ ] 통화 종료 시 트랙과 PeerConnection을 정리하는가

### 15.3 시그널링과 상태

- [ ] 방 입장과 모든 메시지에 서버 권한 검증이 있는가
- [ ] candidate가 SDP보다 먼저 도착하는 순서를 처리하는가
- [ ] 동시에 Offer가 생기는 충돌을 처리하는가
- [ ] 새로고침, 중복 접속, 강제 퇴장을 처리하는가
- [ ] 서버 기준 참가자·역할·타이머 상태가 있는가

### 15.4 보안과 개인정보

- [ ] 전체 서비스가 HTTPS/WSS를 사용하는가
- [ ] TURN 자격 증명이 짧게 만료되는가
- [ ] 녹화·STT·AI 분석 동의를 구분했는가
- [ ] 원본 미디어와 전사 데이터의 보존·삭제 정책이 있는가
- [ ] 학생, 교사, 관리자별 접근 권한을 분리했는가
- [ ] 로그에서 SDP와 IP 정보를 보호하는가

### 15.5 관측 가능성

- [ ] 연결 성공률과 연결까지 걸린 시간을 측정하는가
- [ ] RTT, 지터, 패킷 손실, 비트레이트를 주기적으로 수집하는가
- [ ] 선택된 ICE candidate 유형(host·srflx·relay)과 토폴로지(P2P·SFU)를 각각 구분하는가
- [ ] 브라우저, OS, 네트워크 유형별 실패율을 비교하는가
- [ ] 개인 식별 정보 없이 장애를 재현할 상관관계 ID가 있는가

---

## 16. 자주 발생하는 문제와 점검 방법

| 증상 | 먼저 확인할 항목 |
|---|---|
| 카메라·마이크를 열 수 없음 | HTTPS, 권한, 장치 존재, 다른 앱의 점유, constraints |
| 같은 Wi-Fi에서만 연결됨 | TURN 설정, TURN 인증, 방화벽과 포트 |
| Offer/Answer 후 계속 connecting | candidate 전달, remote description 적용 순서, ICE 서버 |
| 상대 영상이 보이지 않음 | <code>addTrack()</code>, <code>ontrack</code>, 수신 방향, 자동 재생 정책 |
| 한쪽 음성만 들림 | 트랙 enabled·muted 상태, transceiver 방향, 수신 통계 |
| 화면 공유 후 카메라 복귀 실패 | sender 저장 여부, <code>replaceTrack()</code>, 공유 트랙 ended 이벤트 |
| 네트워크 전환 후 끊김 | <code>connectionState</code>, ICE restart, 재시도 타이머 |
| 여러 명일 때 급격히 느려짐 | Mesh 연결 수, SFU 필요성, simulcast와 구독 정책 |
| 영상이 자주 멈춤 | RTT, 지터, 손실률, 수신 비트레이트, 키프레임 요청 |
| TURN 비용이 너무 큼 | relay 비율, 사용자 지역과 TURN 위치, 직접 연결 성공률 |

브라우저 진단 도구도 유용하다.

- Chromium 계열: <code>chrome://webrtc-internals</code>
- Firefox: <code>about:webrtc</code>
- 애플리케이션: <code>getStats()</code> 기반 자체 품질 로그

테스트 환경에서 <code>iceTransportPolicy: "relay"</code>를 사용하면 TURN 경로만 강제로 시험할 수 있다. 이를 운영 기본값으로 사용할지는 개인정보 보호 요구와 대역폭 비용을 함께 고려해야 한다.

---

## 17. 흔한 오해

### 오해 1. WebRTC는 항상 P2P로 직접 연결된다

기본 ICE 정책은 직접 후보를 선호하지만 NAT·방화벽 또는 relay-only 정책 때문에 TURN 후보가 선택될 수 있다. 다자간 서비스에서는 각 브라우저가 의도적으로 SFU와 별도 WebRTC 세션을 맺기도 한다.

### 오해 2. WebRTC를 사용하면 서버가 필요 없다

운영 서비스에는 대개 인증, 방, 시그널링과 TURN 장애 대응 경로가 필요하다. 별도 STUN 서버가 항상 필수인 것은 아니며, 다자간·녹화 요구가 있으면 SFU나 MCU 같은 미디어 서버를 추가한다.

### 오해 3. STUN이 미디어를 중계한다

STUN은 주소 발견, ICE 연결 검사, consent 확인에 쓰인다. ICE relay candidate를 통한 투명한 패킷 중계는 TURN이 담당하며, SFU는 별도 WebRTC 종단으로 미디어를 선택 전달한다.

### 오해 4. 시그널링 서버로 음성과 영상이 전달된다

시그널링 서버는 연결 정보를 전달한다. 실제 미디어 경로는 별도로 만들어진다.

### 오해 5. WebRTC가 WebSocket을 대체한다

WebSocket은 서버 중심 상태와 시그널링에 적합하고, WebRTC는 실시간 미디어와 P2P 데이터에 적합하다.

### 오해 6. 암호화되면 SFU도 미디어 내용을 절대 볼 수 없다

일반적인 구간 암호화와 SFU를 통과하는 진정한 E2EE는 다르다. SFrame 같은 추가 설계가 필요할 수 있다.

### 오해 7. 연결되었으면 품질 문제는 끝이다

연결 성공 이후에도 손실, 지터, RTT, CPU, 인코더, 장치 문제로 품질이 변한다. <code>getStats()</code>와 사용자 체감 지표를 계속 관찰해야 한다.

---

## 18. 핵심 용어 정리

| 용어 | 한 줄 설명 |
|---|---|
| Peer | WebRTC 연결의 한쪽 끝점 |
| Signaling | 연결에 필요한 SDP와 candidate를 교환하는 과정 |
| SDP | 미디어 기능, 전송 조건, 보안 정보를 설명하는 문서 |
| Offer/Answer | 연결 조건을 제안하고 응답하는 협상 모델 |
| ICE | 가능한 네트워크 경로를 수집·검사·선택하는 절차 |
| ICE candidate | 연결에 사용할 수 있는 주소와 전송 방식 후보 |
| STUN | 주소 발견과 ICE 연결·consent 검사에 쓰이는 프로토콜 |
| TURN | 패킷을 relay해 직접 경로가 없거나 relay 정책인 연결을 성립시키는 프로토콜 |
| RTP | 실시간 음성·영상 패킷 전송 프로토콜 |
| RTCP | RTP 품질과 제어 정보를 전달하는 프로토콜 |
| SRTP | RTP 미디어를 암호화·보호하는 프로토콜 |
| DTLS | 데이터그램 환경의 보안 통신 프로토콜 |
| SCTP | DataChannel의 다중 스트림과 전송 정책을 제공하는 프로토콜 |
| SFU | 받은 미디어 스트림을 선택적으로 전달하는 서버 |
| MCU | 중앙에서 다자간 미디어를 제어하며 믹싱·변환 등을 수행할 수 있는 장치 |
| Simulcast | 같은 영상을 여러 품질로 동시에 보내는 방식 |
| SVC | 한 영상 스트림을 여러 품질 레이어로 구성하는 방식 |
| E2EE | 중간 서버도 내용을 볼 수 없게 하는 종단간 암호화 |

---

## 19. 최종 요약

WebRTC의 핵심은 다음 흐름으로 정리할 수 있다.

~~~text
장치 캡처
→ PeerConnection 생성
→ 시그널링으로 SDP 교환
→ ICE candidate 수집·교환
→ ICE가 STUN·TURN을 활용해 경로 탐색
→ DTLS와 SRTP 보안 설정
→ 음성·영상·데이터 전송
→ getStats로 품질 관찰
~~~

1:1 프로토타입은 P2P와 TURN으로 시작할 수 있다. 그러나 여러 학생이 동시에 참여하고 학생별 음성 녹화와 STT가 필요한 토론 서비스라면 **시그널링 서버 + TURN + SFU + 학생별 트랙 관리 + 서버 기준 토론 상태**를 중심으로 설계하는 것이 적절하다.

WebRTC 도입의 성공 여부는 단순히 화면이 한 번 연결되는 데 있지 않다. 다양한 네트워크에서의 연결 성공률, 음성 품질, 재접속, 권한, 녹화 동의, 관측 가능성까지 함께 설계해야 실제 서비스로 운영할 수 있다.

---

## 20. 참고 자료

### W3C

- [WebRTC: Real-Time Communication in Browsers](https://www.w3.org/TR/webrtc/) - <code>RTCPeerConnection</code>, DataChannel, 상태, 협상 API 표준
- [Media Capture and Streams](https://www.w3.org/TR/mediacapture-streams/) - <code>getUserMedia()</code>, MediaStream, MediaStreamTrack 표준
- [Screen Capture](https://www.w3.org/TR/screen-capture/) - <code>getDisplayMedia()</code>와 화면 공유
- [Identifiers for WebRTC's Statistics API](https://www.w3.org/TR/webrtc-stats/) - <code>getStats()</code> 통계 항목
- [WebRTC Encoded Transform](https://www.w3.org/TR/webrtc-encoded-transform/) - 인코딩된 미디어 프레임 변환 API(작성 기준일 현재 W3C Working Draft)

### IETF RFC

- [RFC 8825: Overview - Real-Time Protocols for Browser-Based Applications](https://www.rfc-editor.org/rfc/rfc8825.html)
- [RFC 9429: JavaScript Session Establishment Protocol](https://www.rfc-editor.org/rfc/rfc9429.html)
- [RFC 8866: Session Description Protocol](https://www.rfc-editor.org/rfc/rfc8866.html)
- [RFC 8445: Interactive Connectivity Establishment](https://www.rfc-editor.org/rfc/rfc8445.html)
- [RFC 7675: Session Traversal Utilities for NAT Usage for Consent Freshness](https://www.rfc-editor.org/rfc/rfc7675.html)
- [RFC 8838: Trickle ICE](https://www.rfc-editor.org/rfc/rfc8838.html)
- [RFC 8489: Session Traversal Utilities for NAT](https://www.rfc-editor.org/rfc/rfc8489.html)
- [RFC 8656: Traversal Using Relays around NAT](https://www.rfc-editor.org/rfc/rfc8656.html)
- [RFC 8826: Security Considerations for WebRTC](https://www.rfc-editor.org/rfc/rfc8826.html)
- [RFC 8827: WebRTC Security Architecture](https://www.rfc-editor.org/rfc/rfc8827.html)
- [RFC 8828: WebRTC IP Address Handling Requirements](https://www.rfc-editor.org/rfc/rfc8828.html)
- [RFC 8831: WebRTC Data Channels](https://www.rfc-editor.org/rfc/rfc8831.html)
- [RFC 8832: WebRTC Data Channel Establishment Protocol](https://www.rfc-editor.org/rfc/rfc8832.html)
- [RFC 8834: Media Transport and Use of RTP in WebRTC](https://www.rfc-editor.org/rfc/rfc8834.html)
- [RFC 8835: Transports for WebRTC](https://www.rfc-editor.org/rfc/rfc8835.html)
- [RFC 8843: Negotiating Media Multiplexing Using SDP](https://www.rfc-editor.org/rfc/rfc8843.html)
- [RFC 7874: WebRTC Audio Codec and Processing Requirements](https://www.rfc-editor.org/rfc/rfc7874.html)
- [RFC 7742: WebRTC Video Processing and Codec Requirements](https://www.rfc-editor.org/rfc/rfc7742.html)
- [RFC 7667: RTP Topologies](https://www.rfc-editor.org/rfc/rfc7667.html)
- [RFC 9605: Secure Frame](https://www.rfc-editor.org/rfc/rfc9605.html)

### WebRTC 공식 안내

- [Getting started with WebRTC](https://webrtc.org/getting-started/overview)
- [Getting started with peer connections](https://webrtc.org/getting-started/peer-connections)
- [TURN server](https://webrtc.org/getting-started/turn-server)
