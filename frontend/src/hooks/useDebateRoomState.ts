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
  type?: 'CONTROL_RETRYING' | 'CONTROL_FAILED' | 'DEBATE_ABORTED' | string;
  state?: WaitingRoomState;
  message?: string;
}

export interface DebateRoomChatMessage {
  id: string;
  senderId: string;
  senderName: string;
  content: string;
  sentAt: Date;
}

interface ChatMessageResponse {
  senderId: number | string;
  senderName: string;
  content: string;
  sentAt: string;
}

interface UseDebateRoomStateOptions {
  ensureEntered?: boolean;
  currentUserId?: string;
  /** true면 대기방 상태와 무관하게 항상 관전자로만 입장시킨다(예: 그룹 관리자). */
  forceSpectator?: boolean;
}

function toChatMessage(raw: ChatMessageResponse): DebateRoomChatMessage {
  return {
    id: `${raw.senderId}-${raw.sentAt}-${raw.content}`,
    senderId: String(raw.senderId),
    senderName: raw.senderName,
    content: raw.content,
    sentAt: new Date(raw.sentAt),
  };
}

export function useDebateRoomState(
  debateRoomId: number,
  {
    ensureEntered = false,
    currentUserId = '',
    forceSpectator = false,
  }: UseDebateRoomStateOptions = {},
) {
  const [state, setState] = useState<WaitingRoomState | null>(null);
  const [error, setError] = useState('');
  const [connected, setConnected] = useState(false);
  const [chatMessages, setChatMessages] = useState<DebateRoomChatMessage[]>([]);
  const [chatError, setChatError] = useState('');
  const [abortedNotice, setAbortedNotice] = useState('');
  const clientRef = useRef<Client | null>(null);
  const stateVersionRef = useRef(-1);
  const ensureEnteredRef = useRef(ensureEntered);
  const forceSpectatorRef = useRef(forceSpectator);
  const pendingLeaveRef = useRef<{
    debateRoomId: number;
    timer: ReturnType<typeof setTimeout>;
  } | null>(null);
  const explicitLeaveRef = useRef(false);
  const debateAbortedRef = useRef(false);
  ensureEnteredRef.current = ensureEntered;
  forceSpectatorRef.current = forceSpectator;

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
    explicitLeaveRef.current = false;
    debateAbortedRef.current = false;
    setState(null);
    setConnected(false);
    setError('');
    setChatMessages([]);
    setChatError('');
    setAbortedNotice('');

    let cancelled = false;
    let stateSubscription: StompSubscription | undefined;
    let chatSubscription: StompSubscription | undefined;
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
        stateSubscription = client.subscribe(
          `/topic/debate-rooms/${debateRoomId}/state`,
          (message: IMessage) => {
            if (cancelled) return;
            try {
              const event = JSON.parse(message.body) as DebateRoomStateEvent;
              if (event.type === 'DEBATE_ABORTED') {
                if (debateAbortedRef.current) return;
                debateAbortedRef.current = true;
                explicitLeaveRef.current = true;
                cancelled = true;
                stateSubscription?.unsubscribe();
                chatSubscription?.unsubscribe();
                clientRef.current = null;
                setConnected(false);
                void client.deactivate();
                // DEBATE_ABORTED keeps the original stateVersion; navigation is driven by
                // abortedNotice instead of the version-gated regular state reducer.
                setError('');
                setAbortedNotice(event.message?.trim() || '토론이 종료되었습니다');
              } else if (event.type === 'CONTROL_RETRYING') {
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
        chatSubscription = client.subscribe(
          `/topic/debate-rooms/${debateRoomId}/chat`,
          (message: IMessage) => {
            if (cancelled) return;
            try {
              const raw = JSON.parse(message.body) as ChatMessageResponse;
              setChatMessages((prev) => [...prev, toChatMessage(raw)]);
              setChatError('');
            } catch {
              setChatError('채팅 메시지를 읽지 못했습니다.');
            }
          },
        );
        void syncSnapshot();
      },
      onDisconnect: () => setConnected(false),
      onWebSocketClose: () => setConnected(false),
      onStompError: () => {
        setError('토론방 실시간 연결에 문제가 있습니다.');
        setChatError('채팅 연결에 문제가 있습니다.');
      },
      onWebSocketError: () => {
        setError('토론방 실시간 연결에 문제가 있습니다.');
        setChatError('채팅 연결에 문제가 있습니다.');
      },
    });
    clientRef.current = client;

    const syncSnapshot = async () => {
      try {
        let nextState = await fetchWaitingRoomState(debateRoomId);
        if (
          ensureEnteredRef.current &&
          !nextState.participants.some((item) => item.userId === currentUserId) &&
          !nextState.spectators.some((item) => item.userId === currentUserId)
        ) {
          if (nextState.status === 'WAITING') {
            nextState = forceSpectatorRef.current
              ? await spectateWaitingRoom(debateRoomId)
              : await enterWaitingRoom(debateRoomId);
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
      if (debateAbortedRef.current) {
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
      stateSubscription?.unsubscribe();
      chatSubscription?.unsubscribe();
      clientRef.current = null;
      void client.deactivate();
      window.removeEventListener('pagehide', leaveOnPageHide);
      setConnected(false);
      if (!explicitLeaveRef.current && !debateAbortedRef.current) {
        const leavingRoomId = debateRoomId;
        const timer = setTimeout(() => {
          if (pendingLeaveRef.current?.timer === timer) {
            pendingLeaveRef.current = null;
          }
          void leaveWaitingRoom(leavingRoomId).catch(() => undefined);
        }, 0);
        pendingLeaveRef.current = { debateRoomId: leavingRoomId, timer };
      }
    };
  }, [applyState, currentUserId, debateRoomId]);

  const leaveRoom = useCallback(async () => {
    explicitLeaveRef.current = true;
    try {
      await leaveWaitingRoom(debateRoomId);
    } catch (reason) {
      explicitLeaveRef.current = false;
      throw reason;
    }
  }, [debateRoomId]);

  const refresh = useCallback(async () => {
    const nextState = await fetchWaitingRoomState(debateRoomId);
    applyState(nextState);
    return nextState;
  }, [applyState, debateRoomId]);

  const sendChatMessage = useCallback(
    async (content: string) => {
      const client = clientRef.current;
      if (!client?.connected) {
        throw new Error('채팅 연결 후 다시 전송해 주세요.');
      }

      client.publish({
        destination: `/app/debate-rooms/${debateRoomId}/chat`,
        body: JSON.stringify({ content }),
      });
    },
    [debateRoomId],
  );

  return {
    state,
    error,
    connected,
    applyState,
    refresh,
    leaveRoom,
    chatMessages,
    chatError,
    abortedNotice,
    sendChatMessage,
  };
}
