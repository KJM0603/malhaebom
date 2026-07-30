import { apiFetch } from './client';
import type {
  CreateGroupPayload,
  CreateGroupResult,
  GroupStudent,
  GroupSummary,
  JoinGroupPayload,
  JoinGroupResult,
  PageResponse,
} from '../types/group';

export function createGroup(payload: CreateGroupPayload): Promise<CreateGroupResult> {
  return apiFetch<CreateGroupResult>('/api/groups', {
    method: 'POST',
    auth: true,
    body: payload,
  });
}

export function joinGroup(payload: JoinGroupPayload): Promise<JoinGroupResult> {
  return apiFetch<JoinGroupResult>('/api/groups/join', {
    method: 'POST',
    auth: true,
    body: payload,
  });
}

export function fetchManagedGroups(): Promise<GroupSummary[]> {
  return apiFetch<GroupSummary[]>('/api/groups/managed', { auth: true });
}

export function fetchParticipatingGroups(): Promise<GroupSummary[]> {
  return apiFetch<GroupSummary[]>('/api/groups/participating', { auth: true });
}

export interface FetchGroupStudentsParams {
  keyword?: string;
  page?: number;
  size?: number;
}

export function fetchGroupStudents(
  groupId: number,
  { keyword = '', page = 0, size = 10 }: FetchGroupStudentsParams = {},
): Promise<PageResponse<GroupStudent>> {
  const params = new URLSearchParams({ keyword, page: String(page), size: String(size) });
  return apiFetch<PageResponse<GroupStudent>>(`/api/groups/${groupId}/students?${params}`, {
    auth: true,
  });
}

export function fetchGroupStudent(groupId: number, studentId: number): Promise<GroupStudent> {
  return apiFetch<GroupStudent>(`/api/groups/${groupId}/students/${studentId}`, { auth: true });
}
