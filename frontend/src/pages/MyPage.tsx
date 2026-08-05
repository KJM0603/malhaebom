import { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { ApiError } from '../api/client';
import { fetchMyStudentProfile, type StudentProfileResponse } from '../api/student';
import { updateProfileImage, withdrawAccount } from '../api/user';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { Modal } from '../components/Modal';
import { AVATARS, findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';

function formatTeamSide(teamSide: string) {
  return ['AFF', 'PRO', 'aff', 'pro', '찬성'].includes(teamSide) ? '찬성' : '반대';
}

/** 누적 종합 피드백의 세 문단 제목. 종합 총평은 아래 SummaryBox 가 따로 담는다. */
const FEEDBACK_HEADS = ['꾸준히 잘하는 점', '눈에 띄게 성장한 점', '앞으로 더 해볼 점'];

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
  align-items: flex-start;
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

const feedbackLabelColor: Record<number, ReturnType<typeof css>> = {
  0: css`
    color: ${({ theme }) => theme.colors.secondaryPressed};
  `,
  1: css`
    color: ${({ theme }) => theme.colors.primaryHover};
  `,
  2: css`
    color: ${({ theme }) => theme.colors.accentHover};
  `,
};

const FeedbackLabel = styled.div<{ $index: number }>`
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  ${({ $index }) => feedbackLabelColor[$index]}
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
  padding: ${({ theme }) => theme.spacing.lg};
`;

const DiscussionItemFiller = styled(DiscussionItem)`
  visibility: hidden;
  pointer-events: none;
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

const PAGER_VISIBLE_COUNT = 5;

/**
 * 현재 페이지가 속한 5개짜리 구간만 번호로 보여주고, 앞/뒤에 더 있으면 "..."로 생략한다.
 * "..."를 누르면 그 방향으로 한 구간(5페이지)씩 이동한다.
 */
function getPagerWindow(currentPage: number, totalPages: number): (number | 'ellipsis')[] {
  const chunkStart = Math.floor(currentPage / PAGER_VISIBLE_COUNT) * PAGER_VISIBLE_COUNT;
  const chunkEnd = Math.min(totalPages - 1, chunkStart + PAGER_VISIBLE_COUNT - 1);

  const pages: (number | 'ellipsis')[] = [];
  if (chunkStart > 0) pages.push('ellipsis');
  for (let page = chunkStart; page <= chunkEnd; page += 1) {
    pages.push(page);
  }
  if (chunkEnd < totalPages - 1) pages.push('ellipsis');

  return pages;
}

const PagerRow = styled.div`
  display: flex;
  align-items: center;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing['2xs']};
  margin-top: ${({ theme }) => theme.spacing.lg};
`;

const PagerButton = styled.button<{ $active?: boolean; $disabled?: boolean }>`
  min-width: 32px;
  height: 32px;
  padding: 0 ${({ theme }) => theme.spacing.sm};
  border-radius: ${({ theme }) => theme.radii.sm};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  cursor: ${({ $disabled }) => ($disabled ? 'not-allowed' : 'pointer')};
  border: 1px solid ${({ $active, theme }) => ($active ? 'transparent' : theme.colors.border)};
  background: ${({ $active, theme }) => ($active ? theme.colors.primary : theme.colors.backwhite)};
  color: ${({ $active, $disabled, theme }) =>
    $active ? theme.colors.white : $disabled ? theme.colors.textDisabled : theme.colors.textMuted};
`;

const PagerEllipsis = styled.button`
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 32px;
  height: 32px;
  border: none;
  background: none;
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  cursor: pointer;

  &:hover {
    color: ${({ theme }) => theme.colors.textMuted};
  }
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
  const { user, setProfileImageId, logout } = useCurrentUser();
  const [isGearOpen, setIsGearOpen] = useState(false);
  const [isEditOpen, setIsEditOpen] = useState(false);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);
  const [isWithdrawing, setIsWithdrawing] = useState(false);
  const [withdrawError, setWithdrawError] = useState<string | null>(null);
  const [pendingProfileImageId, setPendingProfileImageId] = useState(user.profileImageId);
  const [isSavingAvatar, setIsSavingAvatar] = useState(false);
  const [saveAvatarError, setSaveAvatarError] = useState<string | null>(null);
  const [profile, setProfile] = useState<StudentProfileResponse | null>(null);
  const [isLoadingProfile, setIsLoadingProfile] = useState(true);
  const [profileError, setProfileError] = useState<string | null>(null);
  const [discussionPage, setDiscussionPage] = useState(0);
  const gearRef = useRef<HTMLDivElement>(null);

  const DISCUSSIONS_PER_PAGE = 3;
  const debates = profile?.debates ?? [];
  const totalDiscussionPages = Math.max(1, Math.ceil(debates.length / DISCUSSIONS_PER_PAGE));
  const pagedDebates = debates.slice(
    discussionPage * DISCUSSIONS_PER_PAGE,
    (discussionPage + 1) * DISCUSSIONS_PER_PAGE,
  );

  const overallEvaluation = profile?.overallEvaluation ?? null;
  // 누적 피드백이 근거로 삼은 토론 수를 보여 준다. 삭제된 방이나 평가가 없는 방은
  // 참여 이력에는 남지만 누적 계산에는 들어가지 않아 debates.length 와 다를 수 있다.
  const cumulativeDebateCount = overallEvaluation?.sessionCount ?? debates.length;
  // 문단이 비어 있어도 라벨 색은 고정되도록 원래 순서를 index 로 들고 간다.
  const feedbackPoints = [
    overallEvaluation?.consistentStrengthsSummary,
    overallEvaluation?.notableGrowthSummary,
    overallEvaluation?.priorityNextAction,
  ]
    .map((text, index) => ({ head: FEEDBACK_HEADS[index], text, index }))
    .filter((point) => Boolean(point.text));

  useEffect(() => {
    let cancelled = false;
    setIsLoadingProfile(true);
    setProfileError(null);
    fetchMyStudentProfile()
      .then((data) => {
        if (!cancelled) setProfile(data);
      })
      .catch((error) => {
        if (!cancelled) {
          setProfileError(
            error instanceof ApiError ? error.message : '토론 기록을 불러오지 못했어요.',
          );
        }
      })
      .finally(() => {
        if (!cancelled) setIsLoadingProfile(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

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
    setPendingProfileImageId(user.profileImageId);
    setSaveAvatarError(null);
    setIsGearOpen(false);
    setIsEditOpen(true);
  };

  const saveEdit = async () => {
    if (isSavingAvatar) return;

    setIsSavingAvatar(true);
    setSaveAvatarError(null);
    try {
      await updateProfileImage(pendingProfileImageId);
      setProfileImageId(pendingProfileImageId);
      setIsEditOpen(false);
    } catch (error) {
      setSaveAvatarError(
        error instanceof ApiError ? error.message : '프로필 이미지를 저장하지 못했어요.',
      );
    } finally {
      setIsSavingAvatar(false);
    }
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

  const studentAvatar = findAvatarByProfileImageId(user.profileImageId);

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
            <StudentMeta>토론 {profile?.debates.length ?? 0}회 참여</StudentMeta>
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
              <FeedbackSubtitle>지금까지 토론 {cumulativeDebateCount}회</FeedbackSubtitle>
            </FeedbackHeader>
            {isLoadingProfile ? (
              <EmptyState>불러오는 중…</EmptyState>
            ) : profileError ? (
              <EmptyState>{profileError}</EmptyState>
            ) : !profile || debates.length === 0 ? (
              <EmptyState>
                아직 참여한 토론이 없어요. 첫 토론을 마치면 피드백이 여기에 쌓여요.
              </EmptyState>
            ) : overallEvaluation ? (
              <>
                {feedbackPoints.length > 0 && (
                  <FeedbackList>
                    {feedbackPoints.map((point) => (
                      <div key={point.head}>
                        <FeedbackLabel $index={point.index}>{point.head}</FeedbackLabel>
                        <FeedbackDescription>{point.text}</FeedbackDescription>
                      </div>
                    ))}
                  </FeedbackList>
                )}
                <SummaryBox>
                  <b>종합 총평</b> — {overallEvaluation.content}
                </SummaryBox>
              </>
            ) : (
              <EmptyState>아직 종합 피드백이 준비되지 않았어요.</EmptyState>
            )}
          </FeedbackCard>

          <DiscussionSidebar>
            <SidebarLabel>참여한 토론</SidebarLabel>
            {isLoadingProfile ? (
              <EmptyState>불러오는 중…</EmptyState>
            ) : profileError ? (
              <EmptyState>{profileError}</EmptyState>
            ) : !profile || debates.length === 0 ? (
              <EmptyState>아직 참여한 토론이 없어요.</EmptyState>
            ) : (
              <>
                {pagedDebates.map((debate) => (
                  <DiscussionItem
                    key={debate.debateRoomId}
                    size="sm"
                    onClick={() => navigate(`/mypage/result/${debate.debateRoomId}`)}
                  >
                    <DiscussionInfo>
                      <DiscussionTitle>{debate.roomName}</DiscussionTitle>
                      <DiscussionMeta>
                        {debate.debateTopic} | {formatTeamSide(debate.teamSide)}
                      </DiscussionMeta>
                    </DiscussionInfo>
                    <DiscussionLink>결과 ›</DiscussionLink>
                  </DiscussionItem>
                ))}
                {Array.from({ length: DISCUSSIONS_PER_PAGE - pagedDebates.length }, (_, index) => (
                  <DiscussionItemFiller key={`filler-${index}`} size="sm" aria-hidden="true">
                    <DiscussionInfo>
                      <DiscussionTitle>-</DiscussionTitle>
                      <DiscussionMeta>-</DiscussionMeta>
                    </DiscussionInfo>
                    <DiscussionLink>-</DiscussionLink>
                  </DiscussionItemFiller>
                ))}
                {totalDiscussionPages > 1 && (
                  <PagerRow>
                    <PagerButton
                      type="button"
                      $disabled={discussionPage === 0}
                      disabled={discussionPage === 0}
                      onClick={() => setDiscussionPage((page) => Math.max(0, page - 1))}
                    >
                      ‹
                    </PagerButton>
                    {getPagerWindow(discussionPage, totalDiscussionPages).map((page, index) =>
                      page === 'ellipsis' ? (
                        <PagerEllipsis
                          key={`ellipsis-${index}`}
                          type="button"
                          onClick={() =>
                            setDiscussionPage((current) =>
                              index === 0
                                ? Math.max(0, current - PAGER_VISIBLE_COUNT)
                                : Math.min(totalDiscussionPages - 1, current + PAGER_VISIBLE_COUNT),
                            )
                          }
                        >
                          …
                        </PagerEllipsis>
                      ) : (
                        <PagerButton
                          key={page}
                          type="button"
                          $active={discussionPage === page}
                          onClick={() => setDiscussionPage(page)}
                        >
                          {page + 1}
                        </PagerButton>
                      ),
                    )}
                    <PagerButton
                      type="button"
                      $disabled={discussionPage === totalDiscussionPages - 1}
                      disabled={discussionPage === totalDiscussionPages - 1}
                      onClick={() =>
                        setDiscussionPage((page) => Math.min(totalDiscussionPages - 1, page + 1))
                      }
                    >
                      ›
                    </PagerButton>
                  </PagerRow>
                )}
              </>
            )}
          </DiscussionSidebar>
        </MainGrid>
      </Content>

      <Modal
        isOpen={isEditOpen}
        onClose={() => {
          if (isSavingAvatar) return;
          setIsEditOpen(false);
        }}
        maxWidth="460px"
      >
        <ModalTitle>프로필 수정</ModalTitle>
        <ModalDescription>닉네임과 프로필 이미지를 바꿀 수 있어요</ModalDescription>
        <AvatarGrid>
          {AVATARS.map((avatar) => (
            <AvatarOption
              key={avatar.id}
              type="button"
              $selected={pendingProfileImageId === avatar.profileImageId}
              onClick={() => setPendingProfileImageId(avatar.profileImageId)}
              title={avatar.label}
            >
              <AvatarOptionImg src={avatar.icon} alt={avatar.label} />
            </AvatarOption>
          ))}
        </AvatarGrid>
        {saveAvatarError && <DeleteError>{saveAvatarError}</DeleteError>}
        <ModalActions>
          <Button
            variant="outline"
            fullWidth
            disabled={isSavingAvatar}
            onClick={() => setIsEditOpen(false)}
          >
            취소
          </Button>
          <Button variant="primary" fullWidth disabled={isSavingAvatar} onClick={saveEdit}>
            {isSavingAvatar ? '저장하는 중…' : '저장하기'}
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
