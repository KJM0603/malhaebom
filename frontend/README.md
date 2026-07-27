# frontend

React + TypeScript + Vite + styled-components 기반 FE 프로젝트.

## 준비물

- Node.js (npm 포함)

## 시작하기

```bash
npm install
npm run dev
```

기본 개발 서버: http://localhost:5173

## 스크립트

- `npm run dev`: 개발 서버 실행
- `npm run build`: 타입 체크 후 프로덕션 빌드
- `npm run preview`: 빌드 결과 미리보기
- `npm run lint`: oxlint 정적 분석
- `npm run format` / `npm run format:check`: Prettier 포맷 적용 / 확인

## 스타일링

전역 테마와 리셋 스타일은 `src/styles/` (`theme.ts`, `GlobalStyle.ts`)에 있다. 컴포넌트 스타일은 별도 CSS 파일 대신 `styled-components`로 작성한다.

## 에디터

VSCode 사용을 전제로 `.vscode/extensions.json`에 권장 확장(Prettier, oxlint, styled-components 문법 하이라이트)을 등록해 두었다. VSCode에서 프로젝트를 열면 확장 설치를 제안받는다.
