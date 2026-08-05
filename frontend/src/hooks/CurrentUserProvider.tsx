import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react';
import { logoutRequest, type TokenResponse } from '../api/auth';
import { AuthExpiredError } from '../api/client';
import {
  completeOnboarding,
  fetchOnboardingStatus,
  type CompleteOnboardingInput,
} from '../api/onboarding';
import type { CurrentUser, UserRole } from '../types/user';
import {
  clearAuthTokens,
  decodeAccessToken,
  loadAuthTokens,
  saveAuthTokens,
} from '../utils/authStorage';
import {
  CurrentUserContext,
  type AuthStatus,
  type CurrentUserContextValue,
} from './useCurrentUser';

const PLACEHOLDER_USER: CurrentUser = {
  id: '',
  name: '',
  profileImageId: 1,
  role: 'student',
};

function toUserRole(role: string | null | undefined): UserRole {
  return role === 'TEACHER' || role === 'ROLE_TEACHER' ? 'teacher' : 'student';
}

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
        setUser((previous) => ({
          ...previous,
          id: decoded?.userId ?? previous.id,
          name: onboardingStatus.realName ?? previous.name,
          profileImageId: onboardingStatus.profileImageId ?? previous.profileImageId,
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
    setUser((previous) => ({ ...previous, id: decoded?.userId ?? previous.id }));

    if (!tokens.onboardingCompleted) {
      setUser((previous) => ({
        ...previous,
        name: tokens.suggestedName ?? previous.name,
        role: toUserRole(tokens.role),
      }));
      setStatus('needsOnboarding');
      return;
    }

    try {
      const onboardingStatus = await fetchOnboardingStatus();
      setUser((previous) => ({
        ...previous,
        name: onboardingStatus.realName ?? tokens.suggestedName ?? previous.name,
        profileImageId: onboardingStatus.profileImageId ?? previous.profileImageId,
        role: toUserRole(onboardingStatus.role ?? tokens.role),
      }));
    } catch {
      setUser((previous) => ({
        ...previous,
        name: tokens.suggestedName ?? previous.name,
        role: toUserRole(tokens.role),
      }));
    }
    setStatus('ready');
  }, []);

  const submitOnboarding = useCallback(async (input: CompleteOnboardingInput) => {
    const result = await completeOnboarding(input);
    setUser((previous) => ({
      ...previous,
      name: result.realName ?? previous.name,
      profileImageId: result.profileImageId ?? previous.profileImageId,
      role: toUserRole(result.role),
    }));
    setStatus('ready');
  }, []);

  const logout = useCallback(async () => {
    try {
      await logoutRequest();
    } catch (error) {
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
        setUser((previous) => ({ ...previous, profileImageId })),
      setRole: (role: UserRole) => setUser((previous) => ({ ...previous, role })),
      setName: (name: string) => setUser((previous) => ({ ...previous, name })),
      loginWithTokens,
      submitOnboarding,
      logout,
    }),
    [status, user, loginWithTokens, submitOnboarding, logout],
  );

  return <CurrentUserContext.Provider value={value}>{children}</CurrentUserContext.Provider>;
}
