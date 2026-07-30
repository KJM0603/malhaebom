import { createContext, useContext } from 'react';
import type { TokenResponse } from '../api/auth';
import type { CompleteOnboardingInput } from '../api/onboarding';
import type { CurrentUser, UserRole } from '../types/user';

export type AuthStatus = 'loading' | 'anonymous' | 'needsOnboarding' | 'ready';

export interface CurrentUserContextValue {
  status: AuthStatus;
  user: CurrentUser;
  setProfileImageId: (profileImageId: number) => void;
  setRole: (role: UserRole) => void;
  setName: (name: string) => void;
  loginWithTokens: (tokens: TokenResponse) => Promise<void>;
  submitOnboarding: (input: CompleteOnboardingInput) => Promise<void>;
  logout: () => Promise<void>;
}

export const CurrentUserContext = createContext<CurrentUserContextValue | null>(null);

export function useCurrentUser() {
  const context = useContext(CurrentUserContext);
  if (!context) {
    throw new Error('useCurrentUser must be used within a CurrentUserProvider');
  }
  return context;
}
