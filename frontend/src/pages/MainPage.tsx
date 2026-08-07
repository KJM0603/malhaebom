import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useNavigate } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { deleteDebateRoom, fetchDebateRooms } from '../api/debateRoom';
import { createGroup, fetchManagedGroups, fetchParticipatingGroups, joinGroup } from '../api/group';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { Input } from '../components/Input';
import { Modal } from '../components/Modal';
import { StatusBadge } from '../components/StatusBadge';
import { AVATARS, findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { theme } from '../styles/theme';
import type { DiscussionRoomStatus, DiscussionRoomSummary } from '../types/discussionRoom';
import type { MyGroupSummary } from '../types/group';

type StatusFilter = 'all' | DiscussionRoomStatus;

const ROOM_BORDER_COLOR: Record<DiscussionRoomStatus, string> = {
  waiting: theme.colors.secondary,
  inProgress: theme.colors.primary,
  completed: theme.colors.borderStrong,
};

const STATUS_FILTERS: { value: 'all' | 'waiting' | 'inProgress'; label: string }[] = [
  { value: 'all', label: '전체' },
  { value: 'waiting', label: '대기' },
  { value: 'inProgress', label: '진행' },
];

const ROOMS_PER_PAGE = 5;
const MAX_PAGE_BUTTONS = 5;

const INVITE_CODE_LENGTH = 4;
/** Invite code는 영문 대문자·숫자만 사용하므로(SecureInviteCodeGenerator), 그 외 문자는 입력 단계에서 걸러낸다. */
const INVITE_CODE_ALLOWED_CHARS = /[^A-Z0-9]/g;
/** Backend CreateGroupRequest.groupName의 @Size(max = 100)과 맞춘다. */
const MAX_GROUP_NAME_LENGTH = 100;

const DEBATE_FORMAT_NAMES: Record<string, string> = {
  minsa: '민사식 토론',
  pf: '퍼블릭 포럼 토론',
  ld: '링컨-더글러스 토론',
  kp: '칼 포퍼 토론',
};

interface CallLogEntry {
  id: string;
  avatarId: string;
  sender: string;
  reason: string;
  room: string;
  rel: string;
}

/** TeacherDashboardPage의 호출 알림과 같은 형태의 목업. API 연동 전까지는 화면별로 각자 목업을 든다. */
const RECENT_CALL_LOG: CallLogEntry[] = [
  {
    id: 'c1',
    avatarId: 'panda',
    sender: '최유나',
    reason: '친구와 다툼이 생겼어요',
    room: '일회용품 금지 토론',
    rel: '25분 전',
  },
  {
    id: 'c2',
    avatarId: 'rabbit',
    sender: '박지호',
    reason: '화면·소리가 이상해요',
    room: '일회용품 금지 토론',
    rel: '2시간 전',
  },
  {
    id: 'c3',
    avatarId: 'cat',
    sender: '이서연',
    reason: '친구와 다툼이 생겼어요',
    room: '스마트폰 사용 토론',
    rel: '어제',
  },
];

function findAvatar(avatarId: string) {
  return AVATARS.find((avatar) => avatar.id === avatarId) ?? AVATARS[0];
}

const Page = styled.div`
  min-height: 100svh;
  background: ${({ theme }) => theme.colors.background};
`;

const Main = styled.main`
  width: calc(100% - 48px);
  max-width: ${({ theme }) => theme.layout.maxWidth};
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing['2xl']} 0 ${({ theme }) => theme.spacing['4xl']};
`;

const TitleRow = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.lg};
  margin-bottom: ${({ theme }) => theme.spacing.lg};
  flex-wrap: wrap;
`;

const PageTitle = styled.h2`
  flex-shrink: 0;
  margin: 0;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.xl};
`;

const SearchRow = styled.div`
  position: relative;
  flex: 1;
  min-width: 180px;
  max-width: 320px;
`;

const SearchNoResultText = styled.span`
  position: absolute;
  left: calc(100% + ${({ theme }) => theme.spacing.sm});
  top: 50%;
  transform: translateY(-50%);
  white-space: nowrap;
  pointer-events: none;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const FilterTabs = styled.div`
  display: flex;
  flex-shrink: 0;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-left: auto;
`;

const FilterTab = styled.button<{ $active: boolean }>`
  border-radius: ${({ theme }) => theme.radii.full};
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.lg};
  border: 2px solid
    ${({ $active, theme }) => ($active ? theme.colors.primary : theme.colors.border)};
  background: ${({ $active, theme }) => ($active ? theme.colors.primary : theme.colors.backwhite)};
  color: ${({ $active, theme }) => ($active ? theme.colors.white : theme.colors.textMuted)};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  cursor: pointer;
  transition: border-color ${({ theme }) => theme.transitions.fast};

  &:hover:not(:disabled) {
    ${({ $active, theme }) =>
      !$active &&
      css`
        border-color: ${theme.colors.primary};
      `}
  }
`;

const RoomGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: ${({ theme }) => theme.spacing.lg};
`;

const Pagination = styled.div`
  display: flex;
  justify-content: center;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-top: ${({ theme }) => theme.spacing.xl};
`;

const PageButton = styled.button<{ $active?: boolean }>`
  min-width: 36px;
  height: 36px;
  padding: 0 ${({ theme }) => theme.spacing.sm};
  border-radius: ${({ theme }) => theme.radii.full};
  border: 2px solid
    ${({ $active, theme }) => ($active ? theme.colors.primary : theme.colors.border)};
  background: ${({ $active, theme }) => ($active ? theme.colors.primary : theme.colors.backwhite)};
  color: ${({ $active, theme }) => ($active ? theme.colors.white : theme.colors.textMuted)};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  cursor: pointer;
  transition: border-color ${({ theme }) => theme.transitions.fast};

  &:hover:not(:disabled) {
    ${({ $active, theme }) =>
      !$active &&
      css`
        border-color: ${theme.colors.primary};
      `}
  }

  &:disabled {
    opacity: ${({ theme }) => theme.opacity.disabled};
    cursor: not-allowed;
  }
`;

const RoomCard = styled(Card)`
  position: relative;
  display: flex;
  flex-direction: column;
`;

const ViewResultButton = styled(Button)`
  background: #a9997f;
  box-shadow: 0 3px 0 #8a7c66;

  &:hover:not(:disabled) {
    background: #b6a88f;
  }
`;

const DeleteRoomBadge = styled.button`
  position: absolute;
  top: -9px;
  right: -9px;
  z-index: 5;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: ${({ theme }) => theme.radii.full};
  border: 1.5px solid ${({ theme }) => theme.colors.borderMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.danger};
  font-size: 13px;
  line-height: 1;
  cursor: pointer;
  box-shadow: ${({ theme }) => theme.shadows.sm};
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ theme }) => theme.colors.dangerLight};
  }
`;

const RoomCardHeader = styled.div`
  align-items: center;
  justify-content: flex-end;
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const RoomTitle = styled.div`
  margin: ${({ theme }) => theme.spacing.sm} 0 ${({ theme }) => theme.spacing['2xs']};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const RoomTopic = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.md};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  flex: 1;
`;

const RoomTags = styled.div`
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing['2xs']};
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const RoomTag = styled.span`
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: ${({ theme }) => theme.spacing['2xs']} ${({ theme }) => theme.spacing.sm};
  background: ${({ theme }) => theme.colors.accentLight};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const RoomCountTags = styled.div`
  display: flex;
  flex-wrap: wrap;
  gap: ${({ theme }) => theme.spacing['2xs']};
`;

const CreateRoomCard = styled.button`
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing.xs};
  min-height: 220px;
  border: 2px solid transparent;
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.lg};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.textMuted};
  cursor: pointer;

  &:hover {
    border-color: ${({ theme }) => theme.colors.primary};
  }
`;

const CreateRoomIcon = styled.span`
  display: flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 44px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surface};
  color: ${({ theme }) => theme.colors.primary};
  font-size: ${({ theme }) => theme.fontSizes.xl};
`;

const CreateRoomTitle = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.md};
  color: ${({ theme }) => theme.colors.text};
`;

const CreateRoomDesc = styled.span`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textSubtle};
  text-align: center;
`;

const NoResultText = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.lg};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const EmptyState = styled(Card)`
  text-align: center;
  padding: ${({ theme }) => theme.spacing['3xl']};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const DeleteModalTitle = styled.div`
  margin-bottom: ${({ theme }) => theme.spacing.sm};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
`;

const DeleteModalDesc = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.xs};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.loose};

  b {
    color: ${({ theme }) => theme.colors.danger};
  }
`;

const DeleteModalActions = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-top: ${({ theme }) => theme.spacing.lg};
`;

const BellHeader = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border-bottom: 1px solid ${({ theme }) => theme.colors.borderMuted};
`;

const BellTitle = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const BellPeriod = styled.span`
  margin-left: auto;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const BellList = styled.div`
  display: flex;
  flex-direction: column;
  max-height: 300px;
  overflow-y: auto;
`;

const BellRow = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
  align-items: flex-start;
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border-top: 1px solid ${({ theme }) => theme.colors.borderMuted};
`;

const BellAvatar = styled.div`
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
`;

const BellAvatarImg = styled.img`
  width: 100%;
  height: 100%;
  object-fit: cover;
`;

const BellBody = styled.div`
  flex: 1;
  min-width: 0;
`;

const BellSender = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ theme }) => theme.colors.text};
`;

const BellReason = styled.span`
  font-weight: ${({ theme }) => theme.fontWeights.regular};
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const BellMeta = styled.div`
  margin-top: 2px;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const BellEmptyRow = styled.div`
  padding: ${({ theme }) => theme.spacing.xl};
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const BellFooter = styled.button`
  width: 100%;
  padding: ${({ theme }) => theme.spacing.md};
  border-top: 1px solid ${({ theme }) => theme.colors.borderMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.primaryHover};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ theme }) => theme.colors.surface};
  }
`;

const SwitcherWrapper = styled.div`
  position: relative;
`;

const SwitcherTrigger = styled.button`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  padding: ${({ theme }) => theme.spacing['2xs']} ${({ theme }) => theme.spacing.xs};
  border-radius: ${({ theme }) => theme.radii.md};
  border: none;
  background: transparent;
  color: ${({ theme }) => theme.colors.text};
  cursor: pointer;
  text-align: left;
  max-width: 100%;

  &:hover {
    background: ${({ theme }) => theme.colors.surface};
  }
`;

const SwitcherTitleGroup = styled.div`
  min-width: 0;
`;

const SwitcherName = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing['2xs']};
  overflow: hidden;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
  color: ${({ theme }) => theme.colors.text};
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const SwitcherChevron = styled.span<{ $open: boolean }>`
  flex-shrink: 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textSubtle};
  transform: rotate(${({ $open }) => ($open ? '180deg' : '0deg')});
  transition: transform ${({ theme }) => theme.transitions.fast};
`;

const SwitcherMeta = styled.div`
  margin-top: 2px;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const SwitcherPanel = styled.div`
  position: absolute;
  width: 300px;
  border-radius: ${({ theme }) => theme.radii.lg};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.lg};
  overflow: hidden;
  z-index: ${({ theme }) => theme.zIndex.dropdown};
`;

const SwitcherPanelHeading = styled.div`
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.md} 0;
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const SwitcherOption = styled.button<{ $selected: boolean }>`
  display: flex;
  align-items: center;
  width: 100%;
  gap: ${({ theme }) => theme.spacing.sm};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  border: none;
  background: ${({ $selected, theme }) => ($selected ? theme.colors.accentLight : 'transparent')};
  cursor: pointer;
  text-align: left;

  &:hover {
    background: ${({ theme }) => theme.colors.surface};
  }
`;

const SwitcherOptionText = styled.div`
  flex: 1;
  min-width: 0;
`;

const SwitcherOptionName = styled.div`
  overflow: hidden;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const SwitcherOptionMeta = styled.div`
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const SwitcherCheck = styled.span`
  flex-shrink: 0;
  color: ${({ theme }) => theme.colors.secondaryPressed};
`;

const SwitcherFooter = styled.button`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xs};
  width: 100%;
  padding: ${({ theme }) => theme.spacing.md};
  border: none;
  border-top: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: transparent;
  color: ${({ theme }) => theme.colors.accentHover};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  cursor: pointer;

  &:hover {
    background: ${({ theme }) => theme.colors.surface};
  }
`;

const JoinModalTitle = styled.h2`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xs};
  margin-bottom: ${({ theme }) => theme.spacing.xs};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
`;

const JoinModalDesc = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.lg};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  line-height: ${({ theme }) => theme.lineHeights.loose};

  b {
    color: ${({ theme }) => theme.colors.text};
  }
`;

const JoinCodeInput = styled.input<{ $error: boolean }>`
  box-sizing: border-box;
  width: 100%;
  border: 1.5px solid ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.border)};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.lg};
  text-align: center;
  letter-spacing: 8px;
  background: ${({ theme }) => theme.colors.surface};
  color: ${({ theme }) => theme.colors.primaryHover};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
  text-transform: uppercase;
  outline: none;
  transition: border-color ${({ theme }) => theme.transitions.fast};

  &::placeholder {
    color: ${({ theme }) => theme.colors.textSubtle};
  }

  &:focus {
    border-color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.primary)};
  }
`;

const JoinHelperText = styled.p<{ $error: boolean }>`
  margin: ${({ theme }) => theme.spacing['2xs']} 0 0;
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.textSubtle)};
`;

const JoinCloseLink = styled.button`
  display: block;
  width: 100%;
  margin-top: ${({ theme }) => theme.spacing.sm};
  padding: ${({ theme }) => theme.spacing.xs} 0;
  background: transparent;
  border: none;
  color: ${({ theme }) => theme.colors.textMuted};
  font-family: inherit;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  cursor: pointer;

  &:disabled {
    cursor: not-allowed;
    opacity: ${({ theme }) => theme.opacity.disabled};
  }
`;

const JoinCodeBox = styled.div`
  margin: ${({ theme }) => theme.spacing.md} 0 ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.lg};
  background: ${({ theme }) => theme.colors.accentLight};
  padding: ${({ theme }) => theme.spacing.lg} 0;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
  letter-spacing: 4px;
  color: ${({ theme }) => theme.colors.primaryHover};
  text-align: center;
`;

interface GroupSwitcherProps {
  groups: MyGroupSummary[];
  selectedGroup: MyGroupSummary;
  isTeacher: boolean;
  onSelect: (group: MyGroupSummary) => void;
  onGroupsChanged: () => Promise<void>;
}

function GroupSwitcher({
  groups,
  selectedGroup,
  isTeacher,
  onSelect,
  onGroupsChanged,
}: GroupSwitcherProps) {
  const [isOpen, setIsOpen] = useState(false);
  const [panelPosition, setPanelPosition] = useState({ top: 0, left: 0 });
  const wrapperRef = useRef<HTMLDivElement>(null);
  const triggerRef = useRef<HTMLButtonElement>(null);
  const panelRef = useRef<HTMLDivElement>(null);

  const [isJoinOpen, setIsJoinOpen] = useState(false);
  const [inviteCode, setInviteCode] = useState('');
  const [joinFieldError, setJoinFieldError] = useState('');
  const [joinServerError, setJoinServerError] = useState('');
  const [isJoinSubmitting, setIsJoinSubmitting] = useState(false);
  const [joinResult, setJoinResult] = useState<{ groupName: string; memberCount: number } | null>(
    null,
  );

  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [groupName, setGroupName] = useState('');
  const [createFieldError, setCreateFieldError] = useState('');
  const [isCreateSubmitting, setIsCreateSubmitting] = useState(false);
  const [createResult, setCreateResult] = useState<{
    groupName: string;
    inviteCode: string;
  } | null>(null);

  const closeJoinModal = () => {
    if (isJoinSubmitting) return;
    setIsJoinOpen(false);
    setInviteCode('');
    setJoinFieldError('');
    setJoinServerError('');
    setJoinResult(null);
  };

  const submitJoin = async () => {
    if (inviteCode.length !== INVITE_CODE_LENGTH) {
      setJoinFieldError('4자리 그룹 코드를 입력해 주세요.');
      return;
    }

    setJoinFieldError('');
    setJoinServerError('');
    setIsJoinSubmitting(true);

    try {
      const result = await joinGroup({ inviteCode });
      setJoinResult(result);
      await onGroupsChanged();
    } catch (error) {
      setJoinServerError(
        error instanceof Error ? error.message : '그룹 코드를 다시 확인해 주세요.',
      );
    } finally {
      setIsJoinSubmitting(false);
    }
  };

  const closeCreateModal = () => {
    if (isCreateSubmitting) return;
    setIsCreateOpen(false);
    setGroupName('');
    setCreateFieldError('');
    setCreateResult(null);
  };

  const submitCreate = async () => {
    const trimmedName = groupName.trim();
    if (trimmedName.length === 0) {
      setCreateFieldError('그룹 이름을 입력해 주세요.');
      return;
    }

    setCreateFieldError('');
    setIsCreateSubmitting(true);

    try {
      const result = await createGroup({ groupName: trimmedName });
      setCreateResult(result);
      await onGroupsChanged();
    } catch (error) {
      setCreateFieldError(error instanceof Error ? error.message : '그룹을 만들지 못했어요.');
    } finally {
      setIsCreateSubmitting(false);
    }
  };

  useEffect(() => {
    if (!isOpen) return;

    const handleClickOutside = (event: MouseEvent) => {
      const target = event.target as Node;
      if (wrapperRef.current?.contains(target) || panelRef.current?.contains(target)) {
        return;
      }
      setIsOpen(false);
    };

    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [isOpen]);

  useEffect(() => {
    if (!isOpen) return;

    // 헤더 h1의 overflow: hidden에 드롭다운이 잘리지 않도록 document.body로 portal하고,
    // 위치는 트리거 기준으로 직접 계산한다.
    const handleReposition = () => setIsOpen(false);
    window.addEventListener('scroll', handleReposition, true);
    window.addEventListener('resize', handleReposition);
    return () => {
      window.removeEventListener('scroll', handleReposition, true);
      window.removeEventListener('resize', handleReposition);
    };
  }, [isOpen]);

  const openSwitcher = () => {
    const rect = triggerRef.current?.getBoundingClientRect();
    if (rect) {
      setPanelPosition({
        top: rect.bottom + window.scrollY + 8,
        left: rect.left + window.scrollX,
      });
    }
    setIsOpen(true);
  };

  return (
    <SwitcherWrapper ref={wrapperRef}>
      <SwitcherTrigger
        ref={triggerRef}
        type="button"
        onClick={() => (isOpen ? setIsOpen(false) : openSwitcher())}
        aria-expanded={isOpen}
        aria-haspopup="listbox"
      >
        <SwitcherTitleGroup>
          <SwitcherName>
            {selectedGroup.name}
            <SwitcherChevron $open={isOpen}>▼</SwitcherChevron>
          </SwitcherName>
          <SwitcherMeta>
            {selectedGroup.inviteCode ? `그룹 코드 ${selectedGroup.inviteCode} · ` : ''}구성원{' '}
            {selectedGroup.memberCount}명
          </SwitcherMeta>
        </SwitcherTitleGroup>
      </SwitcherTrigger>
      {isOpen &&
        createPortal(
          <SwitcherPanel
            ref={panelRef}
            role="listbox"
            style={{ top: panelPosition.top, left: panelPosition.left }}
          >
            <SwitcherPanelHeading>내 그룹 {groups.length}개</SwitcherPanelHeading>
            {groups.map((group) => {
              const selected = group.id === selectedGroup.id;
              return (
                <SwitcherOption
                  key={group.id}
                  type="button"
                  role="option"
                  aria-selected={selected}
                  $selected={selected}
                  onClick={() => {
                    onSelect(group);
                    setIsOpen(false);
                  }}
                >
                  <SwitcherOptionText>
                    <SwitcherOptionName>{group.name}</SwitcherOptionName>
                    <SwitcherOptionMeta>
                      {group.inviteCode ? `코드 ${group.inviteCode} · ` : ''}
                      {group.memberCount}명
                    </SwitcherOptionMeta>
                  </SwitcherOptionText>
                  {selected && <SwitcherCheck>✓</SwitcherCheck>}
                </SwitcherOption>
              );
            })}
            <SwitcherFooter
              type="button"
              onClick={() => {
                setIsOpen(false);
                if (isTeacher) {
                  setIsCreateOpen(true);
                } else {
                  setIsJoinOpen(true);
                }
              }}
            >
              {isTeacher ? '다른 그룹 생성하기' : '다른 그룹 참여하기'}
            </SwitcherFooter>
          </SwitcherPanel>,
          document.body,
        )}

      <Modal isOpen={isJoinOpen} onClose={closeJoinModal} maxWidth="360px">
        {!joinResult ? (
          <>
            <JoinModalTitle>그룹 참여하기</JoinModalTitle>
            <JoinModalDesc>
              선생님이나 친구가 알려준 <b>그룹 코드</b>를 입력하면 그룹에 들어가요
            </JoinModalDesc>
            <JoinCodeInput
              value={inviteCode}
              disabled={isJoinSubmitting}
              onChange={(event) => {
                const sanitized = event.target.value
                  .toUpperCase()
                  .replace(INVITE_CODE_ALLOWED_CHARS, '')
                  .slice(0, INVITE_CODE_LENGTH);
                setInviteCode(sanitized);
                setJoinFieldError('');
              }}
              placeholder="예: AB39"
              maxLength={INVITE_CODE_LENGTH}
              $error={!!joinFieldError || !!joinServerError}
            />
            {joinFieldError && <JoinHelperText $error>{joinFieldError}</JoinHelperText>}
            {joinServerError && <JoinHelperText $error>{joinServerError}</JoinHelperText>}
            <Button
              variant="secondary"
              fullWidth
              style={{ marginTop: 16 }}
              onClick={submitJoin}
              disabled={isJoinSubmitting}
            >
              {isJoinSubmitting ? '참여하는 중…' : '그룹 참여하기'}
            </Button>
            <JoinCloseLink type="button" onClick={closeJoinModal} disabled={isJoinSubmitting}>
              닫기
            </JoinCloseLink>
          </>
        ) : (
          <div style={{ textAlign: 'center' }}>
            <JoinModalTitle style={{ justifyContent: 'center' }}>그룹에 참여했어요!</JoinModalTitle>
            <JoinModalDesc>
              {joinResult.groupName} · 구성원 {joinResult.memberCount}명
            </JoinModalDesc>
            <JoinCodeBox>{inviteCode}</JoinCodeBox>
            <Button variant="primary" fullWidth onClick={closeJoinModal}>
              확인
            </Button>
          </div>
        )}
      </Modal>

      <Modal isOpen={isCreateOpen} onClose={closeCreateModal} maxWidth="360px">
        {!createResult ? (
          <>
            <JoinModalTitle>➕ 그룹 만들기</JoinModalTitle>
            <JoinModalDesc>
              반·동아리 같은 그룹을 만들면 <b>참여 코드</b>가 발급돼요
            </JoinModalDesc>
            <Input
              label="그룹 이름"
              placeholder="예: 4학년 2반 토론반"
              value={groupName}
              maxLength={MAX_GROUP_NAME_LENGTH}
              disabled={isCreateSubmitting}
              onChange={(event) => {
                setGroupName(event.target.value);
                setCreateFieldError('');
              }}
              error={!!createFieldError}
              helperText={createFieldError || undefined}
            />
            <Button
              variant="secondary"
              fullWidth
              style={{ marginTop: 16 }}
              onClick={submitCreate}
              disabled={isCreateSubmitting}
            >
              {isCreateSubmitting ? '만드는 중…' : '그룹 만들기'}
            </Button>
            <JoinCloseLink type="button" onClick={closeCreateModal} disabled={isCreateSubmitting}>
              닫기
            </JoinCloseLink>
          </>
        ) : (
          <div style={{ textAlign: 'center' }}>
            <JoinModalTitle style={{ justifyContent: 'center' }}>
              그룹이 만들어졌어요!
            </JoinModalTitle>
            <JoinModalDesc>
              아래 코드를 학생들에게 공유하면
              <br />
              그룹에 참여할 수 있어요
            </JoinModalDesc>
            <JoinCodeBox>{createResult.inviteCode}</JoinCodeBox>
            <Button variant="primary" fullWidth onClick={closeCreateModal}>
              확인
            </Button>
          </div>
        )}
      </Modal>
    </SwitcherWrapper>
  );
}

const lastGroupIdStorageKey = (userId: string) => `mainpage:lastGroupId:${userId}`;

function readStoredGroupId(userId: string): number | undefined {
  const raw = window.localStorage.getItem(lastGroupIdStorageKey(userId));
  const parsed = raw ? Number(raw) : NaN;
  return Number.isSafeInteger(parsed) ? parsed : undefined;
}

export function MainPage() {
  const navigate = useNavigate();
  const { user } = useCurrentUser();
  const avatar = findAvatarByProfileImageId(user.profileImageId);
  const isTeacher = user.role === 'teacher';

  const [groups, setGroups] = useState<MyGroupSummary[]>([]);
  const [selectedGroupId, setSelectedGroupId] = useState<number>();
  const [isGroupsLoading, setIsGroupsLoading] = useState(true);
  const [groupsError, setGroupsError] = useState('');
  const [statusFilter, setStatusFilter] = useState<StatusFilter>('all');
  const [currentPage, setCurrentPage] = useState(1);
  const [searchQuery, setSearchQuery] = useState('');
  const [roomsByGroup, setRoomsByGroup] = useState<Record<number, DiscussionRoomSummary[]>>({});
  const [roomsError, setRoomsError] = useState('');
  const [deleteTarget, setDeleteTarget] = useState<DiscussionRoomSummary | null>(null);
  const [bellSeen, setBellSeen] = useState(false);

  const loadGroups = useCallback(async () => {
    setGroupsError('');
    try {
      const result = isTeacher ? await fetchManagedGroups() : await fetchParticipatingGroups();
      const nextGroups = result.map((group, index) => ({
        id: group.groupId,
        name: group.groupName,
        inviteCode: group.inviteCode,
        memberCount: group.memberCount,
        icon: ['📊', '📖', '🗞️'][index % 3],
      }));
      setGroups(nextGroups);
      setSelectedGroupId((current) => {
        if (current && nextGroups.some((group) => group.id === current)) return current;
        const storedGroupId = readStoredGroupId(user.id);
        if (storedGroupId && nextGroups.some((group) => group.id === storedGroupId)) {
          return storedGroupId;
        }
        return nextGroups[0]?.id;
      });
    } catch (error) {
      setGroupsError(error instanceof Error ? error.message : '그룹을 불러오지 못했어요.');
    } finally {
      setIsGroupsLoading(false);
    }
  }, [isTeacher, user.id]);

  useEffect(() => {
    if (!selectedGroupId) return;
    window.localStorage.setItem(lastGroupIdStorageKey(user.id), String(selectedGroupId));
  }, [selectedGroupId, user.id]);

  useEffect(() => {
    void loadGroups();
  }, [loadGroups]);

  const selectedGroup = groups.find((group) => group.id === selectedGroupId);
  const rooms = useMemo(
    () => (selectedGroup ? (roomsByGroup[selectedGroup.id] ?? []) : []),
    [selectedGroup, roomsByGroup],
  );

  const unreadCallCount = bellSeen ? 0 : RECENT_CALL_LOG.length;

  useEffect(() => {
    if (!selectedGroupId) return;

    let cancelled = false;
    const loadRooms = async () => {
      setRoomsError('');
      try {
        const firstPage = await fetchDebateRooms(selectedGroupId);
        const pages = [firstPage];
        for (let page = 1; page < firstPage.totalPages; page += 1) {
          pages.push(await fetchDebateRooms(selectedGroupId, page));
        }
        if (cancelled) return;
        const nextRooms = pages
          .flatMap((result) => result.debateRooms)
          .map((room) => ({
            id: room.debateRoomId,
            title: room.roomName,
            topic: room.debateTopic,
            formatName: DEBATE_FORMAT_NAMES[room.debateType] ?? room.debateType,
            status:
              room.status === 'FINISHED'
                ? ('completed' as const)
                : room.inProgress
                  ? ('inProgress' as const)
                  : ('waiting' as const),
            hostUserName: room.hostUserName,
            participantCount: room.participantCount,
            spectatorCount: room.spectatorCount,
          }));
        setRoomsByGroup((current) => ({ ...current, [selectedGroupId]: nextRooms }));
      } catch (error) {
        if (!cancelled) {
          setRoomsError(error instanceof Error ? error.message : '토론방을 불러오지 못했어요.');
        }
      }
    };

    void loadRooms();
    return () => {
      cancelled = true;
    };
  }, [selectedGroupId]);

  const confirmDeleteRoom = async () => {
    if (!deleteTarget || !selectedGroup) return;

    try {
      await deleteDebateRoom(deleteTarget.id);
      setRoomsByGroup((prev) => ({
        ...prev,
        [selectedGroup.id]: (prev[selectedGroup.id] ?? []).filter(
          (room) => room.id !== deleteTarget.id,
        ),
      }));
      setDeleteTarget(null);
    } catch (error) {
      setRoomsError(error instanceof Error ? error.message : '토론방을 삭제하지 못했어요.');
    }
  };

  const filteredRooms = useMemo(() => {
    const normalizedQuery = searchQuery.trim().toLowerCase();

    return rooms.filter((room) => {
      if (room.status === 'completed') return false;

      const matchesStatus = statusFilter === 'all' || room.status === statusFilter;
      const matchesQuery =
        normalizedQuery.length === 0 ||
        room.title.toLowerCase().includes(normalizedQuery) ||
        room.topic.toLowerCase().includes(normalizedQuery);

      return matchesStatus && matchesQuery;
    });
  }, [rooms, statusFilter, searchQuery]);

  const totalPages = Math.max(1, Math.ceil(filteredRooms.length / ROOMS_PER_PAGE));

  useEffect(() => {
    setCurrentPage(1);
  }, [selectedGroupId, statusFilter, searchQuery]);

  useEffect(() => {
    setCurrentPage((page) => Math.min(page, totalPages));
  }, [totalPages]);

  const paginatedRooms = useMemo(
    () => filteredRooms.slice((currentPage - 1) * ROOMS_PER_PAGE, currentPage * ROOMS_PER_PAGE),
    [filteredRooms, currentPage],
  );

  const pageNumbers = useMemo(() => {
    const groupStart = Math.floor((currentPage - 1) / MAX_PAGE_BUTTONS) * MAX_PAGE_BUTTONS + 1;
    const groupEnd = Math.min(groupStart + MAX_PAGE_BUTTONS - 1, totalPages);
    const pages: number[] = [];
    for (let page = groupStart; page <= groupEnd; page += 1) {
      pages.push(page);
    }
    return pages;
  }, [currentPage, totalPages]);

  const statusCounts = useMemo(() => {
    const counts: Record<'all' | 'waiting' | 'inProgress', number> = {
      all: 0,
      waiting: 0,
      inProgress: 0,
    };
    rooms.forEach((room) => {
      if (room.status === 'waiting' || room.status === 'inProgress') {
        counts[room.status] += 1;
        counts.all += 1;
      }
    });
    return counts;
  }, [rooms]);

  if (isGroupsLoading || !selectedGroup) {
    return (
      <Page>
        <AppHeader
          title="말해봄"
          role={user.role}
          avatarSrc={avatar.icon}
          avatarAlt={avatar.label}
        />
        <Main>
          <EmptyState size="lg">
            {isGroupsLoading
              ? '그룹을 불러오는 중이에요.'
              : groupsError ||
                (isTeacher ? '아직 만든 그룹이 없어요.' : '아직 참여한 그룹이 없어요.')}
            <div style={{ marginTop: 16 }}>
              <Button variant="secondary" onClick={() => navigate('/groups')}>
                {isTeacher ? '그룹 만들기' : '그룹 참여하기'}
              </Button>
            </div>
          </EmptyState>
        </Main>
      </Page>
    );
  }

  return (
    <Page>
      <AppHeader
        title={
          <GroupSwitcher
            groups={groups}
            selectedGroup={selectedGroup}
            isTeacher={isTeacher}
            onSelect={(group) => setSelectedGroupId(group.id)}
            onGroupsChanged={loadGroups}
          />
        }
        role={user.role}
        notificationCount={isTeacher ? unreadCallCount : undefined}
        onNotificationClick={() => setBellSeen(true)}
        notificationPanel={
          isTeacher
            ? (close) => (
                <>
                  <BellHeader>
                    <BellTitle>🔔 호출 알림</BellTitle>
                    <BellPeriod>최근 14일</BellPeriod>
                  </BellHeader>
                  {RECENT_CALL_LOG.length === 0 ? (
                    <BellEmptyRow>최근 14일간 호출이 없어요.</BellEmptyRow>
                  ) : (
                    <BellList>
                      {RECENT_CALL_LOG.map((entry) => {
                        const entryAvatar = findAvatar(entry.avatarId);
                        return (
                          <BellRow key={entry.id}>
                            <BellAvatar>
                              <BellAvatarImg src={entryAvatar.icon} alt={entryAvatar.label} />
                            </BellAvatar>
                            <BellBody>
                              <BellSender>
                                {entry.sender} <BellReason>· {entry.reason}</BellReason>
                              </BellSender>
                              <BellMeta>
                                {entry.room} · {entry.rel}
                              </BellMeta>
                            </BellBody>
                          </BellRow>
                        );
                      })}
                    </BellList>
                  )}
                  <BellFooter
                    type="button"
                    onClick={() => {
                      close();
                      navigate('/teacher/mypage');
                    }}
                  >
                    전체 호출 기록 보기 →
                  </BellFooter>
                </>
              )
            : undefined
        }
        avatarSrc={avatar.icon}
        avatarAlt={avatar.label}
      />
      <Main>
        <TitleRow>
          <PageTitle>토론방을 골라 들어가요</PageTitle>
          <SearchRow>
            <Input
              placeholder="방 제목 또는 논제로 검색"
              value={searchQuery}
              onChange={(event) => setSearchQuery(event.target.value)}
              aria-label="토론방 검색"
            />
            {rooms.length > 0 &&
              filteredRooms.length === 0 &&
              (searchQuery.trim().length > 0 || statusFilter !== 'all') && (
                <SearchNoResultText>검색·필터 조건에 맞는 토론방이 없어요.</SearchNoResultText>
              )}
          </SearchRow>
          <FilterTabs>
            {STATUS_FILTERS.map((filter) => (
              <FilterTab
                key={filter.value}
                type="button"
                $active={statusFilter === filter.value}
                onClick={() => setStatusFilter(filter.value)}
              >
                {filter.label} {statusCounts[filter.value]}
              </FilterTab>
            ))}
          </FilterTabs>
        </TitleRow>

        {roomsError && <NoResultText>{roomsError}</NoResultText>}

        <RoomGrid>
          <CreateRoomCard
            type="button"
            onClick={() =>
              navigate(
                `${isTeacher ? '/teacher/rooms/new' : '/rooms/new'}?groupId=${selectedGroup.id}`,
              )
            }
          >
            <CreateRoomIcon>+</CreateRoomIcon>
            <CreateRoomTitle>새 토론방 만들기</CreateRoomTitle>
            <CreateRoomDesc>
              주제와 규칙을 정해
              <br />
              그룹 친구와 토론해요
            </CreateRoomDesc>
          </CreateRoomCard>
          {paginatedRooms.map((room) => {
            const canEnter = room.status === 'waiting';
            const isCompleted = room.status === 'completed';
            const roomNavigationState = { roomName: room.title, debateTopic: room.topic };
            const rememberRoomMeta = () => {
              window.sessionStorage.setItem(
                `room:${room.id}:meta`,
                JSON.stringify(roomNavigationState),
              );
            };
            const roomActionPath = canEnter
              ? `/rooms/${room.id}/device-check`
              : isCompleted
                ? isTeacher
                  ? `/teacher/rooms/${room.id}/result`
                  : `/rooms/${room.id}/result`
                : `/rooms/${room.id}/lobby`;

            return (
              <RoomCard key={room.id} size="lg" borderColor={ROOM_BORDER_COLOR[room.status]}>
                {isTeacher && (
                  <DeleteRoomBadge
                    type="button"
                    title="토론방 삭제"
                    aria-label="토론방 삭제"
                    onClick={() => setDeleteTarget(room)}
                  >
                    ✕
                  </DeleteRoomBadge>
                )}
                <RoomCardHeader>
                  <StatusBadge status={room.status} tone="solid" />
                </RoomCardHeader>
                <RoomTitle>
                  {room.title}
                  {room.hostUserName && ` (${room.hostUserName})`}
                </RoomTitle>
                <RoomTopic>{room.topic}</RoomTopic>
                <RoomTags>
                  <RoomTag>{room.formatName}</RoomTag>
                  <RoomCountTags>
                    <RoomTag>참여자 {room.participantCount}</RoomTag>
                    <RoomTag>관전자 {room.spectatorCount}</RoomTag>
                  </RoomCountTags>
                </RoomTags>
                {canEnter ? (
                  <Button
                    variant="secondary"
                    fullWidth
                    onClick={() => {
                      rememberRoomMeta();
                      navigate(`/rooms/${room.id}/device-check`, {
                        state: roomNavigationState,
                      });
                    }}
                  >
                    입장하기
                  </Button>
                ) : isCompleted ? (
                  <ViewResultButton
                    variant="primary"
                    fullWidth
                    onClick={() => {
                      rememberRoomMeta();
                      navigate(roomActionPath, {
                        state: roomNavigationState,
                      });
                    }}
                  >
                    결과 보기
                  </ViewResultButton>
                ) : (
                  <Button
                    variant="primary"
                    fullWidth
                    onClick={() => {
                      rememberRoomMeta();
                      navigate(roomActionPath, {
                        state: roomNavigationState,
                      });
                    }}
                  >
                    관전하기
                  </Button>
                )}
              </RoomCard>
            );
          })}
        </RoomGrid>

        {filteredRooms.length > 0 && totalPages > 1 && (
          <Pagination>
            <PageButton
              type="button"
              onClick={() => setCurrentPage((page) => Math.max(1, page - 1))}
              disabled={currentPage === 1}
              aria-label="이전 페이지"
            >
              ‹
            </PageButton>
            {pageNumbers.map((page) => (
              <PageButton
                key={page}
                type="button"
                $active={currentPage === page}
                onClick={() => setCurrentPage(page)}
              >
                {page}
              </PageButton>
            ))}
            <PageButton
              type="button"
              onClick={() => setCurrentPage((page) => Math.min(totalPages, page + 1))}
              disabled={currentPage === totalPages}
              aria-label="다음 페이지"
            >
              ›
            </PageButton>
          </Pagination>
        )}
      </Main>

      <Modal isOpen={!!deleteTarget} onClose={() => setDeleteTarget(null)} maxWidth="360px">
        <div style={{ textAlign: 'center' }}>
          <DeleteModalTitle>이 토론방을 삭제할까요?</DeleteModalTitle>
          {deleteTarget && (
            <DeleteModalDesc>
              <b>{deleteTarget.title}</b>
            </DeleteModalDesc>
          )}
          <DeleteModalDesc>
            삭제하면 이 토론방의 기록이 사라지며
            <br />
            되돌릴 수 없어요.
          </DeleteModalDesc>
          <DeleteModalActions>
            <Button variant="outline" fullWidth onClick={() => setDeleteTarget(null)}>
              돌아가기
            </Button>
            <Button variant="danger" fullWidth onClick={confirmDeleteRoom}>
              삭제하기
            </Button>
          </DeleteModalActions>
        </div>
      </Modal>
    </Page>
  );
}
