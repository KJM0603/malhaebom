import styled, { css } from 'styled-components';

export type HeaderRole = 'teacher' | 'student';

export interface HeaderProps {
  title: string;
  role: HeaderRole;
  onLogoClick?: () => void;
  onBack?: () => void;
  onForward?: () => void;
  notificationCount?: number;
  onNotificationClick?: () => void;
  avatarSrc?: string;
  avatarAlt?: string;
  onProfileClick?: () => void;
}

const Bar = styled.header`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  padding: ${({ theme }) => theme.spacing.lg} 28px;
  border-bottom: 1px solid ${({ theme }) => theme.colors.border};
  background: ${({ theme }) => theme.colors.backwhite};
`;

const Logo = styled.img`
  flex-shrink: 0;
  height: 36px;
  object-fit: contain;
  cursor: pointer;
`;

const Divider = styled.div`
  flex-shrink: 0;
  width: 1px;
  height: 26px;
  background: ${({ theme }) => theme.colors.surfaceMuted};
`;

const NavGroup = styled.div`
  display: flex;
  flex-shrink: 0;
  gap: 6px;
`;

const NavButton = styled.button<{ $enabled: boolean }>`
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  padding: 0;
  border-radius: 10px;
  background: ${({ theme }) => theme.colors.surface};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.lg};
  line-height: 1;

  ${({ $enabled, theme }) =>
    $enabled
      ? css`
          border: 1px solid ${theme.colors.surfaceMuted};
          color: ${theme.colors.textMuted};
          cursor: pointer;
        `
      : css`
          border: 1px solid ${theme.colors.borderMuted};
          color: ${theme.colors.textDisabled};
          cursor: not-allowed;
        `}
`;

const Title = styled.h1`
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
  color: ${({ theme }) => theme.colors.text};
`;

const Actions = styled.div`
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const NotificationButton = styled.button`
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  border-radius: ${({ theme }) => theme.radii.full};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.surface};
  font-size: ${({ theme }) => theme.fontSizes.lg};
  line-height: 1;
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ theme }) => theme.colors.accentLight};
  }
`;

const Badge = styled.span`
  position: absolute;
  top: -3px;
  right: -3px;
  min-width: 17px;
  height: 17px;
  box-sizing: border-box;
  padding: 0 3px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.danger};
  color: ${({ theme }) => theme.colors.white};
  font-size: 10px;
  line-height: 1;
  font-family: ${({ theme }) => theme.fonts.heading};
`;

const Avatar = styled.button`
  display: flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  padding: 0;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
  cursor: pointer;
  transition: box-shadow ${({ theme }) => theme.transitions.fast};

  &:hover {
    box-shadow: ${({ theme }) => theme.shadows.sm};
  }
`;

const AvatarImg = styled.img`
  width: 100%;
  height: 100%;
  object-fit: cover;
`;

export function Header({
  title,
  role,
  onLogoClick,
  onBack,
  onForward,
  notificationCount,
  onNotificationClick,
  avatarSrc,
  avatarAlt,
  onProfileClick,
}: HeaderProps) {
  return (
    <Bar>
      <Logo src="/logo.png" alt="말해봄" title="홈으로" onClick={onLogoClick} />
      <Divider />
      <NavGroup>
        <NavButton
          type="button"
          $enabled={!!onBack}
          disabled={!onBack}
          onClick={onBack}
          title="뒤로"
          aria-label="뒤로 가기"
        >
          ‹
        </NavButton>
        <NavButton
          type="button"
          $enabled={!!onForward}
          disabled={!onForward}
          onClick={onForward}
          title="앞으로"
          aria-label="앞으로 가기"
        >
          ›
        </NavButton>
      </NavGroup>
      <Divider />
      <Title>{title}</Title>
      <Actions>
        {role === 'teacher' && (
          <NotificationButton
            type="button"
            onClick={onNotificationClick}
            title="호출 알림"
            aria-label="호출 알림"
          >
            🔔
            {!!notificationCount && <Badge>{notificationCount}</Badge>}
          </NotificationButton>
        )}
        <Avatar type="button" onClick={onProfileClick} title="마이페이지" aria-label="마이페이지">
          {avatarSrc && <AvatarImg src={avatarSrc} alt={avatarAlt ?? ''} />}
        </Avatar>
      </Actions>
    </Bar>
  );
}
