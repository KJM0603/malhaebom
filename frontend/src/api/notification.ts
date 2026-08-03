import { loadAuthTokens } from '../utils/authStorage';
import type { PageResponse } from '../types/group';
import { apiFetch } from './client';
import type { LiveKitTokenData } from './livekit';

export interface NotificationItem {
  notificationId: number;
  type: string;
  referenceId: number;
  message: string;
  read: boolean;
  createdAt: string;
}

export interface HelpRequestNotificationEvent {
  recipientUserId: number;
  notificationId: number;
  requestId: number;
  debateRoomId: number;
  roomName: string;
  requesterUserId: number;
  requesterName: string;
  reason: string;
  etcText: string | null;
  createdAt: string;
}

export interface HelpRequestEnterResponse {
  requestId: number;
  debateRoomId: number;
  roomName: string;
  debateTopic: string;
  requesterUserId: number;
  requesterName: string;
  reason: string;
  etcText: string | null;
  requestedAt: string;
  roomStatus: string;
  enterable: boolean;
  blockedReason: string | null;
  notificationId: number | null;
  livekit: LiveKitTokenData | null;
}

export function fetchNotifications(page = 0, size = 20): Promise<PageResponse<NotificationItem>> {
  const params = new URLSearchParams({ page: String(page), size: String(size) });
  return apiFetch<PageResponse<NotificationItem>>(`/api/notifications?${params}`, { auth: true });
}

export async function fetchUnreadNotificationCount(): Promise<number> {
  const result = await apiFetch<{ count: number }>('/api/notifications/unread-count', {
    auth: true,
  });
  return result.count;
}

export function markNotificationRead(notificationId: number): Promise<NotificationItem> {
  return apiFetch<NotificationItem>(`/api/notifications/${notificationId}/read`, {
    method: 'PATCH',
    auth: true,
  });
}

export function markAllNotificationsRead(): Promise<void> {
  return apiFetch<void>('/api/notifications/read-all', {
    method: 'PATCH',
    auth: true,
  });
}

export function enterHelpRequest(requestId: number): Promise<HelpRequestEnterResponse> {
  return apiFetch<HelpRequestEnterResponse>(`/api/help-requests/${requestId}/enter`, {
    method: 'POST',
    auth: true,
  });
}

export function subscribeToNotifications(
  onHelpRequest: (event: HelpRequestNotificationEvent) => void,
  onError: (error: Error) => void,
) {
  const controller = new AbortController();

  void (async () => {
    try {
      const tokens = loadAuthTokens();
      if (!tokens) throw new Error('알림 스트림 인증 정보가 없어요.');

      const response = await fetch('/api/notifications/stream', {
        headers: { Authorization: `Bearer ${tokens.accessToken}` },
        signal: controller.signal,
      });
      if (!response.ok || !response.body) {
        throw new Error('알림 스트림에 연결하지 못했어요.');
      }

      const reader = response.body.getReader();
      const decoder = new TextDecoder();
      let buffer = '';

      while (!controller.signal.aborted) {
        const { done, value } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n');

        let boundary = buffer.indexOf('\n\n');
        while (boundary >= 0) {
          const block = buffer.slice(0, boundary);
          buffer = buffer.slice(boundary + 2);
          const eventName = block.match(/^event:\s*(.+)$/m)?.[1]?.trim();
          const data = block
            .split('\n')
            .filter((line) => line.startsWith('data:'))
            .map((line) => line.slice(5).trimStart())
            .join('\n');
          if (eventName === 'help-request' && data) {
            onHelpRequest(JSON.parse(data) as HelpRequestNotificationEvent);
          }
          boundary = buffer.indexOf('\n\n');
        }
      }
    } catch (error) {
      if (!controller.signal.aborted) {
        onError(error instanceof Error ? error : new Error('알림 스트림 오류가 발생했어요.'));
      }
    }
  })();

  return () => controller.abort();
}
