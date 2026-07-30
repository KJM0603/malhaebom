export interface StoredAuthTokens {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  /** accessToken 만료 시각(epoch ms). */
  expiresAt: number;
}

const STORAGE_KEY = 'malhaebom.auth';

export function loadAuthTokens(): StoredAuthTokens | null {
  const raw = localStorage.getItem(STORAGE_KEY);
  if (!raw) return null;

  try {
    return JSON.parse(raw) as StoredAuthTokens;
  } catch {
    localStorage.removeItem(STORAGE_KEY);
    return null;
  }
}

export function saveAuthTokens(tokens: StoredAuthTokens): void {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(tokens));
}

export function clearAuthTokens(): void {
  localStorage.removeItem(STORAGE_KEY);
}

export interface DecodedAccessToken {
  /** JWT sub 클레임 = 사용자 id. */
  userId: string;
  /** ROLE_NO_INFO | ROLE_STUDENT | ROLE_TEACHER | ROLE_ADMIN */
  role: string;
  /** 만료 시각(epoch seconds). */
  exp: number;
}

/** 서명 검증 없이 payload만 읽는다. 신뢰 판단은 백엔드가 하고, 프론트는 UI 분기용으로만 쓴다. */
export function decodeAccessToken(accessToken: string): DecodedAccessToken | null {
  const payload = accessToken.split('.')[1];
  if (!payload) return null;

  try {
    const base64 = payload.replace(/-/g, '+').replace(/_/g, '/');
    const json = JSON.parse(decodeURIComponent(escape(atob(base64))));
    if (typeof json.sub !== 'string' || typeof json.role !== 'string') return null;
    return { userId: json.sub, role: json.role, exp: json.exp };
  } catch {
    return null;
  }
}
