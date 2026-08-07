import { useNavigate } from 'react-router-dom';
import styled from 'styled-components';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { useHelpRequestEnter } from '../hooks/useHelpRequestEnter';
import { useNotifications } from '../hooks/useNotifications';
import { Button } from './Button';
import { Header, type HeaderProps } from './Header';
import { HelpRequestToastStack } from './HelpRequestToastStack';
import { Modal } from './Modal';

export type AppHeaderProps = Omit<HeaderProps, 'onLogoClick' | 'onMyPageClick' | 'onLogoutClick'>;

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

const BlockedModalTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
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

  const {
    enter: handleHelpRequestEnter,
    blockedMessage,
    clearBlockedMessage,
  } = useHelpRequestEnter(markRead);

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
        onMyPageClick={() => navigate(myPagePath)}
        onLogoutClick={() => void handleLogout()}
      />
      {props.role === 'teacher' && (
        <HelpRequestToastStack
          toasts={helpRequestToasts}
          onSelect={(toast) => void handleHelpRequestEnter(toast.requestId, toast.notificationId)}
          onDismiss={dismissToast}
        />
      )}
      <Modal isOpen={!!blockedMessage} onClose={clearBlockedMessage} maxWidth="360px">
        <BlockedModalTitle>{blockedMessage}</BlockedModalTitle>
        <Button fullWidth onClick={clearBlockedMessage}>
          확인
        </Button>
      </Modal>
    </>
  );
}
