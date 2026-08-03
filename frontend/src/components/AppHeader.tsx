import { useNavigate } from 'react-router-dom';
import styled from 'styled-components';
import { enterHelpRequest } from '../api/notification';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { useNotifications } from '../hooks/useNotifications';
import { Header, type HeaderProps } from './Header';

export type AppHeaderProps = Omit<
  HeaderProps,
  'onLogoClick' | 'onBack' | 'onForward' | 'onMyPageClick' | 'onLogoutClick'
>;

const NotificationHeader = styled.div`
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.sm};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border-bottom: 1px solid ${({ theme }) => theme.colors.borderMuted};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const MarkAllReadButton = styled.button`
  border: none;
  background: transparent;
  color: ${({ theme }) => theme.colors.primary};
  font-family: ${({ theme }) => theme.fonts.body};
  font-weight: ${({ theme }) => theme.fontWeights.regular};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  cursor: pointer;

  &:disabled {
    color: ${({ theme }) => theme.colors.textSubtle};
    cursor: not-allowed;
  }
`;

const NotificationList = styled.div`
  max-height: 340px;
  overflow-y: auto;
`;

const NotificationRow = styled.button<{ $read: boolean }>`
  display: block;
  width: 100%;
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border-bottom: 1px solid ${({ theme }) => theme.colors.borderMuted};
  background: ${({ $read, theme }) => ($read ? theme.colors.backwhite : theme.colors.accentLight)};
  text-align: left;
`;

const NotificationMessage = styled.div`
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const NotificationTime = styled.div`
  margin-top: ${({ theme }) => theme.spacing['2xs']};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const NotificationEmpty = styled.div`
  padding: ${({ theme }) => theme.spacing.xl};
  color: ${({ theme }) => theme.colors.textMuted};
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const ToastStack = styled.div`
  position: fixed;
  right: ${({ theme }) => theme.spacing.lg};
  bottom: ${({ theme }) => theme.spacing.lg};
  z-index: ${({ theme }) => theme.zIndex.toast};
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
  width: min(340px, calc(100vw - ${({ theme }) => theme.spacing.lg} * 2));
`;

const ToastCard = styled.div`
  position: relative;
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
  border: none;
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.lg};
  padding-right: ${({ theme }) => theme.spacing['3xl']};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.lg};
  cursor: pointer;
  animation: toast-in ${({ theme }) => theme.transitions.slow};

  &:hover {
    transform: translateY(-1px);
  }

  @keyframes toast-in {
    from {
      opacity: 0;
      transform: translateY(8px);
    }
    to {
      opacity: 1;
      transform: translateY(0);
    }
  }
`;

const ToastBody = styled.div`
  flex: 1;
  min-width: 0;
`;

const ToastTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.text};
`;

const ToastMeta = styled.div`
  margin-top: ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const ToastCloseButton = styled.button`
  position: absolute;
  top: ${({ theme }) => theme.spacing.xs};
  right: ${({ theme }) => theme.spacing.xs};
  display: flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: ${({ theme }) => theme.radii.full};
  background: transparent;
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: 14px;
  line-height: 1;
  cursor: pointer;

  &:hover {
    background: ${({ theme }) => theme.colors.surfaceMuted};
  }
`;

/** Header에 react-router 내비게이션을 연결한 래퍼. 실제 화면에서는 이 컴포넌트를 사용한다. */
export function AppHeader(props: AppHeaderProps) {
  const navigate = useNavigate();
  const { logout } = useCurrentUser();
  const myPagePath = props.role === 'teacher' ? '/teacher/mypage' : '/mypage';
  const {
    notifications,
    unreadCount,
    error,
    markRead,
    markAllRead,
    helpRequestToasts,
    dismissToast,
  } = useNotifications(props.role === 'teacher');

  const handleLogout = async () => {
    await logout();
    navigate('/login');
  };

  const handleHelpRequestEnter = async (requestId: number, notificationId?: number) => {
    try {
      const enterResponse = await enterHelpRequest(requestId);
      const readNotificationId = enterResponse.notificationId ?? notificationId;
      if (readNotificationId) {
        void markRead(readNotificationId).catch(() => undefined);
      }
      if (!enterResponse.enterable) {
        window.alert(enterResponse.blockedReason ?? '토론방에 입장할 수 없습니다.');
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
  };

  const defaultNotificationPanel = () => (
    <>
      <NotificationHeader>
        알림
        <MarkAllReadButton
          type="button"
          disabled={unreadCount === 0}
          onClick={() => void markAllRead()}
        >
          모두 읽음
        </MarkAllReadButton>
      </NotificationHeader>
      {error ? (
        <NotificationEmpty>{error}</NotificationEmpty>
      ) : notifications.length === 0 ? (
        <NotificationEmpty>새로운 알림이 없어요.</NotificationEmpty>
      ) : (
        <NotificationList>
          {notifications.map((notification) => (
            <NotificationRow
              key={notification.notificationId}
              type="button"
              $read={notification.read}
              onClick={() => {
                if (notification.type === 'HELP_REQUEST') {
                  void handleHelpRequestEnter(
                    notification.referenceId,
                    notification.notificationId,
                  );
                  return;
                }
                if (!notification.read) void markRead(notification.notificationId);
              }}
            >
              <NotificationMessage>{notification.message}</NotificationMessage>
              <NotificationTime>
                {new Date(notification.createdAt).toLocaleString('ko-KR')}
              </NotificationTime>
            </NotificationRow>
          ))}
        </NotificationList>
      )}
    </>
  );

  return (
    <>
      <Header
        {...props}
        notificationCount={props.role === 'teacher' ? unreadCount : props.notificationCount}
        notificationPanel={
          props.role === 'teacher' ? defaultNotificationPanel : props.notificationPanel
        }
        onLogoClick={() => navigate('/')}
        onBack={() => navigate(-1)}
        onForward={() => navigate(1)}
        onMyPageClick={() => navigate(myPagePath)}
        onLogoutClick={() => void handleLogout()}
      />
      {props.role === 'teacher' && helpRequestToasts.length > 0 && (
        <ToastStack>
          {helpRequestToasts.map((toast) => (
            <ToastCard
              key={toast.id}
              role="button"
              tabIndex={0}
              onClick={() => void handleHelpRequestEnter(toast.requestId, toast.notificationId)}
              onKeyDown={(event) => {
                if (event.key === 'Enter' || event.key === ' ') {
                  event.preventDefault();
                  void handleHelpRequestEnter(toast.requestId, toast.notificationId);
                }
              }}
            >
              <ToastBody>
                <ToastTitle>🔔 {toast.requesterName} 학생이 선생님을 호출했어요</ToastTitle>
                <ToastMeta>
                  {toast.roomName} · {toast.reason}
                </ToastMeta>
              </ToastBody>
              <ToastCloseButton
                type="button"
                aria-label="알림 닫기"
                onClick={(event) => {
                  event.stopPropagation();
                  dismissToast(toast.id);
                }}
              >
                ✕
              </ToastCloseButton>
            </ToastCard>
          ))}
        </ToastStack>
      )}
    </>
  );
}
