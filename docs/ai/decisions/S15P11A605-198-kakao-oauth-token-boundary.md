# S15P11A605-198 카카오 OAuth와 서비스 토큰 경계

## 상태

제안

## 배경

Jira S15P11A605-198은 카카오 로그인, 신규 사용자 생성, 토큰 발급·갱신·로그아웃과 보호 API 인증을 요구한다. 기존 Backend는 개발용 `X-Dummy-User-Id`만 사용하며 `users` 테이블에는 카카오 ID와 Refresh Token 해시 필드가 준비되어 있다.

## 선택지

1. 카카오 Access Token을 서비스 보호 API에도 직접 사용한다.
2. Backend가 카카오 인증 코드를 교환한 뒤 자체 Access/Refresh Token을 발급한다.
3. 서버 세션으로 로그인 상태를 유지한다.

## 제안

2번을 사용한다. Backend가 카카오 Authorization Code를 토큰으로 교환하고 `/v2/user/me`로 사용자를 식별한다. 서비스 Access Token은 짧은 수명의 HS256 JWT로 발급하고, Refresh Token은 예측 불가능한 opaque token으로 발급해 SHA-256 해시와 만료 시각만 DB에 저장한다. 갱신 시 Refresh Token을 회전하며 로그아웃 시 저장된 해시를 제거한다.

신규 사용자는 `ROLE_NO_INFO`로 생성하고 기존 온보딩 API가 학생·교사 역할을 확정한다. 개발 호환을 위해 더미 인증은 환경변수로만 유지한다.

## 결과와 영향

- 카카오 토큰이 내부 권한 토큰으로 확산되지 않는다.
- API는 `Authorization: Bearer` JWT로 인증한다.
- Refresh Token 원문은 DB와 로그에 저장하지 않는다.
- 현재는 단일 Refresh Token만 허용하므로 새 로그인이나 갱신은 이전 Token을 무효화한다.
- HS256 secret의 안전한 배포·교체 정책과 다중 기기 세션 지원은 추가 논의가 필요하다.

## 재검토 조건

- 다중 기기별 세션을 동시에 유지해야 하는 경우
- 비대칭 키나 별도 Authorization Server를 도입하는 경우
- 카카오 외 Provider가 추가되는 경우
