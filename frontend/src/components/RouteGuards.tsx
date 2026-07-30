import type { ReactNode } from 'react';
import { Navigate } from 'react-router-dom';
import { useCurrentUser } from '../hooks/useCurrentUser';

/** 로그인 + 온보딩 완료까지 끝난 사용자만 들어올 수 있는 화면을 감싼다. */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { status } = useCurrentUser();

  if (status === 'loading') return null;
  if (status === 'anonymous') return <Navigate to="/login" replace />;
  if (status === 'needsOnboarding') return <Navigate to="/onboarding" replace />;
  return <>{children}</>;
}

/** 로그인만 되어 있으면 되는 화면(온보딩 페이지)을 감싼다. */
export function RequireLoggedIn({ children }: { children: ReactNode }) {
  const { status } = useCurrentUser();

  if (status === 'loading') return null;
  if (status === 'anonymous') return <Navigate to="/login" replace />;
  if (status === 'ready') return <Navigate to="/" replace />;
  return <>{children}</>;
}
