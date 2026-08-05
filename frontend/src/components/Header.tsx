import { useEffect, useRef, useState, type ReactNode } from 'react';
import styled, { css } from 'styled-components';

export type HeaderRole = 'teacher' | 'student';

export interface HeaderProps {
  title: ReactNode;
  role: HeaderRole;
  onLogoClick?: () => void;
  onBack?: () => void;
  onForward?: () => void;
  notificationCount?: number;
  onNotificationClick?: () => void;
  /** 제공하면 알림 버튼 클릭 시 gear 메뉴처럼 버튼 아래에 드롭다운으로 띄운다. `close`를 호출하면 닫힌다. */
  notificationPanel?: (close: () => void) => ReactNode;
  avatarSrc?: string;
  avatarAlt?: string;
  onMyPageClick?: () => void;
  onLogoutClick?: () => void;
}

const Bar = styled.header`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  height: 76px;
  padding: 0 28px;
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

const NotificationWrapper = styled.div`
  position: relative;
  flex-shrink: 0;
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
  color: ${({ theme }) => theme.colors.textMuted};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ theme }) => theme.colors.accentLight};
  }
`;

const BellImg = styled.img`
  width: 19px;
  height: 19px;
  object-fit: contain;
`;

const NotificationDropdown = styled.div`
  position: absolute;
  top: calc(100% + ${({ theme }) => theme.spacing.sm});
  right: 0;
  width: 320px;
  border-radius: ${({ theme }) => theme.radii.lg};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.lg};
  overflow: hidden;
  z-index: ${({ theme }) => theme.zIndex.dropdown};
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

const AvatarWrapper = styled.div`
  position: relative;
  flex-shrink: 0;
`;

const AvatarMenu = styled.div`
  position: absolute;
  top: calc(100% + ${({ theme }) => theme.spacing.sm});
  right: 0;
  width: 160px;
  padding: ${({ theme }) => theme.spacing.xs};
  border-radius: ${({ theme }) => theme.radii.lg};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.lg};
  z-index: ${({ theme }) => theme.zIndex.dropdown};
`;

const AvatarMenuItem = styled.button<{ $danger?: boolean }>`
  width: 100%;
  padding: ${({ theme }) => theme.spacing.md};
  border-radius: ${({ theme }) => theme.radii.md};
  text-align: left;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ $danger, theme }) => ($danger ? theme.colors.dangerHover : theme.colors.text)};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ $danger, theme }) => ($danger ? theme.colors.dangerLight : theme.colors.surface)};
  }
`;

const AvatarMenuDivider = styled.div`
  height: 1px;
  margin: ${({ theme }) => theme.spacing['2xs']} ${({ theme }) => theme.spacing.sm};
  background: ${({ theme }) => theme.colors.borderMuted};
`;

export function Header({
  title,
  role,
  onLogoClick,
  onBack,
  onForward,
  notificationCount,
  onNotificationClick,
  notificationPanel,
  avatarSrc,
  avatarAlt,
  onMyPageClick,
  onLogoutClick,
}: HeaderProps) {
  const [isBellOpen, setIsBellOpen] = useState(false);
  const bellRef = useRef<HTMLDivElement>(null);
  const [isAvatarOpen, setIsAvatarOpen] = useState(false);
  const avatarRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!isBellOpen && !isAvatarOpen) return;

    const handleClickOutside = (event: MouseEvent) => {
      if (bellRef.current && !bellRef.current.contains(event.target as Node)) {
        setIsBellOpen(false);
      }
      if (avatarRef.current && !avatarRef.current.contains(event.target as Node)) {
        setIsAvatarOpen(false);
      }
    };

    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [isBellOpen, isAvatarOpen]);

  const handleBellClick = () => {
    if (notificationPanel) {
      setIsBellOpen((open) => !open);
    } else {
      onNotificationClick?.();
    }
    // 패널 유무와 무관하게 클릭 콜백 호출 (읽음 처리 등 외부에서 활용)
    if (notificationPanel) onNotificationClick?.();
  };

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
          <NotificationWrapper ref={bellRef}>
            <NotificationButton
              type="button"
              onClick={handleBellClick}
              title="호출 알림"
              aria-label="호출 알림"
              aria-expanded={isBellOpen}
            >
              <BellImg src="/bell.png" alt="" />
              {!!notificationCount && <Badge>{notificationCount}</Badge>}
            </NotificationButton>
            {isBellOpen && notificationPanel && (
              <NotificationDropdown>
                {notificationPanel(() => setIsBellOpen(false))}
              </NotificationDropdown>
            )}
          </NotificationWrapper>
        )}
        <AvatarWrapper ref={avatarRef}>
          <Avatar
            type="button"
            onClick={() => setIsAvatarOpen((open) => !open)}
            title="프로필"
            aria-label="프로필"
            aria-expanded={isAvatarOpen}
          >
            {avatarSrc && <AvatarImg src={avatarSrc} alt={avatarAlt ?? ''} />}
          </Avatar>
          {isAvatarOpen && (
            <AvatarMenu>
              <AvatarMenuItem
                type="button"
                onClick={() => {
                  setIsAvatarOpen(false);
                  onMyPageClick?.();
                }}
              >
                마이페이지
              </AvatarMenuItem>
              <AvatarMenuDivider />
              <AvatarMenuItem
                type="button"
                $danger
                onClick={() => {
                  setIsAvatarOpen(false);
                  onLogoutClick?.();
                }}
              >
                로그아웃
              </AvatarMenuItem>
            </AvatarMenu>
          )}
        </AvatarWrapper>
      </Actions>
    </Bar>
  );
}
