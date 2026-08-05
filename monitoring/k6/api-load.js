// Backend API 부하 테스트 (동시 사용자 20명 목표 검증)
//
// 사용법:
//   k6 run -e TOKEN=<accessToken> -e ROLE=student monitoring/k6/api-load.js
//
// TOKEN: dev 사이트 로그인 후 브라우저 DevTools > Network 탭에서 아무 /api 요청의
//        Authorization: Bearer 뒤의 값을 복사한다. (Access Token TTL 30분)
// ROLE:  student | teacher — 토큰 사용자의 역할과 일치해야 403이 나지 않는다.
// BASE_URL 기본값은 dev 서버다.

import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'https://i15a605.p.ssafy.io:8090';
const TOKEN = __ENV.TOKEN;
const ROLE = __ENV.ROLE || 'student';

if (!TOKEN) {
  throw new Error('TOKEN 환경변수가 필요합니다. -e TOKEN=<accessToken>');
}

const ENDPOINTS =
  ROLE === 'teacher'
    ? [
        '/api/groups/managed',
        '/api/notifications?page=0&size=20',
        '/api/notifications/unread-count',
      ]
    : ['/api/groups/participating', '/api/users/me/student-profile'];

export const options = {
  scenarios: {
    ramp: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '30s', target: 5 }, // 워밍업
        { duration: '1m', target: 20 }, // 목표 부하까지 상승
        { duration: '2m', target: 20 }, // 목표 부하 유지
        { duration: '30s', target: 0 }, // 정리
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<500'],
  },
};

export default function () {
  for (const path of ENDPOINTS) {
    const res = http.get(`${BASE_URL}${path}`, {
      headers: { Authorization: `Bearer ${TOKEN}` },
      tags: { endpoint: path },
    });
    check(res, {
      'status 200': (r) => r.status === 200,
    });
    sleep(1);
  }
}
