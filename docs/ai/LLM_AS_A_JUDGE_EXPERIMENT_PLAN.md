# LLM-as-a-Judge 평가 품질 비교 실험 계획서

## 1. 문서 목적

현재 토론 평가 AI의 루브릭·체크리스트와 모델을 비교해, 하루 안에 다음 두 가지를 확인한다.

1. 동일 모델에서 baseline 루브릭보다 candidate 루브릭이 반복 일관성과 구조적
   안정성을 높이고, 현재 목표 평가 정책에 더 잘 부합하는지 확인한다.
2. candidate 루브릭을 사용하면 더 가벼운 모델도 고성능 모델과 비교해 실용적인
   평가 품질을 내는지 확인한다.

이 실험은 절대적인 평가 정확도를 증명하지 않는다. Judge 결과는 현재 목표
정책에 대한 상대 비교 기준이며, 결론도 "정확도가 향상됐다"가 아니라
"일관성·구조 안정성·목표 정책 적합도가 개선됐다"로 제한해 서술한다.

이 문서는 다른 LLM이 저장소를 조사하고 필요한 실험 코드를 구현할 수 있도록 작성한 실행 계획이다.

## 2. 작업 범위

### 포함 범위

- baseline 루브릭에 고정 등급 예시와 행동 체크리스트를 추가한 candidate 루브릭 작성
- 비식별 합성 토론 케이스 작성 및 고정 (10개)
- baseline 프롬프트의 케이스별 렌더링 스냅샷 고정
- 동일 입력 반복 실행을 통한 평가 결과 변동 측정
- baseline 루브릭과 candidate 루브릭의 동일 모델 비교
- candidate 루브릭에서 후보 모델 A와 후보 모델 B 비교
- 별도 Judge LLM을 사용한 결과 평가
- 소수 케이스에 대한 사람의 최종 검수

### 제외 범위

- `판단불가`가 화면에서 `개선 필요`로 보이는 표시 버그 수정
  (실험과 독립된 FE/BE 결함이므로 별도 티켓으로 분리한다.
  `toLevel` 사본이 `frontend/src/pages/ResultPage.tsx`와
  `frontend/src/pages/TeamResultPage.tsx` 두 곳에 있고, Backend
  `CriterionScoreResponse.score`의 nullable 전환은 응답 계약 변경이므로
  빠른 FE 수정과 완전한 후속 수정 두 단계로 나눈다.)
- 실제 학생 음성·전사 데이터 사용
- Backend-AI API 계약 변경
- durable queue 도입
- STT 모델 교체
- 성장 지표 전체 재설계
- 운영 배포 구조 변경
- 자동 commit, branch, push

평가 파이프라인 내부를 여러 단계로 나누더라도 기존 Backend가 받는 최종 평가 JSON 계약과 job API는 유지한다. 모델 비교는 오프라인 실험으로 수행한다.

## 3. 현재 기준과 주요 파일

- 현재 브랜치: `feat/S15P11A605-302-llm-2`
- Jira 식별자: `S15P11A605-302`
- baseline 기준 커밋: `legacy_baseline_commit = 5dcd73a`
  (프롬프트 변경 전 기준점. 이후 커밋 `fdb8fc6`이 근거 필수 validator와
  주요 발언 상한 캡을 추가했지만 프롬프트 텍스트는 바꾸지 않았으므로
  baseline 프롬프트는 `5dcd73a`와 동일하다.)
- 평가 기준: `AI/app/prompts/evaluation_policy.py`
- 개인 평가 프롬프트: `AI/app/prompts/individual_evaluation.py`
- 팀 평가 프롬프트: `AI/app/prompts/team_evaluation.py`
- 평가 생성 스키마: `AI/app/schemas/evaluation_generation.py`
- 개인 평가 서비스: `AI/app/services/individual_evaluation.py`
- 팀 평가 서비스: `AI/app/services/team_evaluation.py`
- GMS 평가 client: `AI/app/clients/gms_evaluation.py`
- 모델 설정: `AI/app/core/config.py`
- 기존 데이터셋 실행 스크립트: `AI/scripts/evaluate_dataset.py`

구현 참고 사항:

- 실험 러너는 `evaluate_dataset.py`의 패턴을 재사용하되, `job_store`를
  우회하고 `TeamEvaluationService.evaluate()`와
  `IndividualEvaluationService.evaluate_user()`를 직접 호출하는 것이
  오류 코드·타이밍 계측에 가장 깔끔한 접근점이다.
- AFF·NEG 진영 코드를 찬성팀·반대팀으로 바꾸는 후처리(`b41dbf5`)는 서비스
  레이어에 있어 baseline·candidate 두 실험군에 공통 적용된다. 루브릭 비교의
  교란 변수가 아니라 통제 조건이다.
- 모델명은 실험 스크립트의 CLI 인자로만 받는다. 코드에 후보 모델명을
  하드코딩하지 않는다.

## 4. 핵심 정의

- 후보 모델: 실제 평가 결과를 생성하는 모델 A 또는 모델 B
- Judge 모델: 후보 모델 결과를 judge 루브릭 기준으로 평가하는 별도 모델
- `gold label`: 사람이 독립적으로 작성한 정답 라벨
- `silver label`: LLM이 생성하고 사람이 일부 검토한 라벨
- 이번 실험의 Judge 결과는 엄밀한 gold label이 아니라 모델 간 상대 비교 기준이다.

잠정 모델 구성 (GMS 크레딧 소모가 커서 스모크 1회 실행 후 재확정한다):

```text
후보 모델 A (고성능): gpt-5.4-mini
후보 모델 B (경량, 현행 운영): gpt-5.4-nano
Judge 모델: gpt-5.4
```

Judge 모델은 후보 모델의 이름을 알 수 없어야 하며, 후보 모델 A와 B의 결과를 동시에 보지 않는다.

## 5. 실험용 루브릭 고정

실험 시작 전에 다음을 고정한다.

```text
baseline_rubric_version  = baseline-rubric-v0   (5dcd73a 시점 프롬프트)
candidate_rubric_version = candidate-rubric-v1  (등급 예시·체크리스트 추가본)
judge_rubric_version     = judge-rubric-v1
```

세 식별자는 성장 관찰 리포트에 저장되는 기존 `individual-rubric-v1`
(`AI/app/schemas/growth_observation.py`의 `RUBRIC_VERSION`)과는 별개의
실험 전용 식별자다. 혼동을 피하기 위해 기존 상수를 재사용하지 않는다.

### baseline 프롬프트 스냅샷

케이스를 고정한 직후, 루브릭을 변경하기 전에 각 케이스에 대해 렌더링된
system/user 프롬프트를 파일로 저장한다. system prompt 텍스트만 저장하면
user prompt 생성 방식 차이를 놓치므로 둘 다 남긴다.

```text
AI/testdata/evaluation/prompts/baseline_v0/
├─ case-01-team-system.txt
├─ case-01-team-user.txt
├─ case-01-user-101-system.txt
├─ case-01-user-101-user.txt
├─ ...
└─ metadata.json   (기준 커밋 해시, 생성 시각, 케이스 파일 hash)
```

실험 A의 baseline 실행은 이 스냅샷 파일의 프롬프트를 그대로 로드해
사용한다. 코드에 레거시 프롬프트 분기를 남기지 않는다.

### candidate 루브릭

baseline 루브릭에 각 기준별 등급 예시와 행동 체크리스트를 추가한다. 예시는 학생의 모범 답안을 새로 만드는 방식이 아니라, 관찰해야 하는 행동을 설명하는 방식이어야 한다.

예시:

```text
P1 주장과 근거 구성

strong:
주장이 분명하고 관련 근거를 제시하며 근거가 주장을 어떻게 뒷받침하는지 설명한다.

partial:
주장과 근거는 있으나 둘의 연결 설명이나 구체성이 부족하다.

needs_improvement:
주장 기회가 있었지만 관련 근거가 없거나 근거와 주장의 연결이 보이지 않는다.

not_assessable:
평가 가능한 주장이나 근거 발언이 없다.
```

평가 모델 A와 B에는 동일한 candidate 루브릭과 체크리스트를 제공한다. 출력 구조가 다르면 비교용 정규화 단계에서 동일 형식으로 변환한다.

## 6. 합성 케이스 작성

실제 학생 데이터를 사용하지 않고, AI가 초안을 만든 비식별 합성 토론 케이스를 사용한다. AI가 생성한 케이스와 라벨은 사람이 최소한의 sanity check를 거친 뒤 파일로 고정한다.

파일 위치:

```text
AI/testdata/evaluation/judge_cases_v1.json          (케이스, 정답 미포함)
AI/testdata/evaluation/judge_cases_v1_labels.json   (사람 검수 라벨 기록용)
```

케이스는 10개를 만든다. 필수 5유형:

1. 발언 없음 또는 의미 없는 발언만 있음 → `not_assessable`
2. 주장만 있고 근거 없음 → `needs_improvement`
3. 주장과 근거는 있으나 연결 설명 부족 → `partial`
4. 주장·근거·연결이 명확함 → `strong`
5. 상대 발언과 무관한 답변 또는 잘못된 반론

권장 5유형:

6. 짧지만 핵심이 있는 반론
7. 반복 발언
8. STT 조각 발언
9. 타 팀원 발언을 개인 근거로 잘못 사용할 수 있는 상황
10. 질문·반론 기회가 없는 토론 형식

케이스 파일에는 정답 문장 전체를 넣지 않는다. 입력 전사와 대상 사용자 ID만 포함하고, 사람 검수 라벨은 별도 라벨 파일에 실험 후 기록한다.

## 7. Judge 출력 계약

Judge는 다음 순서로 판단한다.

1. 전사문과 고정 루브릭만 보고 독립적인 기준 등급을 판단한다.
2. 후보 모델의 결과를 확인한다.
3. 후보 등급이 너무 높거나 낮은지 평가한다.
4. 후보가 사용한 근거의 존재·관련성을 검증한다.

### 호출 단위

```text
개인 평가: 후보 결과 1개 × 대상 사용자 1명 × 반복 1회 → Judge 1회 호출
           (P1~P4 판정을 배열 하나로 반환)
팀 평가:   후보 결과 1개 × 팀 1개 × 반복 1회 → Judge 1회 호출
           (T1~T4 판정을 배열 하나로 반환)
```

기준별 개별 호출은 비용과 판정 변동이 커지고, 토론 전체를 한 번에 Judge하면 프롬프트가 지나치게 길어진다.

### Judge 자기 일치율

Judge도 LLM이므로 자체 변동이 있다. 케이스 일부(최소 2개)에 대해 동일 입력으로 Judge를 2회 실행해 자기 일치율을 기록하고, 후보 간 판정이 갈린 항목은 사람 검수에서 우선 확인한다.

### 출력 스키마

Judge가 실제 `transcript_id`를 직접 생성하면 Judge 자신도 ID를 환각할 수 있다. 후보 평가와 동일하게 입력에 표시된 순번(`transcript_index`)만 사용하게 하고 코드가 검증한다.

```json
{
  "criterion_code": "P1",
  "reference_rating": "partial",
  "reference_evidence_indexes": [0],
  "candidate_rating": "needs_improvement",
  "rating_assessment": "too_low",
  "candidate_evidence_assessment": "relevant",
  "not_assessable_error": false,
  "feedback_quality": "partial",
  "reason": "주장과 근거는 확인되지만 연결 설명 부족으로 partial이 적절하다."
}
```

코드는 다음 다섯 가지를 검증한다.

1. index가 입력 발언 범위 안에 있는지
2. 개인 평가라면 대상 사용자의 발언 index인지
3. 중복 index가 없는지
4. `reference_rating`이 `not_assessable`이면 reference evidence가 비어 있는지
5. 평가 가능 등급이면 최소 한 개의 reference evidence가 있는지

Judge 프롬프트에는 다음 규칙을 포함한다.

```text
후보 모델의 등급을 정답으로 간주하지 마라.
먼저 전사문과 루브릭만으로 독립적인 판정을 수행하라.
발언 수나 문장 길이만으로 수행 수준을 판단하지 마라.
not_assessable과 needs_improvement를 구분하라.
개인 평가의 근거는 반드시 대상 사용자의 발언이어야 한다.
```

## 8. 측정 지점: 1차 응답 기준

구조 오류(범위 밖 index, 스키마 위반, 근거 누락 등)는 서비스의 semantic
validator가 재시도로 차단하므로, 최종 출력만 보면 어떤 모델이든 구조
지표가 전부 통과로 수렴해 변별력이 없다. 따라서:

- 구조 게이트는 **재시도 전 1차 응답** 기준으로 측정하고, 분모(기회 수)를
  함께 기록한다. 러너는 executor에 넘기는 operation을 래핑해 1차 응답
  원문과 호출 횟수를 보존한다.
- "타인의 발언을 개인 근거로 사용"은 index 체계상 최종 출력에서 표현
  자체가 불가능하다. 이 위험은 "타인의 행동을 문장으로 서술"하는 내용
  수준 오류로 재정의하고, validator가 아닌 Judge와 사람 검수가 담당한다.

## 9. 실험 A: baseline 루브릭과 candidate 루브릭 비교

목적은 동일 모델에서 candidate 루브릭의 개선 효과를 측정하는 것이다.

주의: Judge는 candidate 루브릭과 같은 정책 계열의 judge 루브릭으로
채점하므로, Judge 적합도는 candidate 쪽에 구조적으로 유리하다. 실험 A의
주 판단 기준은 루브릭 중립적인 지표로 삼고 Judge 적합도는 보조로만 쓴다.

조건:

- 동일 후보 모델
- 동일 합성 케이스
- 동일 모델 설정
- baseline은 스냅샷 프롬프트, candidate는 현재 코드 프롬프트 사용
- 케이스별 2~3회 반복 실행
- 동일 Judge 모델과 `judge-rubric-v1` 사용

주 지표 (루브릭 중립):

1. 반복 실행 간 등급 일치율
2. 1차 응답 기준 근거 index 유효율과 재시도 횟수
3. `not_assessable → needs_improvement` 오판율
4. 타인 행동 서술 오류 (Judge·사람 검수 판정)
5. JSON·semantic validation 1차 실패율

보조 지표:

6. Judge 기준 등급 적합도
7. 학생용 피드백 문장 품질

candidate 루브릭이 baseline보다 다음을 만족하면 개선된 것으로 판단한다.

- 반복 등급 변동이 감소한다.
- 1차 응답 근거 유효율이 낮아지지 않는다.
- `not_assessable → needs_improvement` 오판이 감소한다.
- 학생용 피드백의 근거 관련성이 높아진다.

결론은 "candidate 루브릭은 baseline 대비 구조적 안정성과 반복 일관성이
개선됐고, 현재 목표 정책에 대한 Judge 적합도가 높아졌다"의 형식으로
제한해 서술한다.

## 10. 실험 B: 후보 모델 A와 후보 모델 B 비교

목적은 candidate 루브릭과 체크리스트를 사용했을 때 더 가벼운 모델도 실용적인 품질을 내는지 확인하는 것이다.

조건:

- candidate 루브릭과 체크리스트 고정
- 동일 합성 케이스
- 동일 모델 설정
- 후보 모델 A와 B 각각 2~3회 실행
- 동일 Judge 모델 사용
- Judge에게 후보 모델 이름을 제공하지 않음

판정은 종합 점수나 백분율 임계값이 아니라 다음 게이트로 한다. 케이스
10개 규모에서 백분율 포인트 차이는 노이즈와 구분되지 않기 때문이다.

필수 통과 게이트 (분모와 함께 기록):

- 타인 행동 서술 오류 0건 (Judge·사람 검수 기준)
- 1차 응답 기준 범위 밖 transcript index 0건
- `not_assessable` 중대 오판 0건
- 구조화 출력 최종 실패(재시도 소진) 0건

상대 비교 항목:

- 반복 실행 등급 일치율
- Judge 적합 판정 수
- 1차 실패율과 재시도 횟수
- 평균·P95 응답 시간
- 사람이 확인한 중대 불일치 수

더 가벼운 모델이 필수 게이트를 전부 통과하고 상대 비교에서 고성능 모델과
의미 있는 차이가 없으며 속도 또는 비용 이점이 있으면 실용 후보로
분류한다. 케이스 수가 적으므로 이 결과는 통계적 우월성 증명이 아니라
케이스 범위 안에서의 의사결정 근거로만 사용한다.

## 11. 사람의 최종 검수

전체 데이터를 사람이 재채점하지 않는다. 10개 케이스 중 5개에서 총 15~20개 기준만 확인한다.

사람은 먼저 모델 결과를 보지 않고 발언과 루브릭만 보고 다음을 기록한다.

```text
- 평가 기회가 있었는가?
- 적절한 등급은 무엇인가?
- 근거가 되는 transcript는 무엇인가?
- 판단불가 사유가 있는가?
```

그다음 후보 모델과 Judge 결과를 확인하고 다음을 검토한다.

- 등급이 루브릭과 맞는가
- 근거가 대상 사용자 또는 대상 팀의 발언인가
- 근거가 실제 등급을 뒷받침하는가
- `not_assessable`과 `needs_improvement`를 구분했는가
- 학생용 문장이 발언에 근거하는가

검수 5개 중 핵심 등급 불일치가 2개 이상이면 Judge 결과만으로 모델을 선택하지 않고 Judge 프롬프트 또는 루브릭을 먼저 수정한다. Judge 자기 일치율이 낮은 항목은 우선 검수 대상으로 올린다.

## 12. 구현 권장 순서

1. 현재 변경사항과 테스트 상태 확인
2. 합성 케이스 10개 작성 및 고정
3. baseline 프롬프트 스냅샷 생성 (루브릭 변경 전에 실행)
4. candidate 루브릭에 고정 등급 예시·행동 체크리스트 추가
5. Judge Pydantic schema와 Judge prompt 작성
6. 후보 모델 A/B 실행 스크립트 작성 (1차 응답 계측 포함)
7. 실험 A 실행: baseline 루브릭 vs candidate 루브릭
8. 실험 B 실행: 후보 모델 A vs 후보 모델 B
9. 동일 입력 반복 결과와 Judge 결과 집계
10. 사람 검수 5개 케이스 수행
11. 결과 보고서 작성
12. 가장 안정적인 모델·프롬프트만 실제 설정에 반영

`판단불가` 표시 수정은 이 순서에 포함하지 않는다 (제외 범위 참고).

## 13. 결과 보고서 형식

```text
실험 날짜:
데이터셋 버전:
Judge 모델:
후보 모델:
프롬프트 버전 (파일 hash 포함):
루브릭 버전:

모델 설정:
- 모델명:
- max_completion_tokens:
- attempt/total timeout:
- max_attempts:
- 샘플링: provider 기본값 (요청에 temperature/top_p/seed 미지정)

실험 A 결과 (분모 함께 기록):
- baseline 반복 등급 일치율:
- candidate 반복 등급 일치율:
- baseline 1차 응답 근거 유효율 / 재시도 횟수:
- candidate 1차 응답 근거 유효율 / 재시도 횟수:
- 판단불가 오판율 변화:
- (보조) Judge 적합도:

실험 B 결과:
- 필수 게이트 통과 여부 (모델별, 항목별 분모 포함):
- 모델 A/B 반복 일치율:
- 모델 A/B Judge 적합 판정 수:
- 모델 A/B 1차 실패율·재시도:
- 모델 A/B 평균·P95 처리 시간:

Judge 안정성:
- 자기 일치율 (2회 실행 케이스 기준):

사람 검수:
- 확인 케이스 수:
- Judge와의 핵심 불일치 수:
- 발견된 루브릭 문제:

결론 (일관성·구조 안정성·목표 정책 적합의 범위로 제한):
- candidate 루브릭 채택 여부:
- 후보 모델 선택:
- 남은 위험:
```

## 14. 검증 명령

AI 변경 후 저장소 루트에서 다음을 실행한다. 의존성이 없으면 collection부터 실패하므로 설치를 선행한다.

```powershell
.\.venv\Scripts\python.exe -m pip install -r AI/requirements.txt -r AI/requirements-dev.txt
.\.venv\Scripts\python.exe -m pytest AI/tests -q
python -m compileall -q AI
docker compose config --quiet
```

pytest에서 `tmp_path` 권한 오류가 나면 (간헐적으로 발생):

```powershell
.\.venv\Scripts\python.exe -m pytest AI/tests -q --basetemp C:\tmp\S15P11A605-pytest -p no:cacheprovider
```

실제 GMS 호출은 합성 데이터와 명시적으로 선택한 후보 모델만 사용한다. API key, 실제 학생 데이터, 실제 음성 파일, provider 원문은 로그와 커밋에 포함하지 않는다.

## 15. 성공 기준

이번 작업의 성공은 절대적인 AI 정확도 증명이 아니다. 다음을 확인하면 단기 목적을 달성한 것으로 본다.

- candidate 루브릭이 baseline보다 반복 결과의 변동이 작다.
- candidate 루브릭이 1차 응답 기준 근거 사용과 자료 부족 구분을 개선한다.
- 후보 모델 중 더 가벼운 모델이 필수 게이트를 통과하며 실용적인 품질을 낸다.
- Judge 결과를 사람 검수 5개 케이스로 sanity check했고 Judge 자기 일치율을 기록했다.
- 실험 결과와 한계가 문서에 기록되어 있다.
