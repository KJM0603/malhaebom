# 4일차 (7/16) - Docker와 배포 기본 개념

## 학습 주제

프로젝트를 실제 서버에서 안정적으로 실행하기 위해 필요한 Docker의 기본 개념, 컨테이너 기반 실행 방식, 그리고 배포 전체 흐름을 학습한다.

## 학습 이유

개발할 때는 내 컴퓨터에서 잘 실행되던 코드가 서버에서는 실행되지 않는 경우가 많다.

예를 들어 다음과 같은 차이가 생길 수 있다.

- Node.js 버전이 다름
- Java 버전이 다름
- 환경 변수가 설정되지 않음
- 필요한 패키지가 설치되어 있지 않음
- OS 환경이 다름
- 포트나 네트워크 설정이 다름

Docker는 이런 문제를 줄이기 위해 애플리케이션 실행 환경 자체를 하나의 이미지로 묶어서 관리하는 기술이다.

즉, 내 컴퓨터에서 실행되는 환경을 서버에서도 비슷하게 실행할 수 있게 도와준다.

## Docker란?

Docker는 애플리케이션과 실행에 필요한 환경을 함께 묶어서 컨테이너라는 단위로 실행할 수 있게 해주는 도구이다.

일반적으로 프로그램을 실행하려면 서버에 직접 Node.js, Java, DB, 라이브러리 등을 설치해야 한다.

하지만 Docker를 사용하면 애플리케이션 실행에 필요한 설정을 `Dockerfile`에 작성하고, 이를 기반으로 이미지를 만든 뒤 컨테이너로 실행할 수 있다.

```text
Dockerfile 작성
-> Docker image 생성
-> Docker container 실행
```

## Image와 Container

Docker를 이해할 때 가장 중요한 개념은 이미지와 컨테이너이다.

### Image

이미지는 애플리케이션을 실행하기 위한 설계도 또는 실행 패키지라고 볼 수 있다.

이미지 안에는 다음과 같은 정보가 들어갈 수 있다.

- 운영체제 기반 환경
- 실행할 언어 런타임
- 필요한 라이브러리
- 애플리케이션 코드
- 실행 명령어

예를 들어 React 앱이나 Spring Boot 서버를 실행하기 위한 환경을 이미지로 만들 수 있다.

### Container

컨테이너는 이미지를 실제로 실행한 상태이다.

비유하면 다음과 같다.

```text
Image = 실행 준비가 끝난 파일
Container = 그 이미지를 실제로 실행한 프로세스
```

하나의 이미지로 여러 개의 컨테이너를 만들 수도 있다.

```text
my-app-image
  -> container-1
  -> container-2
  -> container-3
```

## Docker를 사용하는 이유

### 1. 실행 환경을 통일할 수 있다

팀원마다 개발 환경이 다르더라도 Docker 이미지를 기준으로 실행하면 같은 환경에서 애플리케이션을 실행할 수 있다.

```text
A 팀원 컴퓨터
B 팀원 컴퓨터
배포 서버
```

모두 같은 Docker 이미지를 사용하면 환경 차이로 인한 오류를 줄일 수 있다.

### 2. 배포가 쉬워진다

서버에 직접 여러 프로그램을 설치하는 대신 Docker 이미지를 실행하면 된다.

```bash
docker run my-app
```

이렇게 실행할 수 있으므로 배포 과정이 단순해진다.

### 3. 여러 서비스를 분리해서 실행할 수 있다

실제 프로젝트에서는 보통 여러 서비스가 함께 동작한다.

예를 들어 우리 프로젝트를 생각하면 다음과 같이 나눌 수 있다.

```text
React 프론트엔드
Spring Boot 백엔드
WebSocket signaling 서버
Database
Redis
Nginx
```

Docker를 사용하면 각각을 독립적인 컨테이너로 실행할 수 있다.

## Dockerfile

`Dockerfile`은 Docker 이미지를 만들기 위한 설정 파일이다.

예를 들어 Node.js 서버를 Docker로 실행하려면 다음과 같은 흐름이 필요하다.

```dockerfile
FROM node:20

WORKDIR /app

COPY package.json package-lock.json ./

RUN npm install

COPY . .

EXPOSE 3000

CMD ["npm", "start"]
```

각 명령어의 의미는 다음과 같다.

| 명령어 | 의미 |
| --- | --- |
| `FROM` | 어떤 기본 이미지를 사용할지 지정 |
| `WORKDIR` | 컨테이너 내부 작업 폴더 지정 |
| `COPY` | 내 컴퓨터의 파일을 컨테이너 안으로 복사 |
| `RUN` | 이미지 생성 중 실행할 명령어 |
| `EXPOSE` | 컨테이너에서 사용할 포트 |
| `CMD` | 컨테이너가 실행될 때 실행할 명령어 |

## Docker 기본 명령어

자주 사용하는 Docker 명령어는 다음과 같다.

```bash
docker images
```

현재 내 컴퓨터에 있는 Docker 이미지 목록을 확인한다.

```bash
docker ps
```

현재 실행 중인 컨테이너 목록을 확인한다.

```bash
docker ps -a
```

종료된 컨테이너까지 모두 확인한다.

```bash
docker build -t my-app .
```

현재 폴더의 `Dockerfile`을 기준으로 `my-app`이라는 이미지를 만든다.

```bash
docker run -p 3000:3000 my-app
```

`my-app` 이미지를 컨테이너로 실행하고, 내 컴퓨터의 3000번 포트를 컨테이너의 3000번 포트와 연결한다.

```bash
docker logs 컨테이너ID
```

컨테이너 로그를 확인한다.

```bash
docker stop 컨테이너ID
```

실행 중인 컨테이너를 종료한다.

## 포트 연결 개념

Docker 컨테이너는 기본적으로 독립된 환경에서 실행된다.

그래서 컨테이너 안에서 3000번 포트로 서버가 실행되고 있어도, 내 컴퓨터나 외부에서 바로 접근할 수 없다.

이때 포트 연결이 필요하다.

```bash
docker run -p 8080:3000 my-app
```

이 명령어의 의미는 다음과 같다.

```text
내 컴퓨터 8080번 포트
-> 컨테이너 내부 3000번 포트
```

즉, 브라우저에서 `localhost:8080`으로 접속하면 컨테이너 내부의 3000번 서버로 연결된다.

## Docker Compose

실제 프로젝트에서는 컨테이너 하나만 실행하지 않는 경우가 많다.

예를 들어 백엔드와 DB를 함께 실행해야 한다.

```text
backend container
database container
redis container
```

이때 매번 `docker run` 명령어를 여러 번 입력하는 것은 번거롭다.

`docker-compose.yml` 파일을 사용하면 여러 컨테이너를 한 번에 정의하고 실행할 수 있다.

```yaml
services:
  backend:
    build: .
    ports:
      - "8080:8080"

  database:
    image: mysql:8
    environment:
      MYSQL_ROOT_PASSWORD: password
      MYSQL_DATABASE: app
    ports:
      - "3306:3306"
```

실행은 다음 명령어로 한다.

```bash
docker compose up
```

종료는 다음 명령어로 한다.

```bash
docker compose down
```

## 배포란?

배포는 개발한 애플리케이션을 사용자가 접근할 수 있는 서버 환경에 올리는 과정이다.

개발 중에는 보통 내 컴퓨터에서 실행한다.

```text
localhost:3000
localhost:8080
```

하지만 실제 사용자는 내 컴퓨터에 접속할 수 없기 때문에, 외부에서 접근 가능한 서버에 애플리케이션을 올려야 한다.

이 과정을 배포라고 한다.

## 일반적인 배포 흐름

배포 흐름은 보통 다음과 같다.

```text
코드 작성
-> Git commit
-> Git push
-> 서버에서 코드 받기
-> Docker image build
-> Docker container 실행
-> Nginx 연결
-> 도메인 연결
-> HTTPS 적용
```

조금 더 실제 프로젝트에 가깝게 보면 다음과 같다.

```text
React 앱 build
Spring Boot 서버 build
Docker image 생성
서버에서 container 실행
Nginx가 요청을 받아 frontend/backend로 전달
도메인과 HTTPS 설정
```

## Nginx의 역할

Nginx는 배포에서 자주 사용하는 웹 서버이다.

주요 역할은 다음과 같다.

- 정적 파일 제공
- 요청을 백엔드 서버로 전달
- 도메인 연결
- HTTPS 설정
- 여러 서버로 요청 분배

예를 들어 사용자가 다음 주소로 접속한다고 가정한다.

```text
https://example.com
```

Nginx는 요청을 받아서 상황에 따라 다른 서버로 전달할 수 있다.

```text
/example.com
  -> React frontend

/example.com/api
  -> Spring Boot backend

/example.com/ws
  -> WebSocket signaling server
```

## CI/CD

CI/CD는 배포 과정을 자동화하는 방식이다.

### CI

CI는 Continuous Integration의 약자이다.

코드가 push되었을 때 자동으로 다음 작업을 수행할 수 있다.

- 테스트 실행
- 빌드 확인
- 코드 품질 검사

### CD

CD는 Continuous Deployment 또는 Continuous Delivery의 약자이다.

빌드가 성공하면 자동으로 서버에 배포하는 과정이다.

예를 들어 GitLab CI나 GitHub Actions를 사용하면 다음과 같은 흐름을 만들 수 있다.

```text
Git push
-> 테스트 실행
-> Docker image build
-> 서버에 배포
-> 컨테이너 재시작
```

## 우리 프로젝트에 적용한다면

우리 프로젝트가 실시간 토론 서비스라면 배포 구조는 다음처럼 생각할 수 있다.

```text
사용자
  -> Nginx
    -> React frontend
    -> Spring Boot backend
    -> WebSocket signaling server
    -> Database
```

Docker 기준으로는 다음처럼 나눌 수 있다.

```text
frontend container
backend container
signaling container
database container
redis container
nginx container
```

처음부터 이 모든 것을 완벽하게 이해할 필요는 없다.

오늘은 다음 정도만 이해하면 충분하다.

```text
Docker는 실행 환경을 이미지로 묶는다.
이미지를 실행하면 컨테이너가 된다.
배포는 서버에서 이 컨테이너들을 실행하는 과정이다.
Nginx는 외부 요청을 적절한 서비스로 연결해준다.
CI/CD는 이 배포 과정을 자동화한다.
```

## 오늘 학습 요약

- Docker는 애플리케이션 실행 환경을 통일하기 위한 도구이다.
- Image는 실행 준비가 된 패키지이고, Container는 이미지를 실제로 실행한 상태이다.
- `Dockerfile`은 이미지를 만들기 위한 설정 파일이다.
- `docker build`로 이미지를 만들고, `docker run`으로 컨테이너를 실행한다.
- 여러 컨테이너를 함께 실행할 때는 Docker Compose를 사용한다.
- 배포는 애플리케이션을 외부 사용자가 접근 가능한 서버에 올리는 과정이다.
- Nginx는 요청을 프론트엔드, 백엔드, WebSocket 서버 등으로 연결하는 역할을 한다.
- CI/CD는 테스트, 빌드, 배포 과정을 자동화하는 흐름이다.

## 회고

오늘은 Docker가 왜 필요한지, 컨테이너가 무엇인지, 배포가 어떤 흐름으로 이루어지는지 정리했다.

지금은 Dockerfile이나 docker-compose 설정을 완벽히 작성하는 것보다, 애플리케이션 실행 환경을 이미지로 묶고 서버에서 컨테이너로 실행한다는 큰 흐름을 이해하는 것이 중요하다.

이후에는 간단한 서버를 직접 Dockerfile로 이미지화하고, `docker compose`로 프론트엔드, 백엔드, DB를 함께 실행하는 실습으로 이어가면 좋을 것 같다.
