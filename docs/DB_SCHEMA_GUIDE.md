# 데이터베이스 스키마 구성 가이드

## 기준 원본

이 프로젝트의 PostgreSQL 스키마 기준 원본은 `data/schema.sql`이다. Docker·공유·서버 환경은 이 파일로 빈 데이터베이스를 최초 구성하고 JPA `validate`를 사용한다. 개인 로컬 환경은 빠른 반복 개발을 위해 JPA `create`로 동등한 논리 구조를 생성할 수 있다.

JPA Entity는 애플리케이션 매핑을 담당한다. Backend의 공통 기본 설정은 DB 스키마에 관여하지 않는 다음 값이다.

```properties
spring.jpa.hibernate.ddl-auto=none
```

개인 로컬 프로필은 `create`로 덮어쓰고, Docker·공유·서버 환경은 `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`를 명시적으로 주입한다.

`validate`는 테이블과 주요 컬럼 매핑을 검사하지만 FK, DB 기본값, CHECK 제약조건, 인덱스까지 완전히 비교하지 않는다. 해당 항목은 `data/schema.sql`에서 관리한다.

## 공통 원칙

- `data/schema.sql`은 빈 데이터베이스에 최초 1회만 실행한다.
- JPA의 `create`, `create-drop`, `update`를 공유·서버 환경에서 사용하지 않는다. 개인 로컬 환경은 `application-local.properties`의 `create` 설정으로 Entity 기반 스키마를 매번 재생성한다.
- 이미 데이터가 있는 DB에 전체 `schema.sql`을 다시 실행하지 않는다.
- 스키마 변경이 필요하면 기존 파일을 즉시 덮어 실행하지 않고 데이터 보존 방법과 migration 도입 여부를 먼저 결정한다.
- 실제 비밀번호는 저장소에 기록하지 않고 환경변수 또는 배포 환경의 비밀 저장소로 주입한다.
- Backend는 PostgreSQL 관리자 계정이 아닌 애플리케이션 전용 계정 `malhaebom`으로 접속한다.
- DB 사용자와 DB 생성은 PostgreSQL 관리자 권한으로 수행하고, 애플리케이션에는 관리자 비밀번호를 제공하지 않는다.

## 최초 실행 순서

공유·서버 환경에서는 다음 순서를 따른다. 개인 로컬 환경은 사용자와 빈 DB를 만든 뒤 `application-local.properties`의 JPA `create`로 테이블을 생성할 수 있다.

1. PostgreSQL 16 서버를 설치하고 실행한다.
2. PostgreSQL 관리자 계정으로 서버에 접속한다.
3. 애플리케이션 전용 사용자 `malhaebom`과 DB `malhaebom`을 생성한다.
4. 전용 사용자로 접속되는지 확인한다.
5. 빈 DB에 `data/schema.sql`을 한 번 실행한다.
6. Backend를 `ddl-auto=validate`로 실행한다.

## Windows 로컬 서버 접속과 사용자 생성

### pgAdmin으로 서버 접속

pgAdmin 왼쪽의 `Servers`에 설치된 PostgreSQL 서버가 보이면 더블 클릭하고, 설치할 때 설정한 `postgres` 관리자 비밀번호를 입력한다.

서버가 보이지 않으면 `Servers`를 우클릭한 뒤 `Register` → `Server...`에서 등록한다.

`General` 탭:

```text
Name: Local PostgreSQL 16
```

`Connection` 탭:

```text
Host name/address: localhost
Port: 5432
Maintenance database: postgres
Username: postgres
Password: <설치할 때 설정한 postgres 관리자 비밀번호>
```

연결 후 `postgres` DB를 선택하고 `Tools` → `Query Tool`을 연다.

### psql로 관리자 접속

PostgreSQL 16 기본 설치 경로를 사용한다면 PowerShell에서 다음과 같이 접속할 수 있다.

```powershell
& "C:\Program Files\PostgreSQL\16\bin\psql.exe" `
  -X `
  -h localhost `
  -p 5432 `
  -U postgres `
  -d postgres
```

비밀번호 입력 프롬프트에는 설치할 때 설정한 `postgres` 관리자 비밀번호를 입력한다.

### 애플리케이션 사용자와 DB 생성

관리자 접속 상태에서 다음 SQL을 각각 실행한다. `<강한 로컬 비밀번호>`는 실제 값으로 바꾸며 저장소에 기록하지 않는다.

```sql
CREATE USER malhaebom WITH PASSWORD '<강한 로컬 비밀번호>';
```

```sql
CREATE DATABASE malhaebom OWNER malhaebom;
```

이미 같은 이름의 사용자나 DB가 있다면 다시 생성하지 않는다. 현재 목록은 다음 명령으로 확인할 수 있다.

```sql
\du malhaebom
\l malhaebom
```

psql 종료:

```sql
\q
```

### 전용 사용자 접속 확인

```powershell
& "C:\Program Files\PostgreSQL\16\bin\psql.exe" `
  -X `
  -h localhost `
  -p 5432 `
  -U malhaebom `
  -d malhaebom `
  -c "SELECT current_database(), current_user;"
```

다음 값이 조회되어야 한다.

```text
current_database: malhaebom
current_user: malhaebom
```

## Windows 로컬 PostgreSQL 구성

### JPA Entity로 생성

개인 로컬 개발은 `application-local.properties`의 다음 설정을 사용한다.

```properties
spring.jpa.hibernate.ddl-auto=create
```

Backend를 실행하면 JPA Entity를 기준으로 ERD v1.5의 18개 테이블과 22개 FK를 생성한다.

```powershell
cd backend
$env:SPRING_PROFILES_ACTIVE="local"
.\gradlew.bat bootRun
```

`create`는 실행할 때마다 기존 로컬 테이블과 데이터를 삭제한다. JPA 생성 결과는 ERD의 테이블·컬럼·FK·UNIQUE·기본값·시간 정밀도·CHECK 구조를 반영하지만, PK 제약조건 이름이나 복합 PK 컬럼 순서 같은 물리적 표현은 `schema.sql`과 다를 수 있다.

### schema.sql로 직접 생성

사용자와 빈 DB를 만든 다음 저장소 루트에서 `schema.sql`을 한 번 적용한다.

```powershell
$env:PGPASSWORD="<malhaebom 사용자 비밀번호>"

& "C:\Program Files\PostgreSQL\16\bin\psql.exe" `
  -X `
  -h localhost `
  -p 5432 `
  -U malhaebom `
  -d malhaebom `
  -v ON_ERROR_STOP=1 `
  -f data\schema.sql

Remove-Item Env:PGPASSWORD
```

이 방식으로 생성한 스키마를 유지하려면 로컬 프로필의 `ddl-auto`를 `validate`로 바꾼 뒤 Backend를 실행한다.

```powershell
cd backend
$env:SPRING_PROFILES_ACTIVE="local"
.\gradlew.bat bootRun
```

`Started MalhaeBomApplication`이 출력되면 PostgreSQL 연결과 JPA 스키마 검증이 통과한 것이다.

## Linux 또는 서버 PostgreSQL 최초 구성

### PostgreSQL 관리자 접속

PostgreSQL이 Backend와 같은 Linux 서버에 설치된 경우 서버에 SSH로 접속한 뒤 OS의 `postgres` 계정으로 관리 콘솔을 연다.

```bash
sudo -u postgres psql --dbname=postgres
```

관리형 PostgreSQL이나 별도 DB 서버를 사용한다면 공급자가 제공한 관리자 호스트·포트·계정으로 접속한다.

```bash
psql \
  --host='<admin-db-host>' \
  --port='5432' \
  --username='<admin-user>' \
  --dbname='postgres'
```

### 애플리케이션 사용자와 DB 생성

관리자 콘솔에서 다음 SQL을 각각 실행한다.

```sql
CREATE USER malhaebom WITH PASSWORD '<배포 환경의 강한 비밀번호>';
```

```sql
CREATE DATABASE malhaebom OWNER malhaebom;
```

애플리케이션 계정에는 PostgreSQL superuser, DB 생성, 사용자 생성 권한을 부여하지 않는다. `malhaebom` DB의 소유권만으로 `schema.sql`을 적용하는 데 필요한 권한을 제공한다.

### 네트워크 접속 원칙

- DB 포트 `5432`를 인터넷 전체에 공개하지 않는다.
- Backend 서버 또는 승인된 사설 네트워크에서만 DB에 접근하도록 방화벽과 `pg_hba.conf`를 제한한다.
- 원격 관리가 필요하면 승인된 VPN, 사설망 또는 SSH 터널을 사용한다.
- `SPRING_DATASOURCE_URL`의 `<db-host>`에는 Backend에서 실제로 접근 가능한 내부 주소를 사용한다.

### 전용 사용자 접속 확인

```bash
PGPASSWORD='<password>' psql \
  --host='<db-host>' \
  --port='5432' \
  --username='malhaebom' \
  --dbname='malhaebom' \
  --command='SELECT current_database(), current_user;'
```

### 초기 스키마 적용

전용 사용자 접속을 확인한 뒤 저장소 루트에서 실행한다.

```bash
PGPASSWORD='<password>' psql \
  --host='<db-host>' \
  --port='5432' \
  --username='malhaebom' \
  --dbname='malhaebom' \
  --set=ON_ERROR_STOP=1 \
  --file='data/schema.sql'
```

Backend에는 다음 환경변수를 주입한다.

```text
SPRING_DATASOURCE_URL=jdbc:postgresql://<db-host>:5432/malhaebom
SPRING_DATASOURCE_USERNAME=malhaebom
SPRING_DATASOURCE_PASSWORD=<password>
SPRING_JPA_HIBERNATE_DDL_AUTO=validate
```

## Docker Compose 최초 구성

`data/Dockerfile`은 `data/schema.sql`을 `/docker-entrypoint-initdb.d/01-schema.sql`로 복사한다. PostgreSQL 공식 이미지가 빈 `postgres_data` volume을 초기화할 때 한 번만 실행한다.

```powershell
docker compose up --build -d postgres backend
docker compose logs --tail=100 postgres
docker compose logs --tail=100 backend
```

기존 volume을 유지한 채 컨테이너만 재시작하면 `schema.sql`은 다시 실행되지 않고 데이터가 유지된다.

```powershell
docker compose down
docker compose up -d
```

다음 명령은 로컬 개발 DB 데이터를 모두 삭제한다. 공유·서버 환경에서는 실행하지 않는다.

```powershell
docker compose down -v
docker compose up --build -d
```

## 검증

테이블 목록:

```sql
SELECT tablename
FROM pg_catalog.pg_tables
WHERE schemaname = 'public'
ORDER BY tablename;
```

현재 ERD v1.5 기준으로 18개 테이블이 조회되어야 한다.

Backend 검증은 `ddl-auto=validate` 상태에서 수행한다. 다음 오류는 DB 초기화가 누락되었거나 Entity와 스키마가 다른 상태를 의미한다.

```text
Schema validation: missing table [...]
Schema validation: missing column [...]
Schema validation: wrong column type [...]
```

## 현재 범위와 후속 변경

현재는 별도 migration 도구를 도입하지 않고 초기 `schema.sql`만 관리한다. 추가 배포에서 기존 데이터를 유지한 채 테이블·컬럼·제약조건을 변경해야 한다면 Flyway 또는 Liquibase 도입을 별도 기술 의사결정으로 검토한다.

ERD에 일반 조회용 인덱스가 정의되어 있지 않으므로 현재는 PK와 UNIQUE 제약조건으로 생성되는 인덱스만 사용한다. 일반 인덱스는 실제 API 조회 쿼리와 실행 계획을 확인한 후 추가한다.
