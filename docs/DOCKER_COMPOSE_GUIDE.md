# Docker Compose로 전체 서비스 실행하기

이 문서는 Docker를 처음 사용하는 팀원이 저장소의 서비스를 한 번에 실행하고, 실행된 서비스에 접속하며, 문제가 생겼을 때 기본적인 확인을 할 수 있도록 설명한다.

이 문서의 모든 명령은 저장소 루트 디렉터리에서 실행한다. 저장소 루트는 `docker-compose.yaml`, `.env.example`, `AI/`, `backend/`, `frontend/`가 함께 보이는 위치다.

## 1. 먼저 알아둘 개념

### Docker란?

Docker는 프로그램을 실행하는 데 필요한 환경을 하나의 독립된 공간에 담아 실행하는 도구다. 그래서 팀원마다 Java, Node.js, Python 버전이 달라도 같은 실행 환경을 사용할 수 있다.

### Docker Compose란?

이 프로젝트는 FE, Backend, AI, PostgreSQL을 각각 별도의 컨테이너로 실행한다. Docker Compose는 이 컨테이너들을 한 번에 만들고, 시작하고, 종료하는 도구다.

실행 구성은 다음과 같다.

| 서비스 | 역할 | 컨테이너 내부 포트 | 브라우저·호스트 접속 주소 |
| --- | --- | ---: | --- |
| `frontend` | React + Vite 개발 서버 | 5173 | `http://localhost:5173` |
| `backend` | Spring Boot API 서버 | 8080 | `http://localhost:8080` |
| `ai` | FastAPI AI 서버 | 8000 | `http://localhost:8000` |
| `postgres` | Backend가 사용하는 PostgreSQL | 5432 | `localhost:5432` 또는 DB 도구 |
| `livekit` | 로컬 LiveKit SFU | 7880, 7881, 7882/udp | `ws://${LIVEKIT_NODE_IP}:7880` |

일반적인 개발에서는 브라우저로 `frontend`에 접속한다. FE가 Backend나 AI를 호출할 때는 호스트 기준 주소를 사용하고, Backend 컨테이너가 PostgreSQL에 연결할 때는 컨테이너 네트워크 주소인 `postgres:5432`를 사용한다.

## 2. 실행 전 준비

### Docker Desktop 설치 및 실행

Windows와 macOS에서는 Docker Desktop을 설치한 뒤 실행한다. Docker Desktop이 실행되지 않으면 Compose 명령을 입력해도 `Docker daemon is not running`과 비슷한 오류가 발생한다.

설치 여부를 확인한다.

```bash
docker --version
docker compose version
docker info
```

`docker info`가 서버 정보를 출력하면 Docker daemon까지 정상적으로 실행된 상태다. `Cannot connect to the Docker daemon` 오류가 나오면 Docker Desktop을 먼저 실행한다.

### 저장소 루트로 이동

Windows PowerShell:

```powershell
cd C:\path\to\S15P11A605
```

macOS/Linux:

```bash
cd /path/to/S15P11A605
```

다음 파일과 디렉터리가 보이는지 확인한다.

```text
docker-compose.yaml
.env.example
AI/
backend/
frontend/
```

### 환경변수 준비

현재 구성은 `.env.example`의 기본값만으로 실행할 수 있다. 실제 로컬 설정을 따로 관리하고 싶다면 다음처럼 `.env`를 복사한다.

Windows PowerShell:

```powershell
Copy-Item .env.example .env
```

macOS/Linux:

```bash
cp .env.example .env
```

`.env`는 Git에 커밋하지 않는다. 특히 실제 비밀번호나 운영 환경 값을 넣지 않는다.

기본 포트와 PostgreSQL 설정은 다음과 같다.

```text
POSTGRES_DB=malhaebom
POSTGRES_USER=malhaebom
POSTGRES_PASSWORD=malhaebom-local
POSTGRES_PORT=5432
BACKEND_PORT=8080
AI_PORT=8000
FRONTEND_PORT=5173
```

## 3. 전체 서비스 시작하기

### 처음 실행하거나 Dockerfile이 변경된 경우

저장소 루트에서 다음 명령을 실행한다.

```bash
docker compose up --build
```

처음 실행하면 다음 작업이 진행된다.

1. `postgres:16-alpine`, Java 17, Node 24, Python 3.12 기반 이미지를 준비한다.
2. FE, Backend, AI 이미지를 빌드한다.
3. PostgreSQL 컨테이너를 시작하고 healthcheck를 수행한다.
4. PostgreSQL과 Redis가 준비되면 Backend를 시작한다.
5. 로컬 LiveKit SFU를 7880/7881/7882 포트로 시작한다.
6. AI recorder는 LiveKit에서 audio를 직접 수신하므로 별도 storage service를 시작하지 않는다.
7. FE 개발 서버를 시작한다.

처음에는 Gradle과 npm 의존성 다운로드 때문에 시간이 걸릴 수 있다. 오류가 없으면 터미널에 각 서비스의 실행 로그가 계속 출력된다.

### 터미널을 계속 사용하고 싶은 경우

`-d` 옵션을 사용하면 백그라운드에서 실행된다.

```bash
docker compose up --build -d
```

실행 후 컨테이너 상태를 확인한다.

```bash
docker compose ps
```

정상적인 상태는 다음과 비슷하다.

```text
frontend   Up
backend    Up
ai         Up (healthy)
postgres   Up (healthy)
livekit    Up
```

Backend에는 별도 health endpoint가 아직 없으므로 `Up`으로 확인하고, 최종 기동 여부는 Backend 로그의 `Started MalhaeBomApplication` 문장으로 확인한다.

## 4. 실행된 서비스에 접속하기

### FE 접속

브라우저에서 다음 주소를 연다.

```text
http://localhost:5173
```

React + Vite 초기 화면이 보이면 FE 컨테이너와 Vite 개발 서버가 정상적으로 실행된 것이다.

### Backend 접속

Backend 주소는 다음과 같다.

```text
http://localhost:8080
```

Backend에는 개발용 사용자 식별과 그룹 API가 제공된다. API를 사용하려면 `X-Dummy-User-Id` 헤더를 요청에 넣는다. 루트 주소가 `401 Unauthorized`를 반환해도 서버가 실행되지 않은 것이 아니다. Backend 로그에서 다음 내용을 확인하는 것이 더 정확하다.

```bash
docker compose logs --tail=100 backend
```

다음과 같은 로그가 있으면 Backend가 실행된 상태다.

```text
Started MalhaeBomApplication
Tomcat initialized with port 8080
HikariPool ... Start completed
```

### Swagger에서 더미 사용자로 그룹 사용하기

Swagger UI를 연다.

```text
http://localhost:8080/swagger-ui.html
```

개발용 더미 사용자는 `user_id=1` 교사와 `user_id=2` 학생이다. 새 DB에서는 두 사용자 모두 온보딩 전 상태이므로, 처음 한 번씩 온보딩해야 한다.

Swagger가 요청마다 `X-Dummy-User-Id` 헤더를 자동으로 넣도록 설정되어 있다. Swagger UI 오른쪽 위의 `Authorize`를 클릭하고 `dummyUser` 입력란에 사용자 ID만 입력한다. `1`을 입력하면 교사 요청, `2`를 입력하면 학생 요청이 된다.

먼저 `dummyUser`에 `1`을 입력한 뒤 `POST /api/onboarding`에 다음 요청을 보내 교사로 온보딩한다.

```text
X-Dummy-User-Id: 1
```

```json
{
  "realName": "개발 교사",
  "profileImageId": 1,
  "role": "TEACHER",
  "teacherInviteCode": "TCH01"
}
```

1. `Authorize`에서 `dummyUser` 값을 `1`로 설정하고 `Authorize` 버튼을 누른다.
2. `POST /api/groups`를 실행하고 응답의 `data.inviteCode`를 복사한다.
3. `Authorize`를 다시 열어 `dummyUser` 값을 `2`로 바꾼 뒤 다시 승인한다.
4. 학생 사용자 `2`로 `POST /api/onboarding`을 실행한다. 학생 온보딩에서는 `teacherInviteCode`를 생략한다.
5. `POST /api/groups/join`에 복사한 초대코드를 넣어 가입한다.

Swagger의 `Authorize` 값을 다시 `1` 또는 `2`로 바꾸면 이후 요청자의 역할을 교사와 학생 사이에서 전환할 수 있다. 요청 화면에 헤더를 직접 추가하지 않아도 Swagger가 `X-Dummy-User-Id`를 전송한다.

현재 헤더 인증은 OAuth 연동 전 개발용 기능이며, 회원가입·운영용 사용자 인증은 아직 제공하지 않는다.

### AI 접속

AI 서버의 기본 주소:

```text
http://localhost:8000
```

FastAPI 문서:

```text
http://localhost:8000/docs
```

상태 확인:

```text
http://localhost:8000/health
```

정상 응답은 다음과 같다.

```json
{"status":"ok"}
```

PowerShell에서 확인하려면 다음을 실행한다.

```powershell
Invoke-WebRequest -UseBasicParsing http://localhost:8000/health
```

macOS/Linux에서는 다음을 사용할 수 있다.

```bash
curl http://localhost:8000/health
```

### PostgreSQL 접속

PostgreSQL은 브라우저로 접속하는 서비스가 아니다. 현재 스키마 기준은 Backend JPA Entity이며 Docker 외 환경의 초기화와 검증 절차는 [`DB_SCHEMA_GUIDE.md`](./DB_SCHEMA_GUIDE.md)를 참고한다. DBeaver, DataGrip, IntelliJ Database 도구 등을 사용할 때 다음 값을 사용한다.

| 항목 | 값 |
| --- | --- |
| Host | `localhost` |
| Port | `5432` |
| Database | `malhaebom` |
| Username | `malhaebom` |
| Password | `.env`의 `POSTGRES_PASSWORD` 값 |

Backend 컨테이너에서 PostgreSQL에 연결할 때는 `localhost`가 아니라 다음 주소를 사용한다.

```text
postgres:5432
```

`localhost`는 현재 컨테이너 자신을 의미하기 때문에 Backend 설정에 `localhost:5432`를 넣으면 PostgreSQL에 연결되지 않는다.

## 5. 로그와 상태 확인

전체 서비스 상태:

```bash
docker compose ps
```

특정 서비스의 최근 로그:

```bash
docker compose logs --tail=100 frontend
docker compose logs --tail=100 backend
docker compose logs --tail=100 ai
docker compose logs --tail=100 postgres
```

로그를 계속 보고 싶을 때:

```bash
docker compose logs -f backend
```

`Ctrl+C`는 로그 화면만 종료한다. 백그라운드 컨테이너를 종료하려면 별도로 `docker compose down`을 실행한다.

서비스 하나만 다시 시작:

```bash
docker compose restart backend
docker compose restart ai
docker compose restart frontend
```

## 6. 소스 코드 변경 반영

FE와 AI는 소스 디렉터리가 컨테이너에 연결되어 있다.

- FE 파일을 저장하면 Vite HMR이 변경 사항을 반영한다.
- AI Python 파일 변경은 recorder manager의 세션 상태 보존을 위해 컨테이너 재시작 후 반영한다. Compose AI는 Uvicorn reload를 사용하지 않는다.
- Backend도 소스가 연결되어 있지만 Gradle 컴파일과 Spring DevTools 재시작이 필요할 수 있다. 반영되지 않으면 `docker compose restart backend`를 실행한다.

다음 변경 후에는 이미지를 다시 빌드한다.

- `Dockerfile` 변경
- `package.json` 또는 `package-lock.json` 변경
- `requirements.txt` 변경
- `build.gradle` 또는 Gradle 설정 변경

```bash
docker compose up --build -d
```

## 7. 서비스 종료와 데이터 초기화

### 컨테이너만 종료

PostgreSQL 데이터는 유지된다.

```bash
docker compose down
```

나중에 다시 시작하면 기존 PostgreSQL volume을 그대로 사용한다.

### PostgreSQL까지 초기화

다음 명령은 named volume을 삭제한다. 개발 DB의 데이터가 모두 삭제되므로 정말 초기화해야 할 때만 실행한다.

```bash
docker compose down -v
```

초기화 후 다시 시작하면 빈 PostgreSQL 데이터베이스가 새로 만들어진다.

## 8. 포트 충돌 해결

다음과 같은 오류가 나오면 해당 포트를 이미 다른 프로그램이 사용하고 있는 것이다.

```text
Bind for 0.0.0.0:8080 failed: port is already allocated
```

`.env`의 호스트 포트를 다른 번호로 바꾼다. 컨테이너 내부 포트는 변경하지 않는다.

예를 들어 Backend 포트를 바꾸려면:

```text
BACKEND_PORT=8081
```

그 후 다시 시작한다.

```bash
docker compose up --build -d
```

이 경우 Backend 접속 주소는 다음처럼 바뀐다.

```text
http://localhost:8081
```

FE의 `5173`, AI의 `8000`, PostgreSQL의 `5432`도 같은 방식으로 변경할 수 있다.

## 9. 자주 발생하는 문제

### `Cannot connect to the Docker daemon`

Docker Desktop이 실행 중인지 확인하고 다음 명령으로 다시 확인한다.

```bash
docker info
```

### Backend가 바로 실행되지 않는다

첫 실행에는 Gradle 배포본과 Maven 의존성을 다운로드한다. 먼저 로그를 확인한다.

```bash
docker compose logs -f backend
```

네트워크가 불안정해 다운로드가 실패했다면 Docker Desktop의 네트워크 연결을 확인한 뒤 다시 실행한다.

```bash
docker compose up --build -d
```

### FE 또는 AI가 접속되지 않는다

컨테이너 상태와 로그를 순서대로 확인한다.

```bash
docker compose ps
docker compose logs --tail=100 frontend
docker compose logs --tail=100 ai
```

상태가 `Exited`라면 로그의 마지막 오류를 확인한다. 포트 충돌이면 `.env`의 포트를 변경한다.

### 코드 변경이 화면이나 서버에 반영되지 않는다

먼저 컨테이너를 재시작한다.

```bash
docker compose restart frontend
docker compose restart ai
```

의존성 파일을 바꾼 경우에는 재빌드해야 한다.

```bash
docker compose up --build -d
```

### DB 연결 오류가 계속된다

PostgreSQL이 healthy인지 확인한다.

```bash
docker compose ps
docker compose logs --tail=100 postgres
```

개발 데이터가 삭제되어도 괜찮은 경우에만 DB를 초기화한다.

```bash
docker compose down -v
docker compose up --build -d
```

## 10. 팀원의 일상적인 사용 순서

매일 개발을 시작할 때:

```bash
docker compose up -d
docker compose ps
```

브라우저에서 다음 주소를 연다.

```text
http://localhost:5173
```

문제가 있을 때는 해당 서비스 로그를 확인한다.

```bash
docker compose logs -f frontend
docker compose logs -f backend
docker compose logs -f ai
docker compose logs -f livekit
```

개발을 마치면 컨테이너를 종료한다.

```bash
docker compose down
```

다음 날 다시 `docker compose up -d`를 실행해 이어서 작업한다. 일반적인 종료에는 `-v`를 붙이지 않는다.

## 11. 현재 구성에서 지원하지 않는 것

현재 AI 서비스는 FastAPI health/recorder/STT/evaluation API를 제공한다. recorder는 LiveKit microphone audio를 직접 받아 transcript별 private WAV를 GMS Whisper로 전달한다. Backend의 개발용 token API와 Frontend `/dev/livekit` 페이지를 통해 로컬 LiveKit 직접 연결을 테스트할 수 있다. 다만 다음 기능은 이 Compose 문서의 실행만으로 제공되지 않는다.

- 로컬 Whisper 모델을 이용한 STT
- durable 작업 큐와 서버 재시작 후 job 복구
- 기존 `/rooms/:roomId/debate` 화면의 실제 WebRTC 음성 수집 및 LiveKit 통합
- 운영용 토론방 권한 검증을 포함한 LiveKit token API
- FE-Backend 또는 FE-AI 실제 API 연동
- 운영용 HTTPS, STUN/TURN, reverse proxy
- 운영 환경용 비밀번호와 데이터 보관 정책

이 기능들이 추가되면 Compose 환경변수, 포트, 네트워크, healthcheck, 실행 방법을 함께 갱신해야 한다.
# STT recorder update (S15P11A605-212)

현재 Compose에는 `frontend`, `backend`, `ai`, `postgres`, `redis`, `livekit`만 포함한다. AI recorder는 LiveKit에서 발언자별 audio를 직접 수신해 private temporary WAV를 만들며 object storage, seed service, `audio_key`, public audio URL을 사용하지 않는다. AI는 단일 recorder manager 수명주기를 보존하기 위해 `uvicorn --reload` 없이 실행한다. RTC SDK는 `livekit==1.1.13`으로 고정하며, Backend의 35초 read timeout이 AI의 30초 READY timeout보다 길도록 기본값을 맞춘다. PostgreSQL 스키마 기준은 Backend JPA Entity이며 [`DB_SCHEMA_GUIDE.md`](./DB_SCHEMA_GUIDE.md)를 따른다.
