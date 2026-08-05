# Jenkins가 컨테이너 안에서 compose를 실행해 호스트 bind mount를 쓸 수 없으므로
# scrape 설정을 이미지에 포함한다.
FROM prom/prometheus:v2.53.5

COPY prometheus.yml /etc/prometheus/prometheus.yml
