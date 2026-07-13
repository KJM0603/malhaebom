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


### day02