import { createContext, useContext, useMemo, useState, type ReactNode } from 'react';
import type { CurrentUser, UserRole } from '../types/user';

/**
 * 로그인 API가 아직 없어 목데이터로 시작한다. 실제 인증이 붙으면 이 Provider
 * 내부만 API 호출(GET /api/users/me 등)로 교체하면 되고, useCurrentUser를
 * 쓰는 화면 쪽 코드는 바꿀 필요가 없다.
 */
const MOCK_CURRENT_USER: CurrentUser = {
  id: 'u1',
  name: '최유나',
  avatarId: 'panda',
  role: 'student',
  groupName: '4학년 2반 토론반',
  discussionCount: 3,
};

interface CurrentUserContextValue {
  user: CurrentUser;
  setAvatarId: (avatarId: string) => void;
  /** 로그인·역할 전환 API가 붙기 전까지, 개발 중 교사/학생 화면을 둘 다 확인하기 위한 목업 전용 함수. */
  setRole: (role: UserRole) => void;
  /** 온보딩에서 실명을 입력받아 반영할 때 사용한다. */
  setName: (name: string) => void;
}

const CurrentUserContext = createContext<CurrentUserContextValue | null>(null);

export function CurrentUserProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<CurrentUser>(MOCK_CURRENT_USER);

  const value = useMemo<CurrentUserContextValue>(
    () => ({
      user,
      setAvatarId: (avatarId: string) => setUser((prev) => ({ ...prev, avatarId })),
      setRole: (role: UserRole) => setUser((prev) => ({ ...prev, role })),
      setName: (name: string) => setUser((prev) => ({ ...prev, name })),
    }),
    [user],
  );

  return <CurrentUserContext.Provider value={value}>{children}</CurrentUserContext.Provider>;
}

export function useCurrentUser() {
  const ctx = useContext(CurrentUserContext);
  if (!ctx) {
    throw new Error('useCurrentUser must be used within a CurrentUserProvider');
  }
  return ctx;
}
