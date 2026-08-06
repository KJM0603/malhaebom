import { useCallback, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { enterHelpRequest } from '../api/notification';

/** 학생 호출 알림(토스트/알림함)을 클릭했을 때 해당 토론방으로 이동시키는 공통 로직. */
export function useHelpRequestEnter(markRead: (notificationId: number) => Promise<void>) {
  const navigate = useNavigate();
  const [blockedMessage, setBlockedMessage] = useState('');

  const enter = useCallback(
    async (requestId: number, notificationId?: number) => {
      try {
        const enterResponse = await enterHelpRequest(requestId);
        const readNotificationId = enterResponse.notificationId ?? notificationId;
        if (readNotificationId) {
          void markRead(readNotificationId).catch(() => undefined);
        }
        if (!enterResponse.enterable) {
          setBlockedMessage('이미 종료된 토론입니다.');
          return;
        }

        const roomNavigationState = {
          roomName: enterResponse.roomName,
          debateTopic: enterResponse.debateTopic,
        };
        window.sessionStorage.setItem(
          `room:${enterResponse.debateRoomId}:meta`,
          JSON.stringify(roomNavigationState),
        );
        navigate(`/rooms/${enterResponse.debateRoomId}/device-check`, {
          state: roomNavigationState,
        });
      } catch (enterError) {
        window.alert(
          enterError instanceof Error
            ? enterError.message
            : '호출된 토론방 입장 정보를 불러오지 못했습니다.',
        );
      }
    },
    [markRead, navigate],
  );

  return {
    enter,
    blockedMessage,
    clearBlockedMessage: useCallback(() => setBlockedMessage(''), []),
  };
}
