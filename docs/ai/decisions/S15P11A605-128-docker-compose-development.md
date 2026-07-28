# 개발용 Docker Compose 통합 실행

- 상태: `제안`
- Jira 티켓: `S15P11A605-128`
- 관련 브랜치: `feat/S15P11A605-128-docker-docker-compose`
- 관련 Issue: `확인 필요`
- 관련 PR: `확인 필요`
- 결정일: `2026-07-27`
- 대체된 결정: `없음`
- 대체하는 결정: `없음`

## 배경

이 결정 이전 저장소에는 AI용 Dockerfile만 있고 FE와 Backend는 로컬 명령으로 각각 실행해야 했다. Backend에는 PostgreSQL JDBC 의존성이 선언되어 있으나 개발 환경의 datasource 설정과 PostgreSQL 실행 방법은 제공되지 않았다.

개발자가 저장소 루트에서 하나의 명령으로 현재 애플리케이션 서비스와 개발용 데이터베이스를 실행할 수 있도록 통합 실행 구성이 필요하다.

## 고려한 선택지

### 선택지 1: 개발용 Docker Compose

- 장점: FE HMR, AI reload, Backend 로그 확인 등 현재 개발 흐름을 유지한다.
- 장점: Java, Node.js, Python, PostgreSQL 실행 환경을 컨테이너로 통일한다.
- 단점: Windows bind mount와 Docker Desktop 성능·파일 감시 차이에 영향을 받을 수 있다.

### 선택지 2: 배포 유사 이미지와 reverse proxy

- 장점: 정적 FE와 Backend/AI 이미지를 운영 형태에 가깝게 검증할 수 있다.
- 단점: 현재 API 계약·인증·운영 네트워크 요구사항이 확정되지 않아 이번 티켓 범위를 넘어선다.

## 결정

선택지 1을 제안한다. `docker-compose.yaml`에 `frontend`, `backend`, `ai`, `postgres`를 정의하고, 각 애플리케이션은 개발 서버 또는 `bootRun`으로 실행한다.

PostgreSQL은 Backend 기동에 필요한 개발 인프라로 제공하며, 빈 volume 초기화 시 `data/schema.sql`을 실행한다. 초기 스키마는 제공하지만 migration과 persistence 정책은 이 결정으로 확정하지 않는다.

## 근거

- 현재 FE는 React + Vite 개발 서버를 사용한다.
- 현재 AI Dockerfile은 FastAPI health endpoint 실행을 지원한다.
- 현재 Backend는 Java 17과 Gradle Wrapper를 사용한다.
- Backend에는 Spring Data JPA와 PostgreSQL JDBC 의존성이 선언되어 있다.
- 운영용 HTTPS, STUN/TURN, 인증, API 계약은 현재 저장소에서 확정되지 않았다.

## 영향

- 루트에서 `docker compose up --build`로 네 서비스를 실행할 수 있다.
- 컨테이너 간 Backend-PostgreSQL 연결에는 `postgres` 서비스명을 사용한다.
- PostgreSQL 데이터는 named volume에 유지되며 `docker compose down -v`로 초기화할 수 있다.
- 운영 배포 구성이나 실제 데이터 보관 정책은 별도 결정으로 다룬다.

## 구현 시 주의사항

- `.env`에는 로컬 전용 값만 두고 커밋하지 않는다.
- 모델, 음성 파일, raw STT 데이터는 Docker build context에 포함하지 않는다.
- FE 이미지의 `npm ci`에서는 저장소 Git hook을 실행하지 않는다.
- Docker daemon이 실행되지 않은 환경에서는 Compose 정적 검증과 실제 실행 검증을 구분해 기록한다.

## 재검토 조건

- 운영 배포 이미지 또는 reverse proxy를 도입할 때
- Backend-AI API 계약이나 인증·권한 구조가 확정될 때
- PostgreSQL schema, migration, 데이터 보관 정책을 도입할 때
