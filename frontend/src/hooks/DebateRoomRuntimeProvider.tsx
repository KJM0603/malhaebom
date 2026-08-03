import { useMemo } from 'react';
import { Outlet, useLocation, useParams } from 'react-router-dom';
import { DebateRoomRuntimeContext, type DebateRoomRuntimeValue } from './useDebateRoomRuntime';
import { useCurrentUser } from './useCurrentUser';
import { useDebateRoomLiveKit } from './useDebateRoomLiveKit';
import { useDebateRoomState } from './useDebateRoomState';

export function DebateRoomRuntimeProvider() {
  const { roomId = '' } = useParams<{ roomId: string }>();
  const location = useLocation();
  const { user } = useCurrentUser();
  const debateRoomId = Number(roomId);
  const stateRuntime = useDebateRoomState(debateRoomId, {
    ensureEntered: location.pathname.endsWith('/lobby'),
    currentUserId: user.id,
    forceSpectator: user.role === 'teacher',
  });
  const currentUserId = user.id.replace(/^u/, '');
  const isParticipant =
    stateRuntime.state?.participants.some((participant) => participant.userId === currentUserId) ??
    false;
  const isTeacherPublisher =
    user.role === 'teacher' && stateRuntime.state?.teacherUserId === currentUserId;
  const liveKit = useDebateRoomLiveKit(debateRoomId, {
    enabled: !!stateRuntime.state && stateRuntime.state.status !== 'FINISHED',
    canPublish: isParticipant || isTeacherPublisher,
    requiresActivation: isParticipant,
  });
  const value = useMemo<DebateRoomRuntimeValue>(
    () => ({
      ...stateRuntime,
      debateRoomId,
      currentUserId,
      isParticipant,
      liveKit,
    }),
    [currentUserId, debateRoomId, isParticipant, liveKit, stateRuntime],
  );

  return (
    <DebateRoomRuntimeContext.Provider value={value}>
      <Outlet />
    </DebateRoomRuntimeContext.Provider>
  );
}
