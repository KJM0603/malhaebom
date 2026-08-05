# Jenkins가 컨테이너 안에서 compose를 실행해 호스트 bind mount를 쓸 수 없으므로
# datasource·dashboard provisioning을 이미지에 포함한다.
FROM grafana/grafana:11.6.0

COPY provisioning /etc/grafana/provisioning
COPY dashboards /var/lib/grafana/dashboards
