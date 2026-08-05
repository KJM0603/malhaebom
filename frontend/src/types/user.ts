export type UserRole = 'student' | 'teacher';

export interface CurrentUser {
  id: string;
  name: string;
  profileImageId: number;
  role: UserRole;
}
