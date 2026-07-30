import { apiFetch } from './client';
import type {
  DebateRoomCreateRequest,
  DebateRoomListResult,
  DebateRoomResult,
} from '../types/discussionRoom';

export function createDebateRoom(payload: DebateRoomCreateRequest): Promise<DebateRoomResult> {
  return apiFetch<DebateRoomResult>('/api/debate-rooms', {
    method: 'POST',
    auth: true,
    body: payload,
  });
}

export function fetchDebateRooms(groupId: number, page = 0): Promise<DebateRoomListResult> {
  const params = new URLSearchParams({ groupId: String(groupId), page: String(page) });
  return apiFetch<DebateRoomListResult>(`/api/debate-rooms?${params}`, { auth: true });
}

/** 백엔드 명세상 삭제 동작이 PATCH로 정의되어 있다. */
export function deleteDebateRoom(debateRoomId: number): Promise<DebateRoomResult> {
  return apiFetch<DebateRoomResult>(`/api/debate-rooms/${debateRoomId}`, {
    method: 'PATCH',
    auth: true,
  });
}
