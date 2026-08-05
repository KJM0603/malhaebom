# 데이터베이스 스키마 구성 가이드

## 기준 원본

이 프로젝트의 PostgreSQL 스키마 기준 원본은 **Backend의 JPA Entity**다. 모든 환경은 Entity를 기준으로 스키마를 생성하며, 별도의 초기화 SQL 파일은 두지 않는다.

이전에는 `data/schema.sql`이 기준 원본이었으나 Entity와의 이중 관리로 스키마가 어긋나는 문제가 있어 제거했다.

Backend의 공통 기본 설정은 DB 스키마에 관여하지 않으며, 환경변수로 덮어쓸 수 있다.

```properties
spring.jpa.hibernate.ddl-auto=${SPRING_JPA_HIBERNATE_DDL_AUTO:none}
```

환경별 값은 다음과 같다.

| 환경 | 설정 위치 | 값 |
| --- | --- | --- |
| 개인 로컬 프로필 | `application-local.properties` | `create` |
| 로컬 Docker Compose | `docker-compose.yaml` | `update` |
| dev 서버 | `docker-compose.dev.yml` | `update` |
| 운영 서버 | `docker-compose.prod.yml` | `none` (`DDL_AUTO_OVERRIDE`로 최초 1회만 `update`) |

## 공통 원칙

- 스키마는 JPA Entity에서만 생성한다. 별도의 초기화 SQL 파일을 새로 만들지 않는다.
- 운영 환경의 평상시 값은 `none`이며, 빈 DB에 스키마를 처음 만들 때만 `DDL_AUTO_OVERRIDE=update`로 1회 기동한다.
- `create`와 `create-drop`은 기동할 때마다 데이터를 삭제하므로 개인 로컬 환경에서만 사용한다.
- `update`는 컬럼·테이블 추가만 반영하고 컬럼 삭제나 타입 변경은 반영하지 않는다. 기존 데이터를 유지한 채 파괴적 변경이 필요하면 migration 도입 여부를 먼저 결정한다.
- 실제 비밀번호는 저장소에 기록하지 않고 환경변수 또는 배포 환경의 비밀 저장소로 주입한다.
- Backend는 PostgreSQL 관리자 계정이 아닌 애플리케이션 전용 계정 `malhaebom`으로 접속한다.
- DB 사용자와 DB 생성은 PostgreSQL 관리자 권한으로 수행하고, 애플리케이션에는 관리자 비밀번호를 제공하지 않는다.

## STT recorder 컬럼 rollout

`S15P11A605-212`는 `debate_transcript`에 녹음·전사 상태 컬럼을 추가한다. 새 DB와 로컬 Compose는 Entity 및 `ddl-auto=update`로 반영되지만, 기존 DB를 `ddl-auto=none` 또는 `validate`로 실행하는 환경은 Backend 배포 전에 스키마 변경이 필요하다.

현재 저장소에는 migration 도구가 없으므로 운영 담당자는 배포 창에서 아래 변경을 적용하거나, 검증된 백업을 만든 뒤 `DDL_AUTO_OVERRIDE=update`로 Backend를 한 번 기동한다.

```sql
ALTER TABLE debate_transcript ADD COLUMN IF NOT EXISTS transcription_status VARCHAR(32);
ALTER TABLE debate_transcript ADD COLUMN IF NOT EXISTS recording_id VARCHAR(128);
ALTER TABLE debate_transcript ADD COLUMN IF NOT EXISTS recording_failure_code VARCHAR(64);
ALTER TABLE debate_transcript ADD COLUMN IF NOT EXISTS recording_deadline TIMESTAMP;
ALTER TABLE debate_transcript ADD COLUMN IF NOT EXISTS transcription_attempt INTEGER;
ALTER TABLE debate_transcript ADD COLUMN IF NOT EXISTS transcription_job_id VARCHAR(128);
ALTER TABLE debate_transcript ADD COLUMN IF NOT EXISTS transcription_language VARCHAR(16);
ALTER TABLE debate_transcript ADD COLUMN IF NOT EXISTS transcription_model VARCHAR(64);

UPDATE debate_transcript
SET transcription_status = 'PENDING'
WHERE transcription_status IS NULL;
```

애플리케이션은 rollout 중 기존 `NULL` 상태를 `PENDING`으로 취급한다. 컬럼 반영 후에는 `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`로 Entity와 DB가 일치하는지 확인하고 운영 값을 다시 `none`으로 둔다.

## 최초 실행 순서

공유·서버 환경에서는 다음 순서를 따른다.

1. PostgreSQL 16 서버를 설치하고 실행한다.
2. PostgreSQL 관리자 계정으로 서버에 접속한다.
3. 애플리케이션 전용 사용자 `malhaebom`과 DB `malhaebom`을 생성한다.
4. 전용 사용자로 접속되는지 확인한다.
5. Backend를 `ddl-auto=update`로 한 번 기동해 Entity 기준 스키마를 생성한다.
6. 테이블이 생성된 것을 확인한 뒤 운영 환경은 `none`으로 되돌린다.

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

`create`는 실행할 때마다 기존 로컬 테이블과 데이터를 삭제한다.

`Started MalhaeBomApplication`이 출력되면 PostgreSQL 연결과 스키마 생성이 완료된 것이다.

로컬에서도 데이터를 유지하며 개발하려면 `application-local.properties`의 `ddl-auto`를 `update`로 바꾼 뒤 Backend를 실행한다.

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

애플리케이션 계정에는 PostgreSQL superuser, DB 생성, 사용자 생성 권한을 부여하지 않는다. `malhaebom` DB의 소유권만으로 Entity 기준 스키마를 생성하는 데 필요한 권한을 제공한다.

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

전용 사용자 접속을 확인한 뒤 Backend에 다음 환경변수를 주입해 한 번 기동하면 Entity 기준으로 테이블이 생성된다.

```text
SPRING_DATASOURCE_URL=jdbc:postgresql://<db-host>:5432/malhaebom
SPRING_DATASOURCE_USERNAME=malhaebom
SPRING_DATASOURCE_PASSWORD=<password>
SPRING_JPA_HIBERNATE_DDL_AUTO=update
```

테이블 생성을 확인한 뒤에는 `SPRING_JPA_HIBERNATE_DDL_AUTO`를 `none`으로 되돌린다.

## Docker Compose 최초 구성

PostgreSQL은 공식 `postgres:16-alpine` 이미지를 사용하며 초기화 스크립트를 포함하지 않는다. 빈 volume으로 처음 기동하면 Backend가 `ddl-auto` 설정에 따라 테이블을 생성한다.

```powershell
docker compose up --build -d postgres backend
docker compose logs --tail=100 postgres
docker compose logs --tail=100 backend
```

기존 volume을 유지한 채 컨테이너만 재시작하면 데이터가 유지된다.

```powershell
docker compose down
docker compose up -d
```

운영 서버는 평상시 `none`이므로, 빈 DB에 스키마를 처음 만들 때만 다음과 같이 1회 기동한다.

```bash
DDL_AUTO_OVERRIDE=update docker compose -f docker-compose.prod.yml -p prod up -d --build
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

스키마가 Entity와 일치하는지 확인하려면 `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`로 한 번 기동한다. 다음 오류는 DB 초기화가 누락되었거나 Entity와 스키마가 다른 상태를 의미한다.

```text
Schema validation: missing table [...]
Schema validation: missing column [...]
Schema validation: wrong column type [...]
```

`update`는 컬럼·테이블 추가만 반영하므로, Entity에서 컬럼을 삭제하거나 타입을 바꾼 경우 기존 DB에는 반영되지 않고 `validate`에서만 드러난다.

## 현재 범위와 후속 변경

현재는 별도 migration 도구를 도입하지 않고 JPA의 스키마 생성에 의존한다. 기존 데이터를 유지한 채 컬럼 삭제나 타입 변경 같은 파괴적 변경이 필요해지면 Flyway 또는 Liquibase 도입을 별도 기술 의사결정으로 검토한다.

ERD에 일반 조회용 인덱스가 정의되어 있지 않으므로 현재는 PK와 UNIQUE 제약조건으로 생성되는 인덱스만 사용한다. 일반 인덱스는 실제 API 조회 쿼리와 실행 계획을 확인한 후 추가한다.
