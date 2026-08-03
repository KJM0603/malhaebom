# STT·평가 결과 상태 점검

토론 종료 후 Backend PostgreSQL에 STT와 평가 결과가 모두 저장됐는지 확인하는
읽기 전용 도구다. API 키, 전사 원문, 평가 본문은 출력하지 않는다.

저장소 루트에서 토론방 ID를 지정해 실행한다.

```text
python tools/feedback_e2e/check_report_state.py 18
```

종료 코드는 다음과 같다.

- `0`: `PASS` — 전사 완료 및 리포트 구조·매핑 정상
- `1`: `FAIL` — 토론방 없음 또는 저장 구조·매핑 불일치
- `2`: `PENDING` — STT 또는 자동 평가 저장이 아직 완료되지 않음

자동 처리용 JSON 요약이 필요하면 `--json`을 사용한다.

```text
python tools/feedback_e2e/check_report_state.py 18 --json
```

판정 로직의 단위 테스트는 외부 서비스 없이 실행할 수 있다.

```text
python -m unittest tools.feedback_e2e.test_check_report_state
```
