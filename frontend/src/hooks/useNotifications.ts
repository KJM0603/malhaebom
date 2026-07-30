import { useCallback, useEffect, useState } from 'react';
import {
  fetchNotifications,
  fetchUnreadNotificationCount,
  markNotificationRead,
  subscribeToNotifications,
  type NotificationItem,
} from '../api/notification';

export function useNotifications(enabled: boolean) {
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [unreadCount, setUnreadCount] = useState(0);
  const [error, setError] = useState('');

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
      () => void refresh(),
      (streamError) => setError(streamError.message),
    );
  }, [enabled, refresh]);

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

  return { notifications, unreadCount, error, markRead };
}
