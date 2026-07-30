import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { logoutRequest, type TokenResponse } from '../api/auth';
import { AuthExpiredError } from '../api/client';
import {
  completeOnboarding,
  fetchOnboardingStatus,
  type CompleteOnboardingInput,
} from '../api/onboarding';
import {
  clearAuthTokens,
  decodeAccessToken,
  loadAuthTokens,
  saveAuthTokens,
} from '../utils/authStorage';
import type { CurrentUser, UserRole } from '../types/user';

const PLACEHOLDER_USER: CurrentUser = {
  id: '',
  name: '',
  profileImageId: 1,
  role: 'student',
};

export type AuthStatus = 'loading' | 'anonymous' | 'needsOnboarding' | 'ready';

function toUserRole(role: string | null | undefined): UserRole {
  return role === 'TEACHER' || role === 'ROLE_TEACHER' ? 'teacher' : 'student';
}

interface CurrentUserContextValue {
  /**
   * 'loading': 저장된 토큰으로 로그인 상태 복원 중
   * 'anonymous': 로그인 안 됨 (토큰 없음/만료)
   * 'needsOnboarding': 로그인은 됐지만 온보딩 미완료
   * 'ready': 로그인 + 온보딩 완료. 이때만 user가 실제 데이터를 담고 있다.
   */
  status: AuthStatus;
  user: CurrentUser;
  setProfileImageId: (profileImageId: number) => void;
  /** 로그인·역할 전환 API가 붙기 전까지, 개발 중 교사/학생 화면을 둘 다 확인하기 위한 목업 전용 함수. */
  setRole: (role: UserRole) => void;
  /** 온보딩에서 실명을 입력받아 반영할 때 사용한다. */
  setName: (name: string) => void;
  /** 카카오 로그인 콜백에서 받은 토큰을 저장하고 인증 상태를 갱신한다. */
  loginWithTokens: (tokens: TokenResponse) => Promise<void>;
  /** 온보딩 폼 제출: 백엔드에 반영 후 로컬 유저 상태까지 동기화한다. */
  submitOnboarding: (input: CompleteOnboardingInput) => Promise<void>;
  logout: () => Promise<void>;
}

const CurrentUserContext = createContext<CurrentUserContextValue | null>(null);

export function CurrentUserProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus>('loading');
  const [user, setUser] = useState<CurrentUser>(PLACEHOLDER_USER);

  useEffect(() => {
    const stored = loadAuthTokens();
    if (!stored) {
      setStatus('anonymous');
      return;
    }

    fetchOnboardingStatus()
      .then((onboardingStatus) => {
        const decoded = decodeAccessToken(stored.accessToken);
        if (!onboardingStatus.completed) {
          setStatus('needsOnboarding');
          return;
        }
        setUser((prev) => ({
          ...prev,
          id: decoded?.userId ?? prev.id,
          name: onboardingStatus.realName ?? prev.name,
          profileImageId: onboardingStatus.profileImageId ?? prev.profileImageId,
          role: toUserRole(onboardingStatus.role ?? decoded?.role),
        }));
        setStatus('ready');
      })
      .catch(() => {
        clearAuthTokens();
        setStatus('anonymous');
      });
  }, []);

  const loginWithTokens = useCallback(async (tokens: TokenResponse) => {
    saveAuthTokens({
      accessToken: tokens.accessToken,
      refreshToken: tokens.refreshToken,
      tokenType: tokens.tokenType,
      expiresAt: Date.now() + tokens.expiresIn * 1000,
    });

    const decoded = decodeAccessToken(tokens.accessToken);
    setUser((prev) => ({ ...prev, id: decoded?.userId ?? prev.id }));

    if (!tokens.onboardingCompleted) {
      setUser((prev) => ({
        ...prev,
        name: tokens.suggestedName ?? prev.name,
        role: toUserRole(tokens.role),
      }));
      setStatus('needsOnboarding');
      return;
    }

    // TokenResponse에는 profileImageId가 없어서, 온보딩 완료 계정은 실제 프로필을
    // 다시 조회해야 방금 수정한 프로필 이미지가 재로그인 시에도 그대로 반영된다.
    try {
      const onboardingStatus = await fetchOnboardingStatus();
      setUser((prev) => ({
        ...prev,
        name: onboardingStatus.realName ?? tokens.suggestedName ?? prev.name,
        profileImageId: onboardingStatus.profileImageId ?? prev.profileImageId,
        role: toUserRole(onboardingStatus.role ?? tokens.role),
      }));
    } catch {
      setUser((prev) => ({
        ...prev,
        name: tokens.suggestedName ?? prev.name,
        role: toUserRole(tokens.role),
      }));
    }
    setStatus('ready');
  }, []);

  const submitOnboarding = useCallback(async (input: CompleteOnboardingInput) => {
    const result = await completeOnboarding(input);
    setUser((prev) => ({
      ...prev,
      name: result.realName ?? prev.name,
      profileImageId: result.profileImageId ?? prev.profileImageId,
      role: toUserRole(result.role),
    }));
    setStatus('ready');
  }, []);

  const logout = useCallback(async () => {
    try {
      await logoutRequest();
    } catch (error) {
      // AuthExpiredError면 이미 로그아웃된 것과 다름없으니 무시하고 로컬 상태만 정리한다.
      if (!(error instanceof AuthExpiredError)) {
        console.warn('로그아웃 요청 실패', error);
      }
    }
    clearAuthTokens();
    setUser(PLACEHOLDER_USER);
    setStatus('anonymous');
  }, []);

  const value = useMemo<CurrentUserContextValue>(
    () => ({
      status,
      user,
      setProfileImageId: (profileImageId: number) =>
        setUser((prev) => ({ ...prev, profileImageId })),
      setRole: (role: UserRole) => setUser((prev) => ({ ...prev, role })),
      setName: (name: string) => setUser((prev) => ({ ...prev, name })),
      loginWithTokens,
      submitOnboarding,
      logout,
    }),
    [status, user, loginWithTokens, submitOnboarding, logout],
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
