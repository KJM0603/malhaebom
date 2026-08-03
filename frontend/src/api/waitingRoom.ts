import { apiFetch } from './client';

export interface WaitingRoomParticipant {
  userId: number;
  userName: string;
  team: string | null;
  ready: boolean;
  slotOrders: number[];
}

export interface WaitingRoomSpectator {
  userId: number;
  userName: string;
}

export interface WaitingRoomSlot {
  stepOrder: number;
  side: string;
  roleLabel: string;
  occupantUserId: number | null;
  occupantName: string | null;
}

export interface WaitingRoomState {
  debateRoomId: number;
  status: 'WAITING' | 'IN_PROGRESS';
  hostUserId: number;
  participantCount: number;
  canStart: boolean;
  participants: WaitingRoomParticipant[];
  spectators: WaitingRoomSpectator[];
  slots: WaitingRoomSlot[];
}

const roomPath = (debateRoomId: number, suffix: string) =>
  `/api/debate-rooms/${debateRoomId}${suffix}`;

export function fetchWaitingRoomState(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/participants'), { auth: true });
}

export function enterWaitingRoom(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/enter'), {
    method: 'POST',
    auth: true,
  });
}

export function leaveWaitingRoom(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/leave'), {
    method: 'POST',
    auth: true,
  });
}

export function selectWaitingRoomRole(
  debateRoomId: number,
  stepOrder: number,
): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/role'), {
    method: 'POST',
    auth: true,
    body: { stepOrder },
  });
}

export function resetWaitingRoomRoles(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/role/reset'), {
    method: 'POST',
    auth: true,
  });
}

export function spectateWaitingRoom(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/spectate'), {
    method: 'POST',
    auth: true,
  });
}

export function toggleWaitingRoomSpectator(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/spectate/toggle'), {
    method: 'PATCH',
    auth: true,
  });
}

export function setWaitingRoomReady(
  debateRoomId: number,
  ready: boolean,
): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/ready'), {
    method: 'POST',
    auth: true,
    body: { ready },
  });
}

export function startWaitingRoom(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/start'), {
    method: 'POST',
    auth: true,
  });
}
