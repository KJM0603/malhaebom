import { apiFetch } from './client';

export interface TokenResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  /** ROLE_NO_INFO | ROLE_STUDENT | ROLE_TEACHER | ROLE_ADMIN */
  role: string;
  onboardingCompleted: boolean;
  suggestedName: string | null;
}

/**
 * 카카오 인가 URL로 리다이렉트할 때 쓰는 redirect_uri.
 * 백엔드 app.auth.kakao.redirect-uri(KAKAO_REDIRECT_URI) 값과 정확히 일치해야 한다.
 */
export function buildKakaoAuthorizeUrl(): string {
  const clientId = import.meta.env.VITE_KAKAO_CLIENT_ID;
  if (!clientId) {
    throw new Error(
      'VITE_KAKAO_CLIENT_ID가 설정되어 있지 않습니다. frontend/.env.local에 카카오 REST API 키를 추가해 주세요.',
    );
  }

  const redirectUri = `${window.location.origin}/oauth/kakao/callback`;
  const params = new URLSearchParams({
    client_id: clientId,
    redirect_uri: redirectUri,
    response_type: 'code',
  });
  return `https://kauth.kakao.com/oauth/authorize?${params.toString()}`;
}

export function kakaoLogin(authorizationCode: string): Promise<TokenResponse> {
  return apiFetch<TokenResponse>('/api/auth/kakao/login', {
    method: 'POST',
    body: { authorizationCode },
  });
}

export function logoutRequest(): Promise<void> {
  return apiFetch<void>('/api/auth/logout', { method: 'POST', auth: true });
}
