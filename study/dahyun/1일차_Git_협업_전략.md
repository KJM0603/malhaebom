# 1일차 (7/13) - Git 협업 전략

## 학습 주제

팀 프로젝트에서 Git을 안정적으로 사용하기 위한 branch 전략, commit convention, pull request 흐름, conflict 해결 방법을 학습한다.

## 학습 이유

개인 프로젝트에서는 Git을 단순히 저장 용도로만 사용해도 큰 문제가 없지만, 팀 프로젝트에서는 여러 명이 동시에 코드를 수정하기 때문에 협업 규칙이 없으면 충돌이 자주 발생한다. Git 협업 전략을 이해하면 작업 이력을 명확하게 남기고, 팀원이 작성한 코드와 내 코드를 안전하게 합칠 수 있다.

## Git 협업의 핵심 개념

### 1. Repository

Repository는 프로젝트의 코드와 변경 이력을 저장하는 공간이다.

- local repository: 내 컴퓨터에 있는 저장소
- remote repository: GitLab, GitHub 같은 서버에 있는 저장소

팀 프로젝트에서는 remote repository를 기준으로 각 팀원이 코드를 내려받고, 작업한 내용을 다시 올린다.

### 2. Branch

Branch는 독립적으로 작업하기 위한 공간이다. 하나의 프로젝트 안에서 여러 기능을 동시에 개발할 때 사용한다.

예를 들어 로그인 기능을 개발한다면 다음과 같은 branch를 만들 수 있다.

```bash
git switch -c feature/login
```

branch를 나누면 아직 완성되지 않은 코드가 메인 코드에 바로 섞이지 않기 때문에 안정적으로 개발할 수 있다.

### 3. Commit

Commit은 변경 내용을 하나의 단위로 저장하는 것이다. commit은 팀원이 나중에 변경 이유를 이해할 수 있도록 작고 명확하게 작성하는 것이 좋다.

좋은 commit의 기준은 다음과 같다.

- 한 commit에는 하나의 목적만 담는다.
- 메시지만 봐도 무엇을 바꿨는지 알 수 있게 작성한다.
- 너무 많은 파일을 한 번에 섞어서 commit하지 않는다.

예시:

```bash
git commit -m "feat: 로그인 API 연동"
git commit -m "fix: 로그인 실패 시 에러 메시지 출력"
git commit -m "docs: Git 협업 전략 학습 내용 정리"
```

## Commit Message Convention

팀 프로젝트에서는 commit message 형식을 맞추면 작업 이력을 읽기 쉬워진다.

| Prefix | 의미 | 예시 |
| --- | --- | --- |
| feat | 새로운 기능 추가 | `feat: 회원가입 페이지 추가` |
| fix | 버그 수정 | `fix: 로그인 실패 처리 오류 수정` |
| docs | 문서 수정 | `docs: API 명세서 업데이트` |
| style | 코드 포맷팅, 세미콜론 등 | `style: prettier 적용` |
| refactor | 기능 변화 없는 코드 개선 | `refactor: 인증 로직 분리` |
| test | 테스트 코드 추가 또는 수정 | `test: 로그인 API 테스트 추가` |
| chore | 설정, 빌드, 기타 작업 | `chore: eslint 설정 추가` |

이번 개인 과제는 문서 작성이므로 `docs` prefix를 사용하는 것이 적절하다.

```bash
git commit -m "docs: 1일차 Git 협업 전략 학습"
```

## 추천 Branch 전략

팀 프로젝트에서는 보통 다음과 같은 branch 구조를 사용할 수 있다.

```text
main
develop
feature/login
feature/signup
feature/chat
fix/login-error
```

### main

배포 가능한 안정적인 코드만 관리하는 branch이다.

### develop

개발 중인 기능들이 합쳐지는 branch이다. 팀원들은 보통 develop에서 기능 branch를 따서 작업한다.

### feature

새 기능을 개발하는 branch이다.

```bash
git switch develop
git pull origin develop
git switch -c feature/login
```

### fix

버그를 수정하는 branch이다.

```bash
git switch -c fix/login-error
```

## 기본 협업 흐름

팀원이 기능 하나를 개발할 때의 일반적인 흐름은 다음과 같다.

```bash
git switch develop
git pull origin develop
git switch -c feature/my-task
```

작업 후에는 변경 내용을 확인한다.

```bash
git status
git diff
```

필요한 파일만 stage에 올린다.

```bash
git add 파일명
```

commit을 남긴다.

```bash
git commit -m "feat: 작업 내용 요약"
```

remote repository에 branch를 push한다.

```bash
git push origin feature/my-task
```

이후 GitLab 또는 GitHub에서 merge request 또는 pull request를 생성한다.

## Pull Request 또는 Merge Request에서 확인할 것

MR 또는 PR을 만들 때는 단순히 코드를 올리는 것에서 끝나지 않고, 팀원이 이해하기 쉽게 설명을 남기는 것이 중요하다.

확인할 내용:

- 어떤 기능을 구현했는가
- 어떤 파일이 주로 변경되었는가
- 테스트는 어떻게 했는가
- 리뷰어가 특히 봐야 할 부분은 어디인가

예시:

```md
## 작업 내용
- 로그인 API 연동
- 로그인 실패 시 에러 메시지 출력

## 테스트
- 올바른 계정으로 로그인 성공 확인
- 잘못된 비밀번호 입력 시 에러 메시지 확인

## 리뷰 포인트
- access token 저장 위치가 적절한지 확인 필요
```

## Conflict가 발생하는 이유

Conflict는 서로 다른 팀원이 같은 파일의 같은 부분을 수정했을 때 발생한다.

예를 들어 A 팀원이 `Login.vue`의 10번째 줄을 수정하고, B 팀원도 같은 줄을 수정한 상태에서 두 변경 사항을 합치려고 하면 Git은 어떤 코드를 선택해야 할지 판단하지 못한다.

Conflict가 자주 발생하는 상황:

- 같은 파일을 여러 명이 동시에 수정할 때
- 공통 설정 파일을 자주 수정할 때
- 작업 branch가 오래되어 develop의 최신 변경 사항과 차이가 클 때

## Conflict 줄이는 방법

1. 작업 시작 전 항상 최신 코드를 받는다.

```bash
git switch develop
git pull origin develop
```

2. 기능 단위로 branch를 작게 만든다.

3. 오래 작업한 branch는 중간중간 develop의 변경 사항을 반영한다.

```bash
git switch feature/my-task
git pull origin develop
```

4. 공통 파일을 수정해야 할 때는 팀원에게 먼저 공유한다.

예를 들어 router 설정, API 공통 모듈, global style, build 설정 파일은 충돌 가능성이 높기 때문에 미리 말하고 작업하는 것이 좋다.

## Conflict 해결 기본 흐름

Conflict가 발생하면 파일 안에 다음과 같은 표시가 생긴다.

```text
<<<<<<< HEAD
내 branch의 코드
=======
합치려는 branch의 코드
>>>>>>> develop
```

해결 방법:

1. 두 코드 중 어떤 내용을 남길지 결정한다.
2. `<<<<<<<`, `=======`, `>>>>>>>` 표시를 모두 삭제한다.
3. 최종 코드가 정상 동작하는지 확인한다.
4. 수정한 파일을 다시 stage에 올리고 commit한다.

```bash
git add 충돌해결한파일
git commit
```

## Git 심화 학습

기본적인 branch, commit, push 흐름을 이해한 뒤에는 `merge`, `rebase`, `stash`, `cherry-pick`, `reflog`를 알아두면 협업 중 문제가 생겼을 때 더 침착하게 대응할 수 있다.

### Merge와 Rebase의 차이

`merge`와 `rebase`는 둘 다 다른 branch의 변경 사항을 내 branch에 반영하는 방법이다. 하지만 commit history를 남기는 방식이 다르다.

### Merge

`merge`는 두 branch의 변경 이력을 그대로 유지하면서 합친다.

```bash
git switch feature/login
git merge develop
```

장점:

- 실제 협업 흐름이 history에 그대로 남는다.
- 이미 팀원과 공유한 branch에도 비교적 안전하게 사용할 수 있다.
- merge commit을 보면 언제 branch가 합쳐졌는지 알 수 있다.

단점:

- branch가 많아질수록 commit graph가 복잡해질 수 있다.

### Rebase

`rebase`는 내 branch의 시작 지점을 최신 branch 뒤로 옮겨서 commit history를 일자로 정리한다.

```bash
git switch feature/login
git rebase develop
```

예를 들어 `feature/login` branch가 오래된 `develop`에서 시작되었다면, rebase를 통해 최신 `develop` 뒤에 내 commit들을 다시 쌓을 수 있다.

장점:

- commit history가 깔끔해진다.
- 불필요한 merge commit을 줄일 수 있다.
- MR 또는 PR에서 내 작업 commit만 보기 쉬워진다.

단점:

- commit hash가 바뀐다.
- 이미 remote에 push해서 다른 사람이 사용 중인 branch에 rebase를 하면 문제가 생길 수 있다.

## Rebase를 사용할 때 주의할 점

가장 중요한 규칙은 다음과 같다.

```text
이미 팀원과 공유한 branch는 함부로 rebase하지 않는다.
```

rebase는 commit을 새로 쓰는 작업이기 때문에 commit hash가 바뀐다. 만약 다른 팀원이 그 branch를 기준으로 작업하고 있다면, history가 꼬일 수 있다.

따라서 rebase는 보통 다음 상황에서 사용하는 것이 안전하다.

- 아직 push하지 않은 내 local branch 정리
- 나만 사용하는 feature branch 최신화
- MR을 올리기 전에 commit history를 깔끔하게 정리할 때

## Rebase 실전 흐름

팀 프로젝트에서 feature branch를 최신 develop 기준으로 정리하고 싶다면 다음 순서로 진행할 수 있다.

```bash
# develop 최신화
git switch develop
git pull origin develop

# 내 작업 branch로 이동
git switch feature/login

# develop의 최신 변경 사항 위로 내 commit을 다시 쌓기
git rebase develop
```

rebase 중 conflict가 발생하면 파일을 수정한 뒤 다음 명령어를 사용한다.

```bash
git add 충돌해결한파일
git rebase --continue
```

rebase를 진행하다가 너무 복잡해져서 되돌리고 싶다면 중단할 수 있다.

```bash
git rebase --abort
```

## Pull과 Pull --rebase

`git pull`은 기본적으로 remote 변경 사항을 가져온 뒤 merge한다.

```bash
git pull origin develop
```

반면 `--rebase` 옵션을 사용하면 remote 변경 사항 위로 내 local commit을 다시 쌓는다.

```bash
git pull --rebase origin develop
```

local에서 아직 push하지 않은 commit이 있을 때 history를 깔끔하게 유지하고 싶다면 `pull --rebase`를 사용할 수 있다.

하지만 처음 Git을 사용할 때는 팀 규칙이 정해지기 전까지 일반 `pull`을 사용하고, rebase는 의미를 이해한 뒤 조심해서 사용하는 것이 좋다.

## Stash

`stash`는 아직 commit하지 않은 변경 사항을 임시로 숨겨두는 기능이다.

예를 들어 작업 중인데 급하게 다른 branch로 이동해야 할 때 사용할 수 있다.

```bash
git stash
git switch develop
```

숨겨둔 작업을 다시 가져올 때는 다음 명령어를 사용한다.

```bash
git stash pop
```

stash 목록을 확인할 수도 있다.

```bash
git stash list
```

주의할 점:

- stash는 임시 저장소이므로 오래 보관하는 용도로 사용하지 않는다.
- 중요한 작업은 가능하면 commit으로 남기는 것이 안전하다.

## Cherry-pick

`cherry-pick`은 특정 commit 하나만 골라서 현재 branch에 적용하는 기능이다.

예를 들어 다른 branch에 있는 버그 수정 commit만 현재 branch에 가져오고 싶을 때 사용할 수 있다.

```bash
git cherry-pick 커밋해시
```

사용 예시:

```bash
git cherry-pick a1b2c3d
```

주의할 점:

- 같은 변경 사항을 여러 branch에 중복 적용할 수 있으므로 history 관리가 복잡해질 수 있다.
- 기능 전체를 가져오는 용도보다는 작은 수정 commit을 가져올 때 적합하다.

## Reflog

`reflog`는 내 local Git에서 HEAD가 이동했던 기록을 보여준다.

실수로 reset을 하거나 branch가 꼬였을 때 이전 위치를 찾는 데 도움이 된다.

```bash
git reflog
```

예를 들어 실수로 commit이 사라진 것처럼 보이더라도 reflog에서 이전 commit hash를 찾을 수 있다.

```bash
git switch -c restore-point 커밋해시
```

reflog는 Git을 사용하다가 실수했을 때 마지막 안전망처럼 사용할 수 있다.

## 심화 명령어 정리

| 명령어 | 의미 |
| --- | --- |
| `git merge develop` | develop의 변경 사항을 현재 branch에 merge |
| `git rebase develop` | 현재 branch의 commit을 develop 뒤로 다시 쌓기 |
| `git rebase --continue` | conflict 해결 후 rebase 계속 진행 |
| `git rebase --abort` | 진행 중인 rebase 취소 |
| `git pull --rebase origin develop` | remote 변경 사항 위에 local commit 다시 쌓기 |
| `git stash` | commit하지 않은 변경 사항 임시 저장 |
| `git stash pop` | stash에 저장한 변경 사항 복원 |
| `git cherry-pick 커밋해시` | 특정 commit만 현재 branch에 적용 |
| `git reflog` | HEAD 이동 기록 확인 |

## 팀 프로젝트에서 Rebase를 적용하는 기준

우리 팀에서는 다음 기준을 정하면 좋을 것 같다.

| 상황 | 추천 방식 |
| --- | --- |
| develop에 feature branch를 합칠 때 | merge 또는 MR 사용 |
| 내 local feature branch를 최신화할 때 | rebase 사용 가능 |
| 이미 팀원과 공유한 branch를 수정할 때 | rebase 지양 |
| commit history를 정리하고 싶을 때 | push 전 rebase 사용 |
| rebase 중 conflict가 복잡할 때 | `git rebase --abort` 후 merge 고려 |

## 팀 프로젝트에 적용할 규칙 제안

우리 팀 프로젝트에서는 다음 규칙을 적용하면 좋을 것 같다.

| 항목 | 규칙 |
| --- | --- |
| branch 이름 | `feature/기능명`, `fix/버그명`, `docs/문서명` |
| commit message | `prefix: 작업 내용` |
| 작업 시작 전 | `develop` 최신화 후 branch 생성 |
| push 전 | `git status`, `git diff`로 변경 내용 확인 |
| 공통 파일 수정 | 작업 전 팀원에게 공유 |
| MR 작성 | 작업 내용, 테스트 내용, 리뷰 포인트 작성 |

## 오늘 실습한 명령어 정리

```bash
# 현재 상태 확인
git status

# branch 생성 및 이동
git switch -c feature/example

# 변경 파일 확인
git diff

# 파일 stage에 올리기
git add 파일명

# commit 생성
git commit -m "docs: Git 협업 전략 학습"

# remote repository에 push
git push origin feature/example
```

## 과제 Commit 계획

이번 학습 내용은 개인 학습 문서이므로 다음 메시지로 commit한다.

```bash
git add study/shindahyun
git commit -m "docs: 1일차 Git 협업 전략 학습"
```

## 회고

오늘 학습하면서 Git은 단순히 코드를 저장하는 도구가 아니라 팀원 간의 작업 흐름을 관리하는 도구라는 점을 알게 되었다. 특히 branch를 기능 단위로 나누고, commit message를 명확하게 작성하고, MR에서 작업 내용을 설명하는 것이 협업 품질에 큰 영향을 준다.

팀 프로젝트에서는 기능 구현 자체도 중요하지만, 팀원이 내 변경 사항을 쉽게 이해하고 안전하게 합칠 수 있도록 작업하는 습관이 필요하다. 앞으로는 작업을 시작하기 전에 최신 branch를 받고, 작은 단위로 commit을 남기며, 공통 파일을 수정할 때는 팀원과 먼저 공유해야겠다.
