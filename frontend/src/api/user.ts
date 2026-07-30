import { apiFetch } from './client';

export interface WithdrawalResult {
  userId: number;
  withdrawnAt: string;
}

export function withdrawAccount(): Promise<WithdrawalResult> {
  return apiFetch<WithdrawalResult>('/api/users/me', { method: 'DELETE', auth: true });
}

export interface ProfileImageUpdateResult {
  userId: number;
  profileImageId: number;
}

/** profileImageId는 1~8 (AVATARS 배열 순서와 매핑, findAvatarByProfileImageId 참고). */
export function updateProfileImage(profileImageId: number): Promise<ProfileImageUpdateResult> {
  return apiFetch<ProfileImageUpdateResult>('/api/users/me/profile', {
    method: 'PATCH',
    auth: true,
    body: { profileImageId },
  });
}
