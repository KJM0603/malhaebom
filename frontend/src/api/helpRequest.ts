import { apiFetch } from './client';
import type { PageResponse } from '../types/group';

export interface CreateHelpRequestPayload {
  reason: string;
  etcText?: string;
}

export interface CreateHelpRequestResult {
  requestId: number;
  debateRoomId: number;
  requesterUserId: number;
  targetTeacherUserId: number;
  reason: string;
  etcText: string | null;
  createdAt: string;
}

export interface HelpRequestLog {
  requestId: number;
  debateRoomId: number;
  roomName: string;
  requesterUserId: number;
  requesterName: string;
  requesterProfileImageId: number | null;
  reason: string;
  etcText: string | null;
  createdAt: string;
  targetTeacherUserId: number;
  targetTeacherName: string | null;
}

export function createHelpRequest(
  debateRoomId: number,
  payload: CreateHelpRequestPayload,
): Promise<CreateHelpRequestResult> {
  return apiFetch<CreateHelpRequestResult>(`/api/debate-rooms/${debateRoomId}/help-requests`, {
    method: 'POST',
    auth: true,
    body: payload,
  });
}

export function fetchGroupHelpRequests(
  groupId: number,
  page = 0,
  size = 10,
): Promise<PageResponse<HelpRequestLog>> {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  return apiFetch<PageResponse<HelpRequestLog>>(`/api/groups/${groupId}/help-requests?${params}`, {
    auth: true,
  });
}
