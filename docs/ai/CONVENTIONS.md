# 코딩 규칙과 현재 패턴

현재 코드에서 반복적으로 확인되는 패턴과 아직 통일되지 않은 영역을 구분한다.

## Git 커밋 규칙

### 커밋 형식

```text
<type>: <작업 내용> (#<issue number>)
```

예시:

```text
fix: API 오류 수정 (#123)
```

- 제목과 본문 사이에는 빈 줄을 둔다.
- 제목은 50자 이내를 우선하며, 최대 72자를 넘기지 않는다.
- 본문은 72자마다 줄바꿈한다.
- 이슈번호는 현재 Jira 작업에서 확인된 숫자를 사용하며 임의로 생성하지 않는다.

### 커밋 타입

- `feat`: 기능 추가
- `fix`: 버그 수정
- `docs`: README 등 문서 수정
- `test`: 테스트 코드 추가·수정
- `chore`: 빌드·설정·기타 작업
- `refactor`: 동작을 유지하는 코드 리팩터링

### 브랜치와 커밋의 연결

브랜치 이름은 `docs/ai/WORKFLOW.md`의 `S15P11A605-<TICKET-NUMBER>` 형식을 따른다. 현재 브랜치가 규칙에 맞지 않으면 티켓 번호를 추측해 커밋이나 문서에 넣지 않는다.

## PR과 Issue 문서 규칙

PDF Convention Rule은 PR 템플릿과 Issue 템플릿을 다음 GitHub 경로에 두는 예시를 포함한다.

```text
.github/PULL_REQUEST_TEMPLATE.md
.github/ISSUE_TEMPLATE.md
```

현재 저장소에서는 `.gitlab/merge_request_templates/Default.md`가 확인되고 위 GitHub 템플릿은 존재하지 않는다. 따라서 현재 플랫폼에서는 GitLab MR 템플릿을 사용하며, GitHub 템플릿 도입은 추가 논의 필요 사항이다.

PR에는 다음 내용을 포함한다.

- 작업 내용과 변경 목적
- 구현 또는 수정 세부사항
- 검증 결과
- 리뷰어에게 전달할 사항과 논의 사항
- 커밋 메시지·PR 제목·문서·테스트 체크리스트

Issue 템플릿을 새로 도입할 때는 문제 상황, 작업 내용, 참고 사항을 구분하고 작업 항목은 체크리스트로 작성한다. 제목에는 작업 유형을 표시할 수 있지만, 실제 플랫폼과 팀 합의가 확인되기 전에는 템플릿 파일을 임의로 추가하지 않는다.

## 현재 일관되게 확인되는 규칙

### Python

- FastAPI 앱은 모듈 수준의 `app` 객체를 생성한다.
- 함수에는 타입 힌트를 사용한다.
- 비동기 FastAPI endpoint는 `async def`로 작성되어 있다.
- 함수와 모듈에 설명용 docstring이 사용되어 있다.
- AI는 Pydantic schema 기반의 AI-001 공통 success/error envelope를 사용하며, GMS 전사 결과도 `TranscriptionResponse` schema로 제한한다. 오디오 입력은 recorder가 만든 private WAV artifact를 사용하고, GMS mock을 이용해 외부 네트워크 없이 검증한다.

### Java

- 패키지 루트는 `com.ssafy.MalhaeBom`이다.
- 애플리케이션 진입 클래스에는 `@SpringBootApplication`을 사용한다.
- Java toolchain은 17로 설정되어 있다.
- 테스트는 JUnit 5 기반 `@SpringBootTest` 형태로 작성되어 있다.

### Gradle

- 의존성과 빌드 설정은 `backend/build.gradle`에서 관리한다.
- 저장소에 포함된 Gradle Wrapper를 사용한다.

### FE (TypeScript/React)

- 패키지 매니저는 npm을 사용하며 `frontend/package-lock.json`으로 버전을 고정한다.
- 스타일링은 styled-components로 작성한다. 전역 스타일과 테마는 `frontend/src/styles/`에 둔다.
- 컴포넌트 파일에 인라인 CSS나 별도 CSS 파일 대신 `styled.xxx` 컴포넌트를 사용한다.
- Lint는 oxlint(`npm run lint`), 포맷은 Prettier(`npm run format`, `npm run format:check`)를 사용한다.
- VSCode 사용을 전제로 `frontend/.vscode/extensions.json`에 권장 확장을 등록한다. 개인 `settings.json`은 공유하지 않는다.
- Git hook은 husky로 관리한다. `.husky/`는 `frontend/` 아래 있지만 `core.hooksPath`는 저장소 전체에 적용되므로, FE 외 디렉터리에서 커밋해도 아래 훅이 실행된다.
  - `pre-commit`: `frontend`로 이동해 `lint-staged` 실행 (staged `*.{ts,tsx,js,jsx}` → oxlint --fix, prettier --write / `*.{json,css,md,html}` → prettier --write)
  - `commit-msg`: `frontend/commitlint.config.cjs` 기준으로 커밋 메시지 형식(`<type>: <내용> (#<issue>)`, type은 feat/fix/docs/test/chore/refactor)을 검사
  - `frontend`에서 `npm install`을 실행하면 `prepare` 스크립트가 훅을 다시 연결한다.
- Node 버전은 `frontend/.nvmrc`로 고정한다.
- `src/` 하위에 `api`, `components`, `constants`, `hooks`, `pages`, `styles`, `types`, `utils` 폴더 관례를 미리 만들어 두었다(현재는 `.gitkeep`만 있는 빈 폴더). 폴더 안 실제 구조·네이밍 규칙은 아직 정해지지 않았다.

## 현재 확인되지 않은 규칙

다음 계층이나 패턴은 현재 코드에 구현 예시가 없어 팀 표준으로 확정하지 않는다.

- Controller, Service, Repository의 세부 책임
- DTO와 Entity의 변환 방식
- 요청·응답 객체와 오류 응답 형식
- 예외 처리와 전역 예외 핸들러
- 로깅 포맷과 민감정보 마스킹 기준
- 트랜잭션 사용 기준
- WebSocket·WebRTC signaling 패턴
- AI 모델 로더와 pipeline 경계

## 새 기능 추가 시 원칙

- 기존 구현 패턴이 있는 경우 먼저 검색하고 같은 책임 경계를 따른다.
- 구현 예시가 없는 구조는 요구사항과 팀 결정 없이 임의로 표준화하지 않는다.
- API 계약, DB 스키마, 인증·권한, 외부 서비스 도입은 의사결정 또는 추가 논의를 거친다.
- 학생의 음성·STT·평가 데이터는 코드·fixture·로그에 직접 포함하지 않는다.
- 테스트는 합성·비식별 데이터를 사용하고, 가능한 순수 계산은 GPU와 외부 네트워크 없이 검증한다.

## 추가 논의 필요

- Python 포맷·정적 분석 도구와 설정
- Java 포맷·정적 분석 도구와 설정
- API 오류 응답 및 로깅 표준
- FE 컴포넌트·페이지 폴더 구조, 라우팅, 상태 관리, 테스트 전략
- WebRTC·STT의 모듈 경계와 테스트 전략
# STT recorder conventions (S15P11A605-212)

현재 recorder 입력은 Backend가 지정한 `recordingId`와 private WAV artifact이며 MinIO/`audio_key` 계약을 사용하지 않는다. 발언 순서는 Backend `stateVersion`과 `effectiveAt`으로 판단하고, token·raw audio·transcript 원문·GMS key는 로그에 남기지 않는다.
