# 프로젝트 맥락

## 프로젝트 목적

현재 저장소의 공통 설명에 따르면 초등학생·중학생의 온라인 토론 수업을 지원하는 서비스를 목표로 한다. 교사는 그룹과 토론을 관리하고, 학생은 화상 토론에 참여하며, 토론 기록을 바탕으로 AI 피드백과 성장 분석을 제공하는 방향이다.

이 설명은 현재 코드에 완성된 기능이 있다는 뜻이 아니다. 현재 저장소는 초기 골격에 가깝다.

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
- `backend`: LiveKit 접속 토큰 생성 Service, 더미 인증 기반 개발용 토큰 API와 로컬 LiveKit Compose 설정
- `AI/Dockerfile`: FastAPI 애플리케이션을 실행하기 위한 초기 컨테이너 정의
- `data/schema.sql`: PostgreSQL 초기 테이블·키·관계 정의
- `data/Dockerfile`: PostgreSQL 이미지에 초기 `schema.sql`을 포함하는 컨테이너 정의
- `backend/gradlew`, `backend/gradlew.bat`: Gradle Wrapper
- `frontend`: React + TypeScript + Vite + styled-components 기반 앱과 `/dev/livekit` 개발용 직접 연결 테스트 페이지

## 아직 구현되지 않은 기능

- FE 화면과 도메인 컴포넌트 (디렉터리 자체는 생성됨, 아래 참고)
- WebRTC 음성 수집·전송·signaling
- durable 작업 큐와 실시간 STT pipeline
- Backend의 실제 AI HTTP client와 durable 작업 처리
- 운영 토론 화면의 WebRTC 음성·자막 연동
- 운영용 User 회원가입·저장 흐름과 migration
- 운영 환경에서는 카카오 로그인과 Bearer JWT를 사용하며, 개발·테스트 호환을 위해 `X-Dummy-User-Id`를 설정으로 유지한다.
- AI 피드백과 성장 분석 로직

현재 AI는 AI-001 JSON 작업 계약을 통해 Backend의 전사 요청을 받고, `audio_key`로 MinIO object를 읽어 SSAFY GMS의 `whisper-1` 모델로 background 전사한다. job 상태는 프로세스 메모리에 보관하며, durable queue·DB 저장·WebRTC 실시간 자막은 별도 범위다.

Backend에는 `debateRoomId`를 `malhaebom-debate-{debateRoomId}`로 매핑해 LiveKit join JWT를 생성하는 Service와 `DUMMY_AUTH_ENABLED=true`에서만 등록되는 `POST /api/dev/livekit/token`이 추가되었다. 첫 참가자의 유효한 토큰 접속으로 LiveKit room이 자동 생성되며, Frontend의 `/dev/livekit` 페이지가 토큰으로 연결·publish·subscribe를 테스트한다. 실제 토론 화면의 LiveKit 통합과 토론방 권한 검증은 아직 구현하지 않았다.

Backend가 토론 생성 시 `debate_context_store`에 `debate_id -> team -> user -> utterance` 구조와 발언 메타데이터를 먼저 등록한다. STT 전사 성공 시 기존 발언의 `content`와 상태만 갱신하며, 이는 피드백 생성 전 단계의 process-local context다. 실제 평가·피드백 생성 로직과 영속 저장은 아직 구현 범위가 아니다.

## 명시적으로 제외하거나 아직 확인할 수 없는 범위

- 운영용 FE·Backend·AI 배포 구조
- DBMS와 데이터 보관 정책
- STT 운영 모델과 평가 기준
- Backend의 실제 AI HTTP client 연동 방식
- 인증·권한 정책
- 동시 사용자 20명 처리 가능 여부

위 항목은 코드와 현재 문서만으로 확정하지 않는다.

## 현재 개발 상태

AI는 AI-001 작업 계약, in-memory job store, GMS Whisper background 전사와 provider mock 테스트를 포함한다. `AI/requirements.txt`에는 FastAPI, Uvicorn, HTTPX, pydantic-settings, multipart parser가 있고, 로컬 Whisper·WebRTC 의존성은 없다. Backend에는 개발용 `X-Dummy-User-Id`, 그룹·온보딩과 ERD v1.5 기반 토론·리포트 Entity·Repository가 있다.

## 주요 용어

- AI: FastAPI 기반 AI 서버 디렉터리
- Backend: Spring Boot 기반 애플리케이션 디렉터리
- STT: 음성을 텍스트로 변환하는 기능
- WebRTC: 브라우저와 서버 사이의 실시간 미디어 통신 후보 기술
- 작업 브랜치: 현재 작업 목적과 Jira 티켓을 연결하는 Git 브랜치

## 미정 또는 추가 논의 필요

- 현재 브랜치의 실험 목표를 공통 제품 아키텍처에 반영할지 여부
- LiveKit signaling과 미디어 수신은 LiveKit SFU가 담당하고, Backend는 토큰 서명만 담당한다.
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

## ERD 및 JPA 모델 상태 (2026-07-29)

- `data/schema.sql`과 Backend JPA 모델은 ERD v1.5 스냅샷의 18개 테이블 구조를 기준으로 한다.
- v1.5에서 `individual_report`의 학생 참조는 `debate_room_role_id` 대신 필수 `user_id`를 사용한다.
- `final_report.debate_room_id`는 `debate_room` FK이자 공유 PK로 사용해 토론방당 최종 리포트가 최대 1개만 존재하도록 한다.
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
- 토론 대기방은 참여자·관전자·발언 슬롯·준비·시작 가능 상태를 WaitingRoom REST API 응답으로 표시하고, 입장·관전 전환·역할 선택/초기화·준비·시작 동작을 서버에 반영한다. WebSocket 상태 구독 전까지 다른 사용자의 변경은 3초 간격 재조회로 동기화한다. 채팅 REST API는 없으므로 목업 메시지와 로컬 전송은 사용하지 않는다.
- 학생 토론 화면은 `/api/debate-rooms/{debateRoomId}/help-requests`로 소속 그룹 교사에게 호출을 생성한다. 교사 대시보드는 관리 그룹별 `/api/groups/{groupId}/help-requests`를 전체 페이지 조회해 최신순으로 합쳐 전체 호출 기록에 표시한다.
- 교사 화면의 공통 헤더는 알림 목록·미읽음 개수·읽음 처리 API를 사용하고, Bearer 인증 헤더를 포함한 `fetch` 스트림으로 `/api/notifications/stream`의 `help-request` SSE 이벤트를 구독한다. 실시간 이벤트 수신 시 목록과 미읽음 개수를 다시 조회한다.
