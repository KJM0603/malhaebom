import { clearAuthTokens, loadAuthTokens, saveAuthTokens } from '../utils/authStorage';

interface ApiSuccessBody<T> {
  success: true;
  data: T;
}

interface ApiErrorBody {
  success: false;
  error: { code: string; message: string } | null;
}

type ApiBody<T> = ApiSuccessBody<T> | ApiErrorBody;

export class ApiError extends Error {
  code: string;

  constructor(code: string, message: string) {
    super(message);
    this.code = code;
  }
}

/** accessToken이 만료됐고 refresh도 실패해서 재로그인이 필요할 때 던진다. */
export class AuthExpiredError extends Error {}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'DELETE';
  body?: unknown;
  /** true면 Authorization 헤더를 붙이고, 401 시 refresh 후 1회 재시도한다. */
  auth?: boolean;
}

let refreshPromise: Promise<string> | null = null;

/** /api/auth/refresh를 동시에 여러 번 부르지 않도록 진행 중인 refresh를 공유한다. */
async function refreshAccessToken(): Promise<string> {
  if (refreshPromise) return refreshPromise;

  refreshPromise = (async () => {
    const stored = loadAuthTokens();
    if (!stored) throw new AuthExpiredError();

    const response = await fetch('/api/auth/refresh', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: stored.refreshToken }),
    });
    const body = (await response.json().catch(() => null)) as ApiBody<{
      accessToken: string;
      refreshToken: string;
      tokenType: string;
      expiresIn: number;
    }> | null;

    if (!response.ok || !body || !body.success) {
      clearAuthTokens();
      throw new AuthExpiredError();
    }

    saveAuthTokens({
      accessToken: body.data.accessToken,
      refreshToken: body.data.refreshToken,
      tokenType: body.data.tokenType,
      expiresAt: Date.now() + body.data.expiresIn * 1000,
    });
    return body.data.accessToken;
  })();

  try {
    return await refreshPromise;
  } finally {
    refreshPromise = null;
  }
}

async function doFetch(path: string, options: RequestOptions, accessToken: string | null) {
  const headers: Record<string, string> = { 'Content-Type': 'application/json' };
  if (options.auth && accessToken) {
    headers.Authorization = `Bearer ${accessToken}`;
  }

  return fetch(path, {
    method: options.method ?? 'GET',
    headers,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  });
}

/** ApiResponse<T> 래핑을 벗기고, 인증 필요 요청은 401 시 refresh 후 한 번 재시도한다. */
export async function apiFetch<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const stored = options.auth ? loadAuthTokens() : null;
  if (options.auth && !stored) throw new AuthExpiredError();

  let response = await doFetch(path, options, stored?.accessToken ?? null);

  if (response.status === 401 && options.auth) {
    const newAccessToken = await refreshAccessToken();
    response = await doFetch(path, options, newAccessToken);
  }

  if (response.status === 204) {
    if (!response.ok) throw new ApiError('UNKNOWN', '요청을 처리하지 못했습니다.');
    return undefined as T;
  }

  const body = (await response.json().catch(() => null)) as ApiBody<T> | null;

  if (!response.ok || !body || !body.success) {
    const error = body && !body.success ? body.error : null;
    throw new ApiError(error?.code ?? 'UNKNOWN', error?.message ?? '요청을 처리하지 못했습니다.');
  }

  return body.data;
}
