import { apiFetch } from './client';

export type OnboardingStatusRole = 'STUDENT' | 'TEACHER' | 'ADMIN';

export interface OnboardingStatus {
  completed: boolean;
  realName: string | null;
  profileImageId: number | null;
  role: OnboardingStatusRole | null;
}

export function fetchOnboardingStatus(): Promise<OnboardingStatus> {
  return apiFetch<OnboardingStatus>('/api/onboarding/status', { auth: true });
}

export interface CompleteOnboardingInput {
  realName: string;
  profileImageId: number;
  role: 'STUDENT' | 'TEACHER';
  /** role이 TEACHER일 때만 필요한 5자리 교사 인증 코드. */
  teacherInviteCode?: string;
}

export function completeOnboarding(input: CompleteOnboardingInput): Promise<OnboardingStatus> {
  return apiFetch<OnboardingStatus>('/api/onboarding', {
    method: 'POST',
    auth: true,
    body: input,
  });
}
