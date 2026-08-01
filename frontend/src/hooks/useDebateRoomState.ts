import { useCallback, useEffect, useRef, useState } from 'react';
import { Client, type IMessage, type StompSubscription } from '@stomp/stompjs';
import SockJS from 'sockjs-client';
import {
  enterWaitingRoom,
  fetchWaitingRoomState,
  leaveWaitingRoom,
  spectateWaitingRoom,
  type WaitingRoomState,
} from '../api/waitingRoom';
import { loadAuthTokens } from '../utils/authStorage';

interface DebateRoomStateEvent {
  type?: 'CONTROL_RETRYING' | 'CONTROL_FAILED' | string;
  state?: WaitingRoomState;
}

interface UseDebateRoomStateOptions {
  ensureEntered?: boolean;
  currentUserId?: string;
}

export function useDebateRoomState(
  debateRoomId: number,
  { ensureEntered = false, currentUserId = '' }: UseDebateRoomStateOptions = {},
) {
  const [state, setState] = useState<WaitingRoomState | null>(null);
  const [error, setError] = useState('');
  const [connected, setConnected] = useState(false);
  const stateVersionRef = useRef(-1);
  const ensureEnteredRef = useRef(ensureEntered);
  const pendingLeaveRef = useRef<{
    debateRoomId: number;
    timer: ReturnType<typeof setTimeout>;
  } | null>(null);
  ensureEnteredRef.current = ensureEntered;

  const applyState = useCallback((nextState: WaitingRoomState) => {
    if (nextState.stateVersion <= stateVersionRef.current) {
      return false;
    }
    stateVersionRef.current = nextState.stateVersion;
    setState(nextState);
    return true;
  }, []);

  useEffect(() => {
    if (pendingLeaveRef.current?.debateRoomId === debateRoomId) {
      clearTimeout(pendingLeaveRef.current.timer);
      pendingLeaveRef.current = null;
    }

    if (!Number.isSafeInteger(debateRoomId) || debateRoomId <= 0) {
      setError('올바른 토론방 번호가 필요합니다.');
      return;
    }

    stateVersionRef.current = -1;
    setState(null);
    setConnected(false);
    setError('');

    let cancelled = false;
    let subscription: StompSubscription | undefined;
    const client = new Client({
      webSocketFactory: () => new SockJS('/ws') as unknown as WebSocket,
      beforeConnect: () => {
        const tokens = loadAuthTokens();
        client.connectHeaders = tokens ? { Authorization: `Bearer ${tokens.accessToken}` } : {};
      },
      reconnectDelay: 1000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
      onConnect: () => {
        if (cancelled) return;
        setConnected(true);
        subscription = client.subscribe(
          `/topic/debate-rooms/${debateRoomId}/state`,
          (message: IMessage) => {
            if (cancelled) return;
            try {
              const event = JSON.parse(message.body) as DebateRoomStateEvent;
              if (event.type === 'CONTROL_RETRYING') {
                setError('미디어 전환을 다시 시도하고 있습니다.');
              } else if (event.type === 'CONTROL_FAILED') {
                setError(
                  '미디어 전환에 실패해 이전 토론 상태를 유지했습니다. 연결을 확인한 뒤 다시 시도해 주세요.',
                );
              } else if (event.state && applyState(event.state)) {
                setError('');
              }
            } catch {
              setError('토론방 상태 이벤트를 읽지 못했습니다.');
            }
          },
        );
        void syncSnapshot();
      },
      onDisconnect: () => setConnected(false),
      onWebSocketClose: () => setConnected(false),
      onStompError: () => setError('토론방 실시간 연결에 문제가 있습니다.'),
      onWebSocketError: () => setError('토론방 실시간 연결에 문제가 있습니다.'),
    });

    const syncSnapshot = async () => {
      try {
        let nextState = await fetchWaitingRoomState(debateRoomId);
        if (
          ensureEnteredRef.current &&
          !nextState.participants.some((item) => item.userId === currentUserId) &&
          !nextState.spectators.some((item) => item.userId === currentUserId)
        ) {
          if (nextState.status === 'WAITING') {
            nextState = await enterWaitingRoom(debateRoomId);
          } else if (nextState.status === 'PREPARING' || nextState.status === 'IN_PROGRESS') {
            nextState = await spectateWaitingRoom(debateRoomId);
          }
        }
        if (!cancelled) {
          applyState(nextState);
          setError('');
        }
      } catch (reason) {
        if (!cancelled) {
          setError(reason instanceof Error ? reason.message : '토론방 상태를 불러오지 못했습니다.');
        }
      }
    };

    void syncSnapshot();
    client.activate();
    const leaveOnPageHide = (event: PageTransitionEvent) => {
      if (event.persisted) {
        return;
      }
      const tokens = loadAuthTokens();
      if (!tokens) {
        return;
      }
      void fetch(`/api/debate-rooms/${debateRoomId}/leave`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${tokens.accessToken}` },
        keepalive: true,
      });
    };
    window.addEventListener('pagehide', leaveOnPageHide);

    return () => {
      cancelled = true;
      subscription?.unsubscribe();
      void client.deactivate();
      window.removeEventListener('pagehide', leaveOnPageHide);
      setConnected(false);
      const leavingRoomId = debateRoomId;
      const timer = setTimeout(() => {
        if (pendingLeaveRef.current?.timer === timer) {
          pendingLeaveRef.current = null;
        }
        void leaveWaitingRoom(leavingRoomId).catch(() => undefined);
      }, 0);
      pendingLeaveRef.current = { debateRoomId: leavingRoomId, timer };
    };
  }, [applyState, currentUserId, debateRoomId]);

  const refresh = useCallback(async () => {
    const nextState = await fetchWaitingRoomState(debateRoomId);
    applyState(nextState);
    return nextState;
  }, [applyState, debateRoomId]);

  return { state, error, connected, applyState, refresh };
}
