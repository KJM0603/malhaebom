# 기술적 의사결정 기록

## 목적

되돌리기 어렵거나 여러 모듈·팀의 개발 방식에 영향을 주는 기술적 결정을 기록한다. 단순한 클래스 내부 구현이나 일회성 버그 수정은 의사결정 문서로 만들지 않는다.

## 작성 기준

다음 결정은 개별 문서로 남긴다.

- 주요 기술·프레임워크 선택
- 애플리케이션 또는 모듈 분리
- 데이터베이스·저장 방식
- 인증·권한 구조
- 외부 서비스 도입
- 배포·인프라 구조
- 중요한 데이터 모델 변경
- 팀 전체 개발 방식에 영향을 주는 규칙
- 되돌리기 어렵거나 변경 비용이 큰 선택

팀 승인이나 결정 근거가 확인되지 않으면 상태를 `제안` 또는 `추가 논의 필요`로 둔다. AI가 임의로 `확정` 상태를 만들지 않는다.

## 작성 템플릿

개별 의사결정 문서는 [DECISION_TEMPLATE.md](./DECISION_TEMPLATE.md)를 복사해 작성한다.

템플릿 파일 자체는 의사결정 목록에 포함하지 않는다. 실제 문서를 만들 때만 파일 이름 규칙에 맞는 새 파일을 생성하고, 작성이 끝나면 아래 결정 목록에 링크를 추가한다.

## 파일 이름

```text
S15P11A605-<TICKET-NUMBER>-<short-decision-title>.md
```

예시:

```text
S15P11A605-123-use-sfu-architecture.md
```

현재 브랜치 `feat/MH-3-AI-agent-harness-init`는 팀 브랜치 규칙과 맞지 않으므로 이 브랜치에 대한 Jira 번호를 임의로 만들어 개별 결정 문서를 생성하지 않는다.

## 상태

- `제안`: 검토 중이며 팀 승인이 확인되지 않음
- `확정`: 팀 결정과 근거가 확인됨
- `폐기`: 더 이상 적용하지 않음
- `대체됨`: 다른 결정으로 교체됨
- `추가 논의 필요`: 현재 정보로 결정할 수 없음

## 결정 목록

S15P11A605-198의 카카오 OAuth와 서비스 토큰 경계는 [제안 문서](./S15P11A605-198-kakao-oauth-token-boundary.md)에 기록되어 있다.
현재 S15P11A605-213의 GMS Whisper 사용 결정은 [제안 문서](./S15P11A605-213-gms-whisper-transcription.md)에 기록되어 있다. S15P11A605-214의 개발용 MinIO 오디오 저장 결정은 [대체됨](./S15P11A605-214-minio-audio-storage.md) 상태이며, S15P11A605-194의 ERD v1.2 FK JPA 이중 매핑 방식은 [제안 문서](./S15P11A605-194-jpa-foreign-key-mapping.md)에 기록되어 있다.
S15P11A605-186의 v1.4 스키마 결정은 [대체된 문서](./S15P11A605-186-v1.4-schema.md)에 남아 있고, 최신 v1.5 스키마와 개인 리포트 사용자 참조는 [제안 문서](./S15P11A605-189-v1.5-schema.md)에 기록되어 있다. AI-001 비동기 API와 in-memory job 처리의 운영 전환, WebRTC signaling 위치, 외부 음성 데이터 보관·동의 정책은 추가 논의 필요 사항이다.

S15P11A605-207의 LiveKit 자동 room 생성과 Backend 토큰 경계는 [제안 문서](./S15P11A605-207-livekit-token-boundary.md)에 기록되어 있고, S15P11A605-189의 교사 호출 실시간 알림은 [SSE 제안 문서](./S15P11A605-189-help-request-sse.md)에 기록되어 있다.
## S15P11A605-212 recorder STT

[LiveKit Python recorder STT 제안](./S15P11A605-212-livekit-python-recorder-stt.md)이 Backend 발언 순서, FastAPI 직접 수신, transcript별 WAV, GMS multipart 경계를 정의한다. 기존 [MinIO 오디오 저장 제안](./S15P11A605-214-minio-audio-storage.md)은 이 결정으로 대체되었다.

## S15P11A605-294 RabbitMQ 평가 파이프라인

[RabbitMQ 평가·성장 파이프라인 제안](./S15P11A605-294-rabbitmq-evaluation-pipeline.md)이 평가·성장 리포트 경로의 durable queue 전환, HTTP 유지 경계(recorder lifecycle·STT callback), 멱등 소비와 DLQ 정책, 개인 평가 병렬화를 정의한다.
