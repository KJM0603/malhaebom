import { useCallback, useEffect, useState } from 'react';
import {
  fetchNotifications,
  fetchUnreadNotificationCount,
  markAllNotificationsRead,
  markNotificationRead,
  subscribeToNotifications,
  type HelpRequestNotificationEvent,
  type NotificationItem,
} from '../api/notification';

const HELP_REQUEST_TOAST_DURATION_MS = 6000;

export interface HelpRequestToast {
  id: string;
  requestId: number;
  notificationId: number;
  debateRoomId: number;
  requesterName: string;
  roomName: string;
  reason: string;
}

function toToastReason(event: HelpRequestNotificationEvent) {
  return event.etcText ? `${event.reason} · ${event.etcText}` : event.reason;
}

export function useNotifications(enabled: boolean) {
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [unreadCount, setUnreadCount] = useState(0);
  const [error, setError] = useState('');
  const [helpRequestToasts, setHelpRequestToasts] = useState<HelpRequestToast[]>([]);

  const dismissToast = useCallback((toastId: string) => {
    setHelpRequestToasts((current) => current.filter((toast) => toast.id !== toastId));
  }, []);

  const refresh = useCallback(async () => {
    if (!enabled) return;
    try {
      const [page, count] = await Promise.all([
        fetchNotifications(0, 20),
        fetchUnreadNotificationCount(),
      ]);
      setNotifications(page.content);
      setUnreadCount(count);
      setError('');
    } catch (refreshError) {
      setError(refreshError instanceof Error ? refreshError.message : '알림을 불러오지 못했어요.');
    }
  }, [enabled]);

  useEffect(() => {
    if (!enabled) return;
    void refresh();
    return subscribeToNotifications(
      (event) => {
        void refresh();
        const toastId = `${event.requestId}-${event.notificationId}`;
        setHelpRequestToasts((current) => [
          ...current,
          {
            id: toastId,
            requestId: event.requestId,
            notificationId: event.notificationId,
            debateRoomId: event.debateRoomId,
            requesterName: event.requesterName,
            roomName: event.roomName,
            reason: toToastReason(event),
          },
        ]);
        setTimeout(() => dismissToast(toastId), HELP_REQUEST_TOAST_DURATION_MS);
      },
      (streamError) => setError(streamError.message),
    );
  }, [dismissToast, enabled, refresh]);

  const markRead = useCallback(
    async (notificationId: number) => {
      const wasUnread = notifications.some(
        (item) => item.notificationId === notificationId && !item.read,
      );
      const updated = await markNotificationRead(notificationId);
      setNotifications((current) =>
        current.map((item) => (item.notificationId === notificationId ? updated : item)),
      );
      if (wasUnread) setUnreadCount((current) => Math.max(0, current - 1));
    },
    [notifications],
  );

  const markAllRead = useCallback(async () => {
    await markAllNotificationsRead();
    setNotifications((current) => current.map((item) => ({ ...item, read: true })));
    setUnreadCount(0);
  }, []);

  return {
    notifications,
    unreadCount,
    error,
    markRead,
    markAllRead,
    helpRequestToasts,
    dismissToast,
  };
}
