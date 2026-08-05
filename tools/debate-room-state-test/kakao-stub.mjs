import http from 'node:http';

const port = Number(process.env.KAKAO_STUB_PORT ?? 18081);
const users = {
  teacher: {
    id: 9_000_000_001,
    email: 'dummy-1@example.com',
    nickname: '개발 교사',
  },
  student: {
    id: 9_000_000_002,
    email: 'dummy-2@example.com',
    nickname: '개발 학생',
  },
  student2: {
    id: 9_000_000_003,
    email: 'dummy-3@example.com',
    nickname: '개발 학생 2',
  },
};

function sendJson(response, statusCode, body) {
  response.writeHead(statusCode, { 'Content-Type': 'application/json' });
  response.end(JSON.stringify(body));
}

const server = http.createServer((request, response) => {
  if (request.method === 'GET' && request.url === '/health') {
    sendJson(response, 200, { status: 'ok' });
    return;
  }

  if (request.method === 'POST' && request.url === '/oauth/token') {
    let body = '';
    request.setEncoding('utf8');
    request.on('data', (chunk) => {
      body += chunk;
    });
    request.on('end', () => {
      const code = new URLSearchParams(body).get('code');
      if (!code || !(code in users)) {
        sendJson(response, 400, { error: 'invalid_grant' });
        return;
      }
      sendJson(response, 200, {
        token_type: 'bearer',
        access_token: code,
        expires_in: 3600,
      });
    });
    return;
  }

  if (request.method === 'GET' && request.url === '/v2/user/me') {
    const token = request.headers.authorization?.replace(/^Bearer\s+/i, '');
    const user = token ? users[token] : undefined;
    if (!user) {
      sendJson(response, 401, { code: -401 });
      return;
    }
    sendJson(response, 200, {
      id: user.id,
      kakao_account: {
        email: user.email,
        profile: { nickname: user.nickname },
      },
    });
    return;
  }

  sendJson(response, 404, { error: 'not_found' });
});

server.listen(port, '0.0.0.0', () => {
  console.log(`Kakao test stub listening on ${port}`);
});
