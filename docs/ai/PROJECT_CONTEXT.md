# 프로젝트 맥락

## 프로젝트 목적

현재 저장소의 공통 설명에 따르면 초등학생·중학생의 온라인 토론 수업을 지원하는 서비스를 목표로 한다. 교사는 그룹과 토론을 관리하고, 학생은 화상 토론에 참여하며, 토론 기록을 바탕으로 AI 피드백과 성장 분석을 제공하는 방향이다.

현재 저장소에는 인증·그룹·토론방 상태 관리, LiveKit 기반 화상 토론, Python recorder worker 기반 발언별 STT 흐름과 팀·개인·누적 AI 평가 생성·저장 흐름이 구현되어 있다. durable 평가 queue와 운영 배포는 아직 별도 범위다.

## 주요 사용자와 문제

- 주요 사용자: 토론 수업을 운영하는 교사와 토론에 참여하는 학생
- 해결하려는 문제: 온라인 토론 운영, 토론 기록 활용, 토론에 대한 피드백과 성장 분석 지원
- 미성년자의 음성·STT·평가 데이터가 포함될 수 있으므로 개인정보 보호가 중요하다.

## 핵심 기능 범위

공통 프로젝트 설명에서 확인되는 목표 범위는 다음과 같다.

- 교사의 그룹·토론 관리
- 학생의 화상 토론 참여
- 토론 기록 기반 AI 피드백
- 학생 성장 분석

현재 코드에서 위 기능의 구현 여부는 아래 현재 상태와 같이 구분한다.

## 현재 구현된 기능

- `AI/main.py`: FastAPI 애플리케이션과 `/`, `/health` 엔드포인트
- `backend`: Spring Boot 애플리케이션 엔트리포인트와 그룹·공통 계층 테스트
- `backend`: 공통 API 응답 DTO, 전역 예외 처리, Swagger/OpenAPI와 환경변수 기반 실행 설정
- `backend`: 교사 그룹 생성·학생 초대코드 가입 API와 그룹 저장 계층
- `backend`: BE-003 OAuth 연동 전 `X-Dummy-User-Id` 기반 사용자 식별과 Swagger 요청자 전환, 온보딩·그룹 API
- `backend`: 카카오 Authorization Code 로그인, 신규 사용자 생성, 서비스 JWT·Refresh Token 발급·갱신·로그아웃 기반
- `backend`: 인증된 토론방 LiveKit 토큰 API, 개발용 토큰 API, 단계별 mute/unmute 제어와 로컬 LiveKit Compose 설정
- `AI/Dockerfile`: FastAPI 애플리케이션을 실행하기 위한 초기 컨테이너 정의
- `docs/DB_SCHEMA_GUIDE.md`: Backend JPA Entity 기반 PostgreSQL 스키마 기준
- `backend/gradlew`, `backend/gradlew.bat`: Gradle Wrapper
- `frontend`: React + TypeScript + Vite + styled-components 기반 앱, STOMP 대기실·실제 토론 화면과 `/dev/livekit` 개발용 직접 연결 테스트 페이지

## 아직 구현되지 않은 기능

- durable 작업 큐와 실시간 STT pipeline
- durable 평가 작업 처리와 재시작 복구
- 운영 토론 화면의 실시간 자막·녹음 업로드 연동
- 운영용 User 회원가입·저장 흐름과 migration
- 운영 환경에서는 카카오 로그인과 Bearer JWT를 사용하며, 개발·테스트 호환을 위해 `X-Dummy-User-Id`를 설정으로 유지한다.
- AI 피드백과 성장 분석 로직

현재 AI는 Python recorder worker로 LiveKit microphone audio를 직접 구독하고, transcript별 private WAV를 SSAFY GMS의 `whisper-1` 모델로 background 전사한다. job 상태는 프로세스 메모리에 보관하며, durable queue·DB 저장·WebRTC 실시간 자막은 별도 범위다.

Backend는 `debateRoomId`를 `malhaebom-debate-{debateRoomId}`로 매핑한다. 실제 화면은 인증된 `/livekit/token`·`/livekit/activate`·`/livekit/reconcile` 흐름을 사용하고, 현재 Redis 참가자만 연결 후 publish 권한을 얻으며 관전자는 subscribe만 허용된다. `DUMMY_AUTH_ENABLED=true`에서만 등록되는 `POST /api/dev/livekit/token`과 Frontend의 `/dev/livekit`은 독립 미디어 검증용으로 유지한다.

Backend가 recorder를 activate할 때 토론 주제·형식과 전체 transcript manifest를 함께 전달한다. AI는 recorder를 `ARMED`로 바꾸기 전에 `debate_context_store`에 `debate_id -> team -> user -> utterance` 구조를 멱등 생성하고, 발언 전환 시각과 STT 상태·본문·언어·모델 또는 실패 코드를 같은 발언에 누적한다. 이는 피드백 생성 전 단계의 process-local projection이며 Backend PostgreSQL이 전사 결과의 권위 있는 저장소다. 실제 평가·피드백 요청·생성 로직과 AI context 영속 저장은 아직 구현 범위가 아니다.

## 명시적으로 제외하거나 아직 확인할 수 없는 범위

- 운영용 FE·Backend·AI 배포 구조
- DBMS와 데이터 보관 정책
- STT 운영 모델과 평가 기준
- Backend 평가 작업의 durable queue·재시도 운영 방식
- 인증·권한 정책
- 동시 사용자 20명 처리 가능 여부

위 항목은 코드와 현재 문서만으로 확정하지 않는다.

## 현재 개발 상태

AI는 AI-001 작업 계약, in-memory job/context store, LiveKit Python SDK recorder, GMS Whisper background 전사와 provider mock 테스트를 포함한다. `AI/requirements.txt`에는 FastAPI, Uvicorn, HTTPX, LiveKit, pydantic-settings, multipart parser가 있고 로컬 Whisper 모델은 사용하지 않는다. Backend에는 개발용 `X-Dummy-User-Id`, 그룹·온보딩과 토론 Entity·Repository가 있으며 평가·누적 리포트 모델은 ERD v1.7을 반영한다.

## 주요 용어

- AI: FastAPI 기반 AI 서버 디렉터리
- Backend: Spring Boot 기반 애플리케이션 디렉터리
- STT: 음성을 텍스트로 변환하는 기능
- WebRTC: 브라우저와 서버 사이의 실시간 미디어 통신 후보 기술
- 작업 브랜치: 현재 작업 목적과 Jira 티켓을 연결하는 Git 브랜치

## 미정 또는 추가 논의 필요

- 현재 브랜치의 실험 목표를 공통 제품 아키텍처에 반영할지 여부
- LiveKit signaling과 미디어 수신은 LiveKit SFU가 담당하고, Backend는 토큰 서명과 토론 상태에 따른 audio/video track mute·unmute를 담당한다.
- GMS 외부 음성 데이터 보관·동의 정책
- WebRTC signaling과 외부 네트워크 노출, HTTPS, STUN/TURN 구성
- FE 컴포넌트·페이지 폴더 구조, 라우팅, 상태 관리, 테스트 전략 (아래 FE 기술 스택 참고)

## FE 기술 스택 (2026-07-23 확인)

FE 개발 인원 2명, VSCode 사용 환경을 전제로 다음 스택을 도입했다.

- React 19, TypeScript, Vite 8
- 스타일링: styled-components (v6, 자체 TS 타입 포함)
- Lint: oxlint (Vite 템플릿 기본 제공)
- Format: Prettier
- 디렉터리: `frontend/`

이 결정은 사용자가 대화에서 직접 지정한 스택이며, 별도 Jira 티켓·의사결정 문서 없이 반영되었다. 컴포넌트·페이지 폴더 구조, 라우팅, 상태 관리, 테스트 전략은 아직 정해지지 않았다.

## BE-004 온보딩 구현 상태 (2026-07-27)

- Backend에 실명, 8개 프로필 이미지 중 하나, 학생·선생 역할을 저장하는 온보딩 API가 구현되었다.
- 선생 역할은 5글자 교사 인증코드의 존재 여부, 만료 시각, 사용 한도를 검증한다.
- 온보딩 상태 조회를 제공하고, 미완료 사용자의 일반 `/api/**` 접근을 차단한다.
- BE-003 OAuth 연동 전까지 개발용 `X-Dummy-User-Id` 헤더로 사용자를 식별한다.
- 개발용 더미 데이터가 활성화되면 `user_id=1` 교사와 `user_id=2` 학생을 온보딩 완료 상태로 자동 생성한다. 교사코드는 `TCH01`이고 환경변수로 더미 기능과 더미 데이터 생성을 각각 비활성화할 수 있다.
- `ROLE_ADMIN`은 온보딩 요청으로 선택할 수 없으며, 관리자 계정의 온보딩 상태 조회 응답에서만 `ADMIN`으로 표현한다.

## ERD 및 JPA 모델 상태 (2026-08-02)

- 평가·누적 리포트 JPA 모델은 사용자 검토가 끝난 ERD v1.7을 기준으로 한다.
- v1.5에서 `individual_report`의 학생 참조는 `debate_room_role_id` 대신 필수 `user_id`를 사용한다.
- `final_report.debate_room_id`는 `debate_room` FK이자 공유 PK로 사용해 토론방당 최종 리포트가 최대 1개만 존재하도록 한다.
- `individual_report.growth_observation_json`은 개인 토론 한 건의 누적 계산 입력을
  저장한다. `user_ai_report`는 최근 2~5건의 source ID, 기간, 결과 JSON, 감사 JSON,
  입력 fingerprint와 정책 버전을 저장하며 기존 `content`에는 화면용 종합 문단을
  유지한다. 누적 종합 피드백 화면의 나머지 세 문단은 `result_json`의 공개 리포트에
  있고 조회 시 꺼내 쓴다.
- `debate_room`에는 중간·최종 준비시간 활성화 여부와 초 단위 설정 컬럼이 추가되었다.
- Backend에는 기존 User·온보딩·그룹 모델과 함께 토론, AI 리포트, 알림, 도움 요청, 금칙어 JPA Entity·Repository 패키지가 추가되었다.
- 모듈 간 참조는 기존 그룹 모델과 동일하게 FK 식별자 값을 저장하며, 실제 참조 무결성은 PostgreSQL FK로 보장한다.
- ERD의 `banned.Field`는 이름·타입이 정해지지 않은 자리표시자이므로 구현에서 제외했다.

## BE 그룹 조회·학생 관리 상태 (2026-07-29)

- 교사는 자신이 소유한 관리 그룹 목록과 각 그룹의 학생 목록·학생 상세를 조회할 수 있다.
- 학생은 자신이 가입한 참여 그룹 목록을 조회할 수 있다.
- 그룹 학생 목록은 `keyword`로 학생 실명 부분 일치 필터를 지원한다.
- 학생 목록은 `page=0`, `size=10`을 기본값으로 사용하며 이름 오름차순으로 조회한다.
- 학생 목록과 상세에는 `individual_report` 기준 해당 그룹·학생의 최신 개인 평가 1건이 포함되며, 평가가 없으면 `recentEvaluation`은 `null`이다.
- 최근 평가는 `individual_report → ai_report → debate_room`으로 그룹을 제한하고 `individual_report.user_id`로 학생을 제한한다.
- 학생별 참여 토론 수와 최신 개인 리포트의 `P1`~`P4` 기준별 판정·숫자 점수를 함께 제공한다.

## BE 학생 토론 이력·누적 평가·호출 기록 상태 (2026-07-29)

- 학생은 자신의 마이페이지에서 최신 `user_ai_report` 기반 전체 평가와 참여 토론 이력을 최신순으로 조회할 수 있다.
- 누적 종합 피드백 응답은 종합 총평(`content`)과 함께 꾸준한 강점·성장·다음 행동 세 문단과 `sessionCount`를 제공한다. 세 문단은 `result_json`에서 읽으므로 결과 JSON이 없거나 읽을 수 없는 행은 `null`이고, 이때도 종합 총평은 그대로 내려준다. `sessionCount`는 누적 계산에 사용한 토론 수여서 참여 토론 수와 다를 수 있다.
- 교사는 자신이 소유한 그룹의 학생에 한해 같은 상세 정보를 조회할 수 있으며, 교사용 조회에서는 지정한 그룹의 토론만 제공한다.
- 토론별 학생 개인 평가는 `individual_report → ai_report_criterion`으로 조회하고, 평가가 없으면 `evaluation`은 `null`이다.
- 토론 상세에서는 해당 학생의 `debate_room_role`에 연결된 `debate_transcript`를 발언 시각순으로 제공하고, 각 발언의 `transcript_ai_report`와 평가 기준 코드를 함께 제공한다.
- 교사는 자신이 소유한 그룹의 `help_request_log`를 최신순·페이지 단위로 조회할 수 있다. 다른 교사의 그룹과 학생 사용자는 호출 기록을 조회할 수 없다.
- 학생은 자신이 참여한 토론방에서 교사를 호출할 수 있다. 호출 대상은 토론방 소속 그룹의 `owner_user_id`로 결정하며 `help_request_log.handled_by_user_id`에 저장한다.
- 호출 생성 시 대상 교사의 `HELP_REQUEST` 알림을 함께 저장한다. 교사는 알림 목록·미확인 개수 조회와 읽음 처리를 사용할 수 있고, 저장 커밋 후 SSE `help-request` 이벤트를 받는다.
- 기존 S15P11A605-186 학생 목록·상세 계약은 변경하지 않고, 상세 마이페이지와 토론 상세를 별도 API로 제공한다.

## FE 그룹·토론방 API 연동 상태 (2026-07-30)

- 교사 학생 관리 화면은 학생 선택 시 `/api/groups/{groupId}/students/{studentId}/profile`로 누적 평가와 토론 이력을 조회하고, 토론 결과 화면은 `/api/groups/{groupId}/students/{studentId}/debates/{debateRoomId}`로 해당 학생의 개인 평가와 발언 기록을 조회한다.

- Frontend는 인증 공통 클라이언트를 통해 그룹 생성·가입, 역할별 그룹 목록, 그룹 학생 목록·상세 API를 호출한다.
- 메인 화면은 선택 그룹의 토론방 목록을 전체 페이지 조회하고, 토론방 생성 화면에는 선택 그룹 ID를 전달한다.
- 토론방 생성 성공 시 응답의 실제 `debateRoomId`로 대기방에 이동하며, 교사는 메인 화면에서 명세상 `PATCH`인 삭제 API를 호출할 수 있다.
- 토론방 목록 응답에는 참여자 수·정원·관전자 수·실시간 세션 상태가 없으므로 Frontend가 해당 값을 임의 생성하지 않는다. 종료 시각이 있으면 완료, 없으면 입장 가능한 대기 상태로 표시한다.
- 교사 학생 관리 화면은 그룹 API가 제공하는 이름·프로필·참여 횟수·최신 개인 평가와 `P1`~`P4` 기준 점수를 사용한다. 누적 토론 이력은 그룹 API 계약에 포함되지 않아 이 화면에서 임의 생성하지 않는다.
- 학생 마이페이지는 `/api/users/me/student-profile`로 누적 피드백과 참여 토론을 조회하고, 결과 화면은 `/api/users/me/debates/{debateRoomId}`로 개인 평가와 본인 발언·발언별 AI 피드백을 조회한다. 학생 토론 상세 계약에 없는 팀 평가는 임의 생성하지 않는다.
- 토론 대기방은 최초 REST snapshot과 `/topic/debate-rooms/{id}/state` STOMP 구독으로 참여자·관전자·발언 슬롯·준비·시작 가능 상태를 표시한다. 더 큰 `stateVersion`만 적용하고 재연결 시 REST로 재동기화하며, 기존 3초 폴링은 사용하지 않는다. 방을 나갈 때 `DELETE /api/debate-rooms/{id}/leave`로 대기 중인 멤버 또는 진행 중인 관전자를 세션에서 제거하고, 채팅 계약이 없으므로 입력은 비활성화한다.
- 학생 토론 화면은 `/api/debate-rooms/{debateRoomId}/help-requests`로 소속 그룹 교사에게 호출을 생성한다. 교사 대시보드는 관리 그룹별 `/api/groups/{groupId}/help-requests`를 전체 페이지 조회해 최신순으로 합쳐 전체 호출 기록에 표시한다.
- 교사 화면의 공통 헤더는 알림 목록·미읽음 개수·읽음 처리 API를 사용하고, Bearer 인증 헤더를 포함한 `fetch` 스트림으로 `/api/notifications/stream`의 `help-request` SSE 이벤트를 구독한다. 실시간 이벤트 수신 시 목록과 미읽음 개수를 다시 조회한다.

## 현재 브랜치 작업 컨텍스트 (2026-07-30 확인)

### 작업 식별

- 현재 브랜치: `feat/S15P11A605-199-debate-state-manage`
- Jira 티켓: `S15P11A605-199` (브랜치명과 커밋 메시지에서 확인; Jira 원문은 이 저장소에서 확인하지 못함)
- HEAD: `2038aa6` — 토론 종료 영속화 및 프론트 연동 명세 보강
- 기준 `dev`: `e77b05a`
- 원격 추적 브랜치와 HEAD가 일치하며, 확인 시점 작업 트리는 clean 상태였다.

### 브랜치의 작업 목적

이 브랜치는 토론방의 대기 상태를 실제 토론 진행 상태로 전환하고, 발언 단계·현재 발언자·팀별 남은 시간을 서버가 단일 상태로 관리하도록 만드는 작업이다. 상태 변경은 REST 액션으로 시작되거나 서버 스케줄러로 자동 발생하며, 전체 상태 snapshot을 STOMP로 토론방에 broadcast한다. 단계 전환 시 LiveKit의 audio/video track mute 상태를 서버가 조정하고, 토론 종료 시 Redis 세션과 RDB 토론·발언 기록을 정리한다.

브랜치의 주요 작업 흐름은 다음 커밋들로 확인된다.

- `4d895af`: 실시간 토론방 상태 이벤트 envelope와 상태 topic 추가
- `e0a41cb`: 토론 시작 시 역할·발언 기록 사전 생성, Redis 진행 세션 초기화, 단계 상태 머신·100ms 스케줄러 추가
- `121eee8`: 현재 단계의 발언자만 LiveKit에서 송출하도록 단계별 audio/video mute 제어 추가
- `0242332`: 독립적인 브라우저 기반 토론 상태·STOMP 테스트 도구 추가
- `d7ff995`: 단일 현재 발언자의 제한시간 전 `POST /advance` 수동 전환 추가
- `2038aa6`: 토론 종료 시 실제 `debate_room.ended_at`·마지막 transcript `ended_at` 저장 및 프론트 연동 가이드 복구

### 현재 구현된 상태 관리

- `DebateRoomSession`은 Redis의 `debate_room_session:{debateRoomId}`에 저장되며 6시간 TTL을 사용한다. 상태는 `WAITING → PREPARING → IN_PROGRESS → FINISHED` 흐름을 따른다.
- 방장 시작 시 역할 정의·방 역할·transcript를 DB에 미리 만들고, 첫 준비시간 5초 후 첫 발언 단계로 전환한다. 발언의 예정 `spokenAt`·`endedAt`은 시작 시 기록하며, 각 단계가 실제로 시작·종료될 때 실제 흐름에 맞게 갱신해 수동 조기 전환 뒤에도 시간 구간이 역전되지 않게 한다.
- `DebateStateMachine`이 준비시간 만료, 발언시간 만료, 다음 단계 준비시간, 동시 발언자 단계를 결정한다. `DebateStateScheduler`가 100ms 주기로 만료 세션을 처리한다.
- `POST /api/debate-rooms/{debateRoomId}/advance`는 현재 발언자 본인이고 현재 단계의 발언자가 1명일 때만 허용한다. 동시 발언 단계는 조기 전환하지 않는다. 주요 오류는 `DEBATE_NOT_IN_PROGRESS`, `DEBATE_NOT_CURRENT_SPEAKER`, `DEBATE_EARLY_ADVANCE_NOT_ALLOWED`, `DEBATE_MEDIA_CONTROL_FAILED`다.
- 상태는 `/topic/debate-rooms/{debateRoomId}/state`로 `eventId`, `type`, `stateVersion`, 서버 시각과 전체 `WaitingRoomStateRes` snapshot을 전달한다. 프론트는 더 큰 `stateVersion`만 반영하고 `type`은 UI 트리거로 사용한다. 상세 REST·STOMP·LiveKit 계약은 [`docs/FRONTEND_DEBATE_INTEGRATION.md`](../FRONTEND_DEBATE_INTEGRATION.md)를 기준으로 한다.

### LiveKit 및 종료 처리

- LiveKit room 이름은 `malhaebom-debate-{debateRoomId}`, participant identity는 `user-{userId}`다. 실제 join token은 모두 publish 불가로 발급하고, 연결 후 현재 Redis 참가자만 `/livekit/activate` 검증을 거쳐 `WAITING`·`PREPARING`·`IN_PROGRESS` 동안 publish할 수 있다. 관전자는 subscribe만 할 수 있다.
- 단계 전환마다 현재 `currentSpeakerIds`의 트랙은 unmute하고 나머지 참가자 트랙은 mute한다. 트랙 SID는 Redis registry에 보관하고, 미디어 제어는 참가자별 최대 3회 재시도한다. 최종 실패 시 이전 Redis 상태를 유지하고 `CONTROL_FAILED` 이벤트와 `DEBATE_MEDIA_CONTROL_FAILED`를 사용한다.
- 마지막 단계가 끝나면 참가자 미디어를 mute하고 성공한 참가자의 track registry를 삭제한 뒤, 마지막 transcript의 실제 종료 시각과 `debate_room.ended_at`을 저장하고 Redis 세션을 `FINISHED`로 저장한다. 이후 `DEBATE_FINISHED` snapshot을 broadcast한다.
- `docker-compose.yaml`의 LiveKit에 원격 unmute 설정이 추가되었고, API Secret은 Backend 환경변수 경계에 남아 있다.

### 현재 범위 밖 또는 후속 확인 필요

- Redis 상태는 저장되지만 Backend 재시작 후 진행 상태 복구와 다중 Backend 스케줄러 조정은 구현하지 않았다. 현재 스케줄러는 단일 Backend 프로세스 기준이다.
- 이 브랜치는 AI/STT 호출이나 평가·피드백 생성 자체를 연결하지 않는다. transcript의 내용 전사와 AI 리포트 생성은 기존 AI-001 및 후속 범위다.
- SockJS HTTP handshake는 공개하되 STOMP `CONNECT`에서 JWT 또는 명시적인 개발용 더미 사용자를 인증하고, `SUBSCRIBE`·`SEND`에서 활성 사용자와 토론방 그룹 소속을 검증한다. 허용 origin은 `WEBSOCKET_ALLOWED_ORIGIN_PATTERNS`로 제한한다.

## S15P11A605-199 구현·검증 갱신 (2026-07-30)

- 대기실과 실제 토론 화면은 인증된 REST snapshot·STOMP 상태 topic을 함께 사용한다. 토론 화면은 서버 `stageEndsAt`, 현재 발언자, 팀별 잔여 시간과 슬롯별 발언시간을 표시한다.
- 실제 토론 화면은 인증된 LiveKit API로 연결한다. 참가자·관전자 토큰은 모두 publish 불가로 시작하고, 참여자는 연결 후 `/livekit/activate` 검증을 거쳐 카메라·마이크를 muted 상태로 publish하며 관전자는 원격 track만 subscribe한다. 방 단위 runtime provider가 대기실→토론 화면 이동 중 연결을 유지하며 단계 전환은 서버 mute 상태를 따른다. 최초 연결·새 track publish·LiveKit 재연결 시 `/livekit/reconcile`을 호출해 새 track에 현재 서버 정책을 다시 적용한다.
- 단일 현재 발언자의 `/advance`, 동시 발언 조기 전환 거부, 자동 단계 전환, `FINISHED` 결과 이동, 미디어 제어 실패 시 이전 상태 유지와 화면 경고를 구현했다.
- 마지막 단계 전 준비시간은 `prepFinalEnabled=true`일 때 `prepFinalSeconds`를 사용한다. 마지막 단계 종료 후 준비시간은 없으며 transcript 예정 시각도 같은 규칙으로 계산한다.
- Windows 호스트와 Docker에서 Backend 121개 테스트가 모두 통과해 test worker `ClassNotFoundException`이 제거됐다. Compose에서 교사·학생 입장부터 종료·DB 저장까지 실제 브라우저 흐름을 검증했고, Frontend lint·build도 통과했다.
# STT recorder boundary (S15P11A605-212)

현재 구현 기준에서 Python recorder worker가 LiveKit microphone audio를 직접 구독하고, Backend의 stateVersion/effectiveAt 발언 경계를 따라 transcript별 private WAV를 GMS Whisper로 전달한다. MinIO와 `audio_key`는 사용하지 않으며, PostgreSQL 스키마는 Backend JPA Entity와 `docs/DB_SCHEMA_GUIDE.md`를 기준으로 한다. 일시적인 LiveKit track 유실은 현재 turn과 writer를 유지해 재접속 오디오를 같은 `recording_id`에 이어 쓰고, 단계 종료까지 프레임이 없었던 turn만 `TRACK_NO_AUDIO`로 실패 처리한다.

recorder activate manifest는 토론 주제·형식과 각 발언의 transcript/user/stage/team/role을 포함한다. AI는 이를 process-local `debate_context_store`에 먼저 반영한 뒤 세션을 `ARMED`로 전환한다. Backend가 STT callback을 수락한 결과만 context에 투영하고, 토론이 `ENDED`가 된 뒤 도착한 terminal callback도 해당 발언에 저장한다. 이 작업은 피드백 생성이나 평가 API 호출을 시작하지 않는다.
