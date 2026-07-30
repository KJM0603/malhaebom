import { apiFetch } from './client';

export interface WithdrawalResult {
  userId: number;
  withdrawnAt: string;
}

export function withdrawAccount(): Promise<WithdrawalResult> {
  return apiFetch<WithdrawalResult>('/api/users/me', { method: 'DELETE', auth: true });
}
