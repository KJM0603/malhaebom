import { apiFetch } from './client';

export type LiveKitParticipantType = 'PARTICIPANT' | 'SPECTATOR';

export interface LiveKitTokenData {
  serverUrl: string;
  token: string;
  roomName: string;
  identity: string;
  expiresInSeconds: number;
}

interface ApiResponse<T> {
  success: boolean;
  data: T | null;
  error: { code: string; message: string } | null;
}

/** 개발용 더미 사용자로 LiveKit 접속 JWT를 발급받는다. */
export async function requestLiveKitToken(
  debateRoomId: number,
  userId: number,
  participantType: LiveKitParticipantType,
): Promise<LiveKitTokenData> {
  const response = await fetch('/api/dev/livekit/token', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Dummy-User-Id': String(userId),
    },
    body: JSON.stringify({ debateRoomId, participantType }),
  });

  let body: ApiResponse<LiveKitTokenData>;
  try {
    body = (await response.json()) as ApiResponse<LiveKitTokenData>;
  } catch {
    throw new Error('Backend 응답을 읽을 수 없습니다.');
  }

  if (!response.ok || !body.success || !body.data) {
    throw new Error(body.error?.message ?? 'LiveKit 접속 토큰을 발급받지 못했습니다.');
  }

  return body.data;
}

/** Returns a token for the authenticated user's role in the debate room. */
export function requestDebateRoomLiveKitToken(debateRoomId: number): Promise<LiveKitTokenData> {
  return apiFetch<LiveKitTokenData>(`/api/debate-rooms/${debateRoomId}/livekit/token`, {
    method: 'POST',
    auth: true,
  });
}

/** Reapplies the current server-side mute policy after this participant publishes new tracks. */
export function reconcileDebateRoomLiveKit(debateRoomId: number): Promise<void> {
  return apiFetch<void>(`/api/debate-rooms/${debateRoomId}/livekit/reconcile`, {
    method: 'POST',
    auth: true,
  });
}

/** Grants publish permission to the currently connected, server-verified participant. */
export function activateDebateRoomLiveKitParticipant(debateRoomId: number): Promise<void> {
  return apiFetch<void>(`/api/debate-rooms/${debateRoomId}/livekit/activate`, {
    method: 'POST',
    auth: true,
  });
}
