# 그룹 생성 및 초대코드 가입 API

- 상태: `제안`
- Jira 티켓: `S15P11A605-181`
- 관련 브랜치: `feat/S15P11A605-181-group_creation`
- 관련 이슈: `추가 확인 필요`
- 관련 PR: `확인 필요`
- 결정일: `2026-07-27`
- 대체된 결정: `없음`

## 배경

교사가 학습 그룹을 생성하고 학생이 초대코드로 그룹에 참여하는 Backend 기능이 필요하다. User의 운영 인증 구현은 다른 팀의 작업 범위이며, BE-003 OAuth 연동 전에는 `X-Dummy-User-Id` 헤더로 요청 사용자를 식별한다.

## 선택지

### 선택지 1: User 모델과 직접 연관관계 구성

- 장점: 사용자 정보를 도메인 객체에서 탐색하기 쉽다.
- 단점: User 구현과 강하게 결합되고 팀 간 병합 충돌이 커진다.

### 선택지 2: 현재 사용자 제공 인터페이스와 ID 값 사용

- 장점: 그룹 기능을 독립적으로 구현하고 인증 구현을 나중에 연결할 수 있다.
- 단점: User 팀이 `CurrentUserIdProvider` 계약에 맞춰 Adapter를 연결해야 한다.

## 결정

`CurrentUserIdProvider`가 현재 사용자 ID를 제공하도록 하고, JPA Entity는 그룹 모델의 `ownerUserId`와 `userId`를 `Long` 값으로 저장한다. 그룹 서비스는 `UserRepository`에서 역할을 확인하고, 저장소는 Spring Data JPA Repository를 사용한다.

그룹 생성은 `TEACHER`, 가입은 `STUDENT` 역할만 허용한다. 교사는 `owner_user_id`로만 저장하며 `member_count`는 학생 수만 집계한다.

초대코드는 `SecureRandom`으로 생성한 대문자 영숫자 4자리로 정하고, PostgreSQL Unique 제약과 재시도 로직으로 중복을 방지한다.

개발 검증에서는 `DummyCurrentUserIdProvider`가 `X-Dummy-User-Id` 헤더를 읽는다. 이 구현은 최종 OAuth 인증 구현 병합 시 교체 대상이다.

## 영향

- 그룹 모듈은 User의 인증 방식에는 의존하지 않고 현재 사용자 ID와 역할만 사용한다.
- User 구현 팀은 OAuth 인증 주체의 사용자 ID를 `CurrentUserIdProvider`에 연결해야 한다.
- 기존 PostgreSQL volume에는 초기화 스크립트가 재실행되지 않으므로 Identity 스키마 적용 절차가 필요하다.

## 재검토 조건

- User 팀의 최종 인증 주체 계약이 `CurrentUserIdProvider`와 호환되지 않는 경우
- 초대코드 길이·만료·그룹 인원 제한 정책이 확정되는 경우
- 그룹 조회·수정·삭제 기능이 추가되어 소유자 권한 정책이 필요한 경우
