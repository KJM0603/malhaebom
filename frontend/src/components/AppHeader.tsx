import { useNavigate } from 'react-router-dom';
import styled from 'styled-components';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { useNotifications } from '../hooks/useNotifications';
import { Header, type HeaderProps } from './Header';

export type AppHeaderProps = Omit<
  HeaderProps,
  'onLogoClick' | 'onBack' | 'onForward' | 'onMyPageClick' | 'onLogoutClick'
>;

const NotificationHeader = styled.div`
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border-bottom: 1px solid ${({ theme }) => theme.colors.borderMuted};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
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

/** Header에 react-router 내비게이션을 연결한 래퍼. 실제 화면에서는 이 컴포넌트를 사용한다. */
export function AppHeader(props: AppHeaderProps) {
  const navigate = useNavigate();
  const { logout } = useCurrentUser();
  const myPagePath = props.role === 'teacher' ? '/teacher/mypage' : '/mypage';
  const { notifications, unreadCount, error, markRead } = useNotifications(
    props.role === 'teacher',
  );

  const handleLogout = async () => {
    await logout();
    navigate('/login');
  };
  const defaultNotificationPanel = () => (
    <>
      <NotificationHeader>알림</NotificationHeader>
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
  );
}
