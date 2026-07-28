export type UserRole = 'student' | 'teacher';

export interface CurrentUser {
  id: string;
  name: string;
  avatarId: string;
  role: UserRole;
  groupName: string;
  discussionCount: number;
}
