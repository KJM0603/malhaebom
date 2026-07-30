import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import styled from 'styled-components';
import { withdrawAccount } from '../api/user';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { Modal } from '../components/Modal';
import { AVATARS } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';

interface FeedbackPoint {
  label: string;
  color: string;
  description: string;
}

interface Discussion {
  id: string;
  icon: string;
  title: string;
  meta: string;
}

const FEEDBACK_POINTS: FeedbackPoint[] = [
  {
    label: '꾸준히 잘하는 점',
    color: 'secondaryPressed',
    description:
      '세 번의 토론 내내 자기 생각을 끝까지 말하는 용기와 또렷하고 예의 있는 태도가 흔들리지 않았어요.',
  },
  {
    label: '눈에 띄게 성장한 점',
    color: 'primaryHover',
    description:
      '반론이 "그냥 아까우니까" 수준에서 "그 근거는 사례가 없다"처럼 날카로워졌고, 이제는 구체적 사례를 근거로 주장과 반박을 함께 엮어내요.',
  },
  {
    label: '앞으로 더 해볼 점',
    color: 'accentHover',
    description:
      '근거에 구체적 수치·출처를 더하고 발언 시간을 조금 더 길게 가져가면 설득력이 한층 단단해져요.',
  },
];

const DISCUSSIONS: Discussion[] = [
  { id: 'r1', icon: '♻️', title: '일회용품 금지 토론', meta: '반대팀 · 6/12' },
  { id: 'r2', icon: '📱', title: '스마트폰 사용 토론', meta: '찬성팀 · 5/28' },
];

const Content = styled.div`
  padding: ${({ theme }) => theme.spacing['2xl']} 28px;
`;

const ProfileCard = styled(Card)`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xl};
  margin-bottom: ${({ theme }) => theme.spacing['2xl']};
`;

const AvatarWrapper = styled.div`
  position: relative;
  flex-shrink: 0;
  width: 70px;
  height: 70px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
  cursor: pointer;
`;

const AvatarImg = styled.img`
  width: 100%;
  height: 100%;
  object-fit: cover;
`;

const EditBadge = styled.div`
  position: absolute;
  right: -2px;
  bottom: -2px;
  width: 26px;
  height: 26px;
  border-radius: ${({ theme }) => theme.radii.full};
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  border: 2px solid ${({ theme }) => theme.colors.backwhite};
  background: ${({ theme }) => theme.colors.accentLight};
`;

const NameBlock = styled.div`
  flex: 1;
  min-width: 0;
`;

const StudentName = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const StudentMeta = styled.div`
  margin-top: ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const GearWrapper = styled.div`
  position: relative;
  flex-shrink: 0;
`;

const GearButton = styled.button`
  display: flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  border-radius: ${({ theme }) => theme.radii.md};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.surface};
  color: ${({ theme }) => theme.colors.textMuted};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ theme }) => theme.colors.accentLight};
  }
`;

function GearIcon() {
  return (
    <svg width="19" height="19" viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <circle cx="12" cy="12" r="3" stroke="currentColor" strokeWidth="2" />
      <path
        d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

const GearMenu = styled.div`
  position: absolute;
  top: calc(100% + ${({ theme }) => theme.spacing.sm});
  right: 0;
  width: 210px;
  padding: ${({ theme }) => theme.spacing.xs};
  border-radius: ${({ theme }) => theme.radii.lg};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.lg};
  z-index: ${({ theme }) => theme.zIndex.dropdown};
`;

const GearMenuItem = styled.button<{ $danger?: boolean }>`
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

const GearDivider = styled.div`
  height: 1px;
  margin: ${({ theme }) => theme.spacing['2xs']} ${({ theme }) => theme.spacing.sm};
  background: ${({ theme }) => theme.colors.borderMuted};
`;

const MainGrid = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.xl};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    flex-direction: column;
  }
`;

const FeedbackCard = styled(Card)`
  flex: 1.4;
`;

const FeedbackHeader = styled.div`
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: ${({ theme }) => theme.spacing.lg};
`;

const FeedbackTitle = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
`;

const FeedbackSubtitle = styled.span`
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const FeedbackList = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
`;

const FeedbackLabel = styled.div<{ $color: string }>`
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.md};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ $color, theme }) => theme.colors[$color as keyof typeof theme.colors]};
`;

const FeedbackDescription = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.text};
  line-height: ${({ theme }) => theme.lineHeights.loose};
`;

const SummaryBox = styled.div`
  margin-top: ${({ theme }) => theme.spacing.md};
  padding: ${({ theme }) => theme.spacing.md};
  border-radius: ${({ theme }) => theme.radii.md};
  background: ${({ theme }) => theme.colors.secondaryLight};
  color: ${({ theme }) => theme.colors.secondaryPressed};
  font-size: ${({ theme }) => theme.fontSizes.md};
  line-height: ${({ theme }) => theme.lineHeights.loose};
`;

const DiscussionSidebar = styled.div`
  width: 320px;

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    width: 100%;
  }
`;

const SidebarLabel = styled.div`
  margin-bottom: ${({ theme }) => theme.spacing.sm};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const DiscussionItem = styled(Card)`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const DiscussionIcon = styled.div`
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const DiscussionInfo = styled.div`
  flex: 1;
  min-width: 0;
`;

const DiscussionTitle = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const DiscussionMeta = styled.div`
  margin-top: 2px;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const DiscussionLink = styled.span`
  flex-shrink: 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.primaryHover};
`;

const ModalTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
`;

const ModalDescription = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const AvatarGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const AvatarOption = styled.button<{ $selected: boolean }>`
  aspect-ratio: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surface};
  overflow: hidden;
  cursor: pointer;
  outline: 3px solid ${({ $selected, theme }) => ($selected ? theme.colors.primary : 'transparent')};
  outline-offset: 1px;
  transform: ${({ $selected }) => ($selected ? 'scale(1.05)' : 'none')};
  opacity: ${({ $selected }) => ($selected ? 1 : 0.85)};
  transition: transform ${({ theme }) => theme.transitions.fast};
`;

const AvatarOptionImg = styled.img`
  width: 135%;
  height: 135%;
  max-width: none;
  object-fit: cover;
`;

const ModalActions = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const DeleteModalBody = styled.div`
  text-align: center;
`;

const DeleteEmoji = styled.div`
  font-size: 44px;
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const DeleteDescription = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  line-height: ${({ theme }) => theme.lineHeights.loose};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const DeleteError = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.md};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.danger};
`;

const EmptyState = styled.div`
  padding: ${({ theme }) => theme.spacing.xl};
  border-radius: ${({ theme }) => theme.radii.md};
  border: 1px dashed ${({ theme }) => theme.colors.border};
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

export function MyPage() {
  const navigate = useNavigate();
  const { user, setAvatarId, logout } = useCurrentUser();
  const [isGearOpen, setIsGearOpen] = useState(false);
  const [isEditOpen, setIsEditOpen] = useState(false);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);
  const [isWithdrawing, setIsWithdrawing] = useState(false);
  const [withdrawError, setWithdrawError] = useState<string | null>(null);
  const [pendingAvatarId, setPendingAvatarId] = useState(user.avatarId);
  const gearRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!isGearOpen) return;

    const handleClickOutside = (event: MouseEvent) => {
      if (gearRef.current && !gearRef.current.contains(event.target as Node)) {
        setIsGearOpen(false);
      }
    };

    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [isGearOpen]);

  const openEditModal = () => {
    setPendingAvatarId(user.avatarId);
    setIsGearOpen(false);
    setIsEditOpen(true);
  };

  const saveEdit = () => {
    setAvatarId(pendingAvatarId);
    setIsEditOpen(false);
  };

  const handleLogout = async () => {
    setIsGearOpen(false);
    await logout();
    navigate('/login');
  };

  const handleWithdraw = async () => {
    if (isWithdrawing) return;
    setIsWithdrawing(true);
    setWithdrawError(null);
    try {
      await withdrawAccount();
      await logout();
      navigate('/login');
    } catch {
      setWithdrawError('탈퇴에 실패했어요. 잠시 후 다시 시도해 주세요.');
    } finally {
      setIsWithdrawing(false);
    }
  };

  const studentAvatar = AVATARS.find((avatar) => avatar.id === user.avatarId) ?? AVATARS[0];

  return (
    <>
      <AppHeader
        title="마이페이지"
        role="student"
        avatarSrc={studentAvatar.icon}
        avatarAlt={studentAvatar.label}
      />
      <Content>
        <ProfileCard size="lg">
          <AvatarWrapper onClick={openEditModal} title="프로필 이미지 수정">
            <AvatarImg src={studentAvatar.icon} alt={studentAvatar.label} />
            <EditBadge>✏️</EditBadge>
          </AvatarWrapper>
          <NameBlock>
            <StudentName>{user.name}</StudentName>
            <StudentMeta>
              토론 {user.discussionCount}회 참여 · {user.groupName}
            </StudentMeta>
          </NameBlock>
          <GearWrapper ref={gearRef}>
            <GearButton
              type="button"
              onClick={() => setIsGearOpen((open) => !open)}
              title="설정"
              aria-label="설정"
              aria-expanded={isGearOpen}
            >
              <GearIcon />
            </GearButton>
            {isGearOpen && (
              <GearMenu>
                <GearMenuItem type="button" onClick={openEditModal}>
                  프로필 수정
                </GearMenuItem>
                <GearDivider />
                <GearMenuItem type="button" onClick={handleLogout}>
                  로그아웃
                </GearMenuItem>
                <GearDivider />
                <GearMenuItem
                  type="button"
                  $danger
                  onClick={() => {
                    setIsGearOpen(false);
                    setIsDeleteOpen(true);
                  }}
                >
                  회원 탈퇴
                </GearMenuItem>
              </GearMenu>
            )}
          </GearWrapper>
        </ProfileCard>

        <MainGrid>
          <FeedbackCard size="lg">
            <FeedbackHeader>
              <FeedbackTitle>누적 종합 피드백</FeedbackTitle>
              <FeedbackSubtitle>지금까지 토론 {user.discussionCount}회</FeedbackSubtitle>
            </FeedbackHeader>
            {user.discussionCount === 0 ? (
              <EmptyState>
                아직 참여한 토론이 없어요. 첫 토론을 마치면 피드백이 여기에 쌓여요.
              </EmptyState>
            ) : (
              <>
                <FeedbackList>
                  {FEEDBACK_POINTS.map((point) => (
                    <div key={point.label}>
                      <FeedbackLabel $color={point.color}>{point.label}</FeedbackLabel>
                      <FeedbackDescription>{point.description}</FeedbackDescription>
                    </div>
                  ))}
                </FeedbackList>
                <SummaryBox>
                  <b>종합 총평</b> — 세 번의 토론을 거치며 반론 능력이 1단계에서 3단계로 꾸준히
                  성장했어요. 이제 근거에 구체적 수치·출처를 더하고 발언 시간을 조금 더 길게
                  가져가면 한층 탄탄한 토론자가 될 거예요!
                </SummaryBox>
              </>
            )}
          </FeedbackCard>

          <DiscussionSidebar>
            <SidebarLabel>참여한 토론</SidebarLabel>
            {DISCUSSIONS.length === 0 ? (
              <EmptyState>아직 참여한 토론이 없어요.</EmptyState>
            ) : (
              DISCUSSIONS.map((discussion) => (
                <DiscussionItem
                  key={discussion.id}
                  size="sm"
                  onClick={() => navigate(`/mypage/result/${discussion.id}`)}
                >
                  <DiscussionIcon>{discussion.icon}</DiscussionIcon>
                  <DiscussionInfo>
                    <DiscussionTitle>{discussion.title}</DiscussionTitle>
                    <DiscussionMeta>{discussion.meta}</DiscussionMeta>
                  </DiscussionInfo>
                  <DiscussionLink>결과 ›</DiscussionLink>
                </DiscussionItem>
              ))
            )}
          </DiscussionSidebar>
        </MainGrid>
      </Content>

      <Modal isOpen={isEditOpen} onClose={() => setIsEditOpen(false)} maxWidth="460px">
        <ModalTitle>프로필 수정</ModalTitle>
        <ModalDescription>닉네임과 프로필 이미지를 바꿀 수 있어요</ModalDescription>
        <AvatarGrid>
          {AVATARS.map((avatar) => (
            <AvatarOption
              key={avatar.id}
              type="button"
              $selected={pendingAvatarId === avatar.id}
              onClick={() => setPendingAvatarId(avatar.id)}
              title={avatar.label}
            >
              <AvatarOptionImg src={avatar.icon} alt={avatar.label} />
            </AvatarOption>
          ))}
        </AvatarGrid>
        <ModalActions>
          <Button variant="outline" fullWidth onClick={() => setIsEditOpen(false)}>
            취소
          </Button>
          <Button variant="primary" fullWidth onClick={saveEdit}>
            저장하기
          </Button>
        </ModalActions>
      </Modal>

      <Modal
        isOpen={isDeleteOpen}
        onClose={() => {
          if (isWithdrawing) return;
          setIsDeleteOpen(false);
          setWithdrawError(null);
        }}
        maxWidth="400px"
      >
        <DeleteModalBody>
          <DeleteEmoji>🥲</DeleteEmoji>
          <ModalTitle>정말 탈퇴하시겠어요?</ModalTitle>
          <DeleteDescription>
            계정과 그동안의 토론 기록·통계가
            <br />
            모두 영구히 삭제되며 되돌릴 수 없어요.
          </DeleteDescription>
          {withdrawError && <DeleteError>{withdrawError}</DeleteError>}
          <ModalActions>
            <Button
              variant="outline"
              fullWidth
              disabled={isWithdrawing}
              onClick={() => {
                setIsDeleteOpen(false);
                setWithdrawError(null);
              }}
            >
              돌아가기
            </Button>
            <Button variant="danger" fullWidth disabled={isWithdrawing} onClick={handleWithdraw}>
              {isWithdrawing ? '탈퇴하는 중…' : '탈퇴하기'}
            </Button>
          </ModalActions>
        </DeleteModalBody>
      </Modal>
    </>
  );
}
