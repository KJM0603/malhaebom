## day01

### 1. 전체 구조

```
[브라우저 React]
    │  ① 사용자 입력 + 지금까지 대화 전부
    ▼
[내 백엔드(프록시)]   ← API 키는 여기 숨김
    │  ② LLM API로 그대로 전달
    ▼
[LLM API]
    │  ③ AI 응답
    ▼
[내 백엔드] ─④─▶ [브라우저] 화면에 말풍선 추가
```

포인트: 프론트에서 **직접 LLM API를 부르면 API 키가 노출**된다. 그래서 얇더라도 중간 서버(프록시)를 하나 둔다.

---

### 2. LLM API 호출 기본

#### 2-1. 요청 구조
LLM은 대화를 `messages`라는 **역할별 배열**로 받는다.

- `system` : AI에게 역할/규칙 지시 (사용자에겐 안 보임)
- `user` : 사람이 한 말
- `assistant` : AI가 한 말

#### 2-2. 가장 단순한 호출 (개념 코드)
```js
const res = await fetch("LLM_API_ENDPOINT", {
  method: "POST",
  headers: {
    "Content-Type": "application/json",
    "Authorization": "Bearer <API_KEY>", // 서버에서만!
  },
  body: JSON.stringify({
    model: "사용할_모델명",
    max_tokens: 1000,
    messages: [
      { role: "system", content: "너는 토론 상대야. 반대 입장에서 반박해." },
      { role: "user",   content: "저는 교복 착용에 찬성합니다. 이유는..." },
    ],
  }),
});

const data = await res.json();
const aiText = data.content?.[0]?.text ?? data.choices?.[0]?.message?.content;
// (응답 형태는 사용하는 API마다 다름 → 문서 확인)
```

> ⚠️ 실제 응답에서 텍스트 꺼내는 경로(`content[0].text` 등)는 API마다 다르다.
> 처음엔 `console.log(data)`로 통째로 찍어보고 구조를 눈으로 확인할 것.

---

### 3. 대화 맥락(히스토리) 유지 ⭐⭐

이 프로젝트에서 **제일 중요한 개념.**

#### 3-1. LLM은 기억이 없다
- 매 호출은 독립적. 이전에 무슨 말 했는지 서버가 기억 안 함.
- 그래서 **매번 지금까지의 대화 전체를 다시 보내야** 대화가 이어진다.

#### 3-2. 그래서 배열에 계속 쌓는다
```js
// 이 배열을 프론트 state로 들고 있으면서 계속 push
let messages = [
  { role: "system",    content: DEBATE_SYSTEM_PROMPT },
  { role: "user",      content: "찬성 측 첫 주장..." },
  { role: "assistant", content: "AI의 반박..." },
  { role: "user",      content: "재반박..." },
  // ... 계속 이어짐
];
```
한 턴이 끝날 때마다:
1. 사용자 입력을 `user`로 push
2. 전체 `messages`를 API에 전송
3. 받은 답을 `assistant`로 push
4. 화면 갱신

## day02

### 1. 기능 명세

- 남은 시간이 `03:00` 형태로 크게 표시
- [시작] / [일시정지] / [리셋] 버튼
- 1초마다 1씩 줄어듦
- 0이 되면 자동 정지 + "시간 종료!" 표시

성공 기준: **"시작하면 줄고, 멈추면 서고, 0에서 알아서 끝난다."**

### 2. 상태 설계 (state)

```jsx
const [seconds, setSeconds] = useState(180); // 남은 초 (3분)
const [running, setRunning] = useState(false); // 도는 중인지
```

포인트: **"몇 분 몇 초"를 따로 저장하지 않는다.** `seconds` 하나만 두고, 화면 표시할 때 `mm:ss`로 계산(파생)한다. → 상태를 여러 개로 쪼개면 서로 안 맞는 버그가 생김.

---

### 3. 핵심: setInterval을 useEffect로 관리 ⭐⭐

가장 많이 틀리는 부분. **타이머는 반드시 useEffect 안에서 만들고, 정리(clear)까지 해야 한다.**

```jsx
useEffect(() => {
  if (!running) return;              // 안 돌 땐 아무것도 안 함

  const id = setInterval(() => {
    setSeconds((s) => s - 1);        // ← 함수형 업데이트!
  }, 1000);

  return () => clearInterval(id);    // ← cleanup: 정리 필수
}, [running]);                       // running이 바뀔 때마다 재설정
```

#### 왜 이렇게?
- **cleanup(`clearInterval`)을 안 하면** 인터벌이 계속 쌓여서 시간이 2배, 3배로 빨리 줄어든다. (제일 흔한 버그)
- `running`이 바뀌면 useEffect가 이전 걸 정리하고 다시 세팅한다.

#### 왜 `setSeconds((s) => s - 1)` 함수형?
- 그냥 `setSeconds(seconds - 1)` 하면 인터벌이 **처음 만들어질 때의 옛 `seconds`값**을 계속 붙잡는다(클로저 함정).
- 함수형으로 쓰면 항상 **최신 값 기준**으로 감소한다. → 반드시 함수형.

---

### 4. 0이 되면 자동 종료

```jsx
useEffect(() => {
  if (seconds <= 0) {
    setSeconds(0);
    setRunning(false); // 자동 정지
  }
}, [seconds]);
```

`seconds`가 바뀔 때마다 검사해서 0 이하가 되면 멈춘다.

---

### 5. 초 → `mm:ss` 포맷 (파생 값)

```jsx
function format(total) {
  const m = Math.floor(total / 60);
  const s = total % 60;
  return `${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
}
// 사용: format(seconds) → "02:05"
```

`padStart(2, "0")`로 `2:5` → `02:05`처럼 자릿수를 맞춘다.

---

### 6. 버튼 핸들러

```jsx
const start = () => setRunning(true);
const pause = () => setRunning(false);
const reset = () => { setRunning(false); setSeconds(180); };
```

---

## day03

### 1. 기능 명세

- [🎤 녹음 시작] 버튼 → 마이크 권한 물어보고 녹음 시작
- 녹음 중엔 빨간 점 + 경과 시간 표시
- [■ 정지] → 녹음 끝, 아래에 `<audio>` 플레이어가 생김
- 재생해서 내 목소리 들어보기 + [다시 녹음]

성공 기준: **"녹음 → 정지 → 재생 버튼 눌러서 내 목소리가 들린다."**

### 2. 전체 흐름 (그림으로)

```
[사용자] 버튼 클릭
    │
    ▼
getUserMedia({ audio: true })   ← 권한 팝업 뜸
    │  ① MediaStream (마이크 원본)
    ▼
new MediaRecorder(stream)
    │  ② start() → 녹음 중
    │     ondataavailable → 조각(chunk)이 계속 쌓임
    │  ③ stop() → onstop 발생
    ▼
chunks 합치기 → Blob (오디오 파일 덩어리)
    │
    ▼
URL.createObjectURL(blob) → <audio :src="url"> 로 재생
```

---

### 3. 마이크 권한 받기 (getUserMedia) ⭐

```js
const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
```

- 이걸 부르는 순간 **브라우저가 권한 팝업**을 띄운다.
- 사용자가 거절하면 **에러를 던진다** → 반드시 `try/catch`.

```js
try {
  const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
  // ...
} catch (err) {
  alert("마이크 권한이 필요해요. 주소창 옆 자물쇠에서 허용해주세요.");
}
```

### 4. MediaRecorder로 녹음 ⭐⭐

#### 4-1. 기본 사용법
```js
const recorder = new MediaRecorder(stream);
const chunks = [];

// 녹음 데이터가 조각조각 나온다
recorder.ondataavailable = (e) => {
  if (e.data.size > 0) chunks.push(e.data);
};

// 정지하면 조각을 합쳐서 하나의 파일로
recorder.onstop = () => {
  const blob = new Blob(chunks, { type: "audio/webm" });
  const url = URL.createObjectURL(blob);
  // 이 url을 <audio :src>에 넣으면 재생됨
};

recorder.start();  // 녹음 시작
// ...
recorder.stop();   // 녹음 정지 → onstop 발생
```

## day04

### 1. 기능 명세

- 3일차 녹음이 끝나면 [☁️ 업로드] 버튼이 생김
- 누르면 서버로 전송 + **진행률 바(0~100%)** 표시
- 성공하면 "업로드 완료!" / 실패하면 "실패, 다시 시도" + 재시도 버튼
- 업로드 중엔 버튼 비활성화 (중복 전송 방지)

성공 기준: **"녹음 → 업로드 → 서버에 파일이 실제로 저장된다."**

### 2. FormData가 뭔가 ⭐

#### 2-1. 왜 JSON으로 못 보내나?
지금까지 API는 다 이랬다.
```js
body: JSON.stringify({ name: "철수" })   // Content-Type: application/json
```
그런데 **오디오는 바이너리**다. JSON은 텍스트 형식이라 바이너리를 그대로 못 담는다.
(억지로 base64로 바꿔 넣을 순 있지만 **용량이 33% 늘어난다.** 비효율)

#### 2-2. 그래서 FormData
파일 전송용 표준. `multipart/form-data`라는 형식으로 나간다.

```js
const formData = new FormData();
formData.append("audio", blob, "recording.webm");  // 파일
formData.append("roomCode", "AB12CD");             // 텍스트도 같이 가능
formData.append("userName", "철수");
```

- 파일과 일반 텍스트 값을 **한 요청에 같이** 보낼 수 있다.
- `append(키, 값, 파일명)` — 세 번째 인자가 **서버에 보일 파일명**.

#### 2-3. ⚠️ Content-Type을 직접 넣지 마라 (No.1 함정)
```js
// ❌ 절대 이러지 말 것
fetch(url, {
  method: "POST",
  headers: { "Content-Type": "multipart/form-data" }, // ← 이게 문제!
  body: formData,
});
```
- `multipart/form-data`는 **boundary(구분자)** 라는 랜덤 문자열이 꼭 붙어야 한다.
  → 실제로는 `multipart/form-data; boundary=----WebKitFormBoundaryXyz123`
- 브라우저가 **알아서 boundary를 만들어 붙여준다.**
- 내가 헤더를 직접 쓰면 boundary가 없어서 **서버가 파싱 못 함** → 400 에러.

> ✅ **FormData를 보낼 땐 Content-Type을 아예 쓰지 않는다.** 브라우저에 맡긴다.

---

### 3. fetch로 보내기 (제일 간단한 버전)

```js
async function upload(blob) {
  const formData = new FormData();
  formData.append("audio", blob, "recording.webm");

  const res = await fetch("/api/upload", {
    method: "POST",
    body: formData,        // Content-Type 안 씀!
  });

  if (!res.ok) throw new Error("업로드 실패");
  return await res.json();
}
```

이걸로 **전송 자체는 된다.** 문제는 다음 항목.

---

### 4. ⭐⭐ fetch의 한계: 업로드 진행률을 못 본다

이번 노트에서 제일 배울 점.

- `fetch`는 **업로드 진행률(progress)을 알려주는 기능이 없다.**
- 다운로드 진행률은 `response.body` 스트림으로 볼 수 있지만, **업로드는 방법이 없다.**
- 그래서 "몇 % 올라갔나" 표시하려면 **구식인 `XMLHttpRequest`(XHR)를 써야 한다.**

> 💡 "요즘 fetch 쓰지 XHR을 왜 써?" 싶지만, **업로드 진행률만큼은 XHR이 유일한 방법**이다.
> (axios가 `onUploadProgress`를 제공하는 것도 내부적으로 XHR을 쓰기 때문)

### XHR로 진행률 보기
```js
function uploadWithProgress(blob, onProgress) {
  return new Promise((resolve, reject) => {
    const formData = new FormData();
    formData.append("audio", blob, "recording.webm");

    const xhr = new XMLHttpRequest();
    xhr.open("POST", "/api/upload");

    // ⭐ 업로드 진행률
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) {
        onProgress(Math.round((e.loaded / e.total) * 100));
      }
    };

    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) resolve(JSON.parse(xhr.responseText));
      else reject(new Error(`서버 오류: ${xhr.status}`));
    };

    xhr.onerror = () => reject(new Error("네트워크 오류"));

    xhr.send(formData);
  });
}
```

포인트:
- `xhr.upload.onprogress` — **`xhr.onprogress`가 아니라 `xhr.upload.onprogress`** (헷갈림 주의. 앞엣것은 다운로드용)
- 콜백 방식이라 지저분하니 **Promise로 감싸서** async/await처럼 쓴다.

---

### 5. 상태 설계 (4가지 상태로 생각하기) ⭐

비동기 작업은 **성공 아니면 실패**가 아니라 4가지 상태로 본다.

```js
const status = ref("idle");    // idle | uploading | success | error
const progress = ref(0);       // 0 ~ 100
const errorMsg = ref("");
```

| 상태 | 화면 |
|------|------|
| `idle` | [업로드] 버튼 |
| `uploading` | 진행률 바 + 버튼 비활성화 |
| `success` | ✅ 업로드 완료! |
| `error` | ❌ 실패 + [다시 시도] |

> 💡 `isLoading` 불리언 하나로 하면 "실패했는데 로딩도 아니고 성공도 아닌" 상태를 표현 못 한다.
> **문자열 상태(state machine)로 두면 화면 분기가 깔끔해진다.**

---