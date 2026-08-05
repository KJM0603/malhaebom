import { apiFetch } from './client';

export interface WaitingRoomParticipant {
  userId: string;
  userName: string;
  profileImageId: number | null;
  team: string | null;
  ready: boolean;
  audioEnabled: boolean;
  videoEnabled: boolean;
  slotOrders: number[];
}

export interface WaitingRoomSpectator {
  userId: string;
  userName: string;
  profileImageId: number | null;
}

export interface WaitingRoomSlot {
  stepOrder: number;
  side: string;
  roleLabel: string;
  speechSeconds: number;
  occupantUserId: string | null;
  occupantName: string | null;
  occupantProfileImageId: number | null;
}

export type WaitingRoomStatus = 'WAITING' | 'PREPARING' | 'IN_PROGRESS' | 'FINISHED';

export interface WaitingRoomState {
  debateRoomId: number;
  roomName?: string | null;
  debateTopic?: string | null;
  status: WaitingRoomStatus;
  paused: boolean;
  stateVersion: number;
  hostUserId: string;
  teacherUserId: string | null;
  participantCount: number;
  canStart: boolean;
  currentStageOrder: number | null;
  currentSpeakerIds: string[];
  remainingStageTimeSeconds: number | null;
  stageElapsedSeconds: number | null;
  stageEndsAt: string | null;
  teamTotalTimeSeconds: Record<string, number>;
  remainingTeamTimeSeconds: Record<string, number>;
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
    method: 'DELETE',
    auth: true,
  });
}

export function selectWaitingRoomRole(
  debateRoomId: number,
  stepOrder: number,
  side: 'pro' | 'con',
): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/role'), {
    method: 'POST',
    auth: true,
    body: { stepOrder, side },
  });
}

export function releaseWaitingRoomRole(
  debateRoomId: number,
  stepOrder: number,
  side: 'pro' | 'con',
): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/role/release'), {
    method: 'POST',
    auth: true,
    body: { stepOrder, side },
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

export function advanceWaitingRoom(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/advance'), {
    method: 'POST',
    auth: true,
  });
}

export function pauseWaitingRoom(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/pause'), {
    method: 'POST',
    auth: true,
  });
}

export function resumeWaitingRoom(debateRoomId: number): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(roomPath(debateRoomId, '/resume'), {
    method: 'POST',
    auth: true,
  });
}

export type ParticipantMediaType = 'audio' | 'video';

export function setParticipantMedia(
  debateRoomId: number,
  userId: string,
  mediaType: ParticipantMediaType,
  enabled: boolean,
): Promise<WaitingRoomState> {
  return apiFetch<WaitingRoomState>(
    roomPath(debateRoomId, `/participants/${encodeURIComponent(userId)}/media`),
    {
      method: 'PATCH',
      auth: true,
      body: { mediaType, enabled },
    },
  );
}
