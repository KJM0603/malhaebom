# 배포 서버 nginx 설정 (EC2 호스트)

이 디렉토리는 **호스트 EC2의 nginx 설정을 저장소에서 버전관리**하기 위한 것이다.
`malhaebom.conf`는 서버의 `/etc/nginx/sites-enabled/malhaebom`과 동일한 내용이며,
Docker/앱 컨테이너와 무관한 **호스트 레벨 리버스 프록시** 설정이다. (앱 코드 아님)

> 이 파일은 자동 배포되지 않는다. 호스트 nginx는 아래 절차로 **수동 반영**한다.
> Jenkins 파이프라인은 Docker 컨테이너만 다루고 호스트 nginx는 건드리지 않는다.

## 구성 요약

- 도메인 하나(`i15a605.p.ssafy.io`)를 **포트로 prod/dev 구분**한다.
  - **prod**: `443` → 프론트 `127.0.0.1:3000`, `/api/` → `8081`, `/ai/` → `8000`
  - **dev**: `8090`(HTTPS) → 프론트 `127.0.0.1:3001`, `/api/` → `8082`, `/ai/` → `8001`
- **dev HTTPS**: prod와 같은 도메인이라 **기존 Let's Encrypt 인증서를 8090 포트에 재사용**한다(신규 발급 불필요).
- **Swagger**: `/swagger-ui/`, `/swagger-ui.html`, `/api-docs`를 백엔드로 라우팅한다.
  - `/api-docs` 응답의 `servers` URL을 `sub_filter`로 상대경로(`/`)로 치환해, HTTPS 페이지에서
    "Try it out" 호출 시 mixed-content 차단을 방지한다. (앱 수정 없이 nginx만으로 해결)
- **프로필 이미지**: `/var/www/profile/`의 파일을 `/profile/` 경로로 정적 서빙한다.
  - 예: `https://i15a605.p.ssafy.io:8090/profile/CAT.png`

## 서버 반영 절차

```bash
# 1) 설정 백업 후 교체
sudo cp /etc/nginx/sites-enabled/malhaebom /etc/nginx/malhaebom.bak.$(date +%Y%m%d)
sudo cp malhaebom.conf /etc/nginx/sites-enabled/malhaebom

# 2) 문법 검사 후 반영 (재배포/컨테이너 재시작 불필요)
sudo nginx -t && sudo systemctl reload nginx
```

## 프로필 이미지 배치 절차

```bash
# 로컬 → 서버 업로드 (예시)
scp -i <키>.pem -r ./profile ubuntu@i15a605.p.ssafy.io:~/profile

# 서버에서 nginx가 읽을 수 있는 위치로 이동 + 권한
sudo mkdir -p /var/www/profile
sudo cp ~/profile/*.png /var/www/profile/
sudo chmod 755 /var/www /var/www/profile
sudo chmod 644 /var/www/profile/*.png
```

이후 이미지 추가/교체는 `/var/www/profile/`에 파일을 넣기만 하면 된다.

## 앱 팀이 남은 작업 (참고)

- **프론트**: 아바타를 번들 import 대신 `https://<도메인>/profile/<파일>.png` URL로 참조.
- **백엔드**: 현재 `users.profile_image_id`(1~8 프리셋)만 저장. 서버 이미지 URL을 쓰려면
  id→URL 매핑 또는 URL 저장이 필요(앱 코드 작업).
- **swagger "Try it out"의 정석 대안**: 앱에 `server.forward-headers-strategy=framework` 한 줄을
  넣으면 `sub_filter` 없이도 해결된다. 현재는 nginx `sub_filter`로 처리 중이라 앱 변경 불필요.
