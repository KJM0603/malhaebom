import { createContext, useContext } from 'react';
import type { useDebateRoomLiveKit } from './useDebateRoomLiveKit';
import type { useDebateRoomState } from './useDebateRoomState';

type DebateRoomStateRuntime = ReturnType<typeof useDebateRoomState>;
type DebateRoomLiveKitRuntime = ReturnType<typeof useDebateRoomLiveKit>;

export interface DebateRoomRuntimeValue extends DebateRoomStateRuntime {
  debateRoomId: number;
  numericCurrentUserId: number;
  isParticipant: boolean;
  liveKit: DebateRoomLiveKitRuntime;
}

export const DebateRoomRuntimeContext = createContext<DebateRoomRuntimeValue | null>(null);

export function useDebateRoomRuntime() {
  const runtime = useContext(DebateRoomRuntimeContext);
  if (!runtime) {
    throw new Error('토론방 runtime provider 안에서 사용해야 합니다.');
  }
  return runtime;
}
