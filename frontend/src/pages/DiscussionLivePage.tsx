import { useEffect, useMemo, useState } from 'react';
import { useParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { createHelpRequest } from '../api/helpRequest';
import { Button } from '../components/Button';
import { AVATARS } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import type { AppTheme } from '../styles/theme';

type SpeakerSide = 'pro' | 'con' | 'both';
type SpeakerStatus = 'waiting' | 'speaking' | 'completed';
type DebatePhase = 'waiting' | 'preparing' | 'speaking' | 'ended';

interface SpeakerSidePalette {
  border: string;
  surface: string;
  text: string;
  solid: string;
  solidText: string;
  stageSurface: string;
  stageLabel: string;
  ring: string;
}

interface SpeakerOrderItem {
  id: string;
  userId: string;
  name: string;
  avatarId: string;
  side: SpeakerSide;
  order: number;
  speechLabel: string;
  allocatedSeconds: number;
}

interface SpeakerRow extends SpeakerOrderItem {
  status: SpeakerStatus;
}

interface DebateProgressState {
  phase: DebatePhase;
  currentStepOrder: number | null;
  currentSpeakerUserId: string | null;
  nextSpeakerUserId: string | null;
  remainingSeconds: number;
  personalElapsedSeconds: number;
}

interface DebateRoomParticipantState {
  userId: number;
  userName: string;
  team: SpeakerSide | null;
  ready: boolean;
  slotOrders: number[];
}

interface DebateRoomSpectatorState {
  userId: number;
  userName: string;
}

interface DebateRoomSlotState {
  stepOrder: number;
  side: SpeakerSide;
  roleLabel: string;
  occupantUserId: number | null;
  occupantName: string | null;
}

interface DebateRoomState {
  debateRoomId: number;
  status: 'WAITING' | 'IN_PROGRESS' | 'ENDED';
  currentStageOrder: number | null;
  currentSpeakerIds: number[];
  remainingStageTimeSeconds: number | null;
  stageElapsedSeconds: number | null;
  participants: DebateRoomParticipantState[];
  spectators?: DebateRoomSpectatorState[];
  slots: DebateRoomSlotState[];
}

const MOCK_ROOM_INFO = {
  title: '찬성 입론',
  topic: '입장·주장·근거·연결 논리',
};

const DEFAULT_STAGE_SECONDS_BY_ORDER = new Map([
  [1, 120],
  [2, 120],
  [3, 90],
  [4, 90],
  [5, 60],
  [6, 60],
  [7, 60],
  [8, 60],
]);

const PASS_ENABLE_DELAY_SECONDS = 20;
const PASS_TRANSITION_DELAY_MS = 400;

const MOCK_BACKEND_STATE_SEQUENCE: DebateRoomState[] = [
  {
    debateRoomId: 10,
    status: 'IN_PROGRESS',
    currentStageOrder: 1,
    currentSpeakerIds: [],
    remainingStageTimeSeconds: 10,
    stageElapsedSeconds: 0,
    participants: [
      { userId: 1, userName: '김민준', team: 'pro', ready: true, slotOrders: [1] },
      { userId: 2, userName: '박지호', team: 'con', ready: true, slotOrders: [2] },
      { userId: 3, userName: '이서연', team: 'pro', ready: true, slotOrders: [3] },
      { userId: 4, userName: '정하윤', team: 'con', ready: true, slotOrders: [4] },
      { userId: 5, userName: '서준우', team: 'pro', ready: true, slotOrders: [5] },
      { userId: 6, userName: '나 (최유나)', team: 'con', ready: true, slotOrders: [6] },
      { userId: 7, userName: '강태오', team: 'pro', ready: true, slotOrders: [7] },
      { userId: 8, userName: '문하람', team: 'con', ready: true, slotOrders: [8] },
    ],
    spectators: [],
    slots: [
      {
        stepOrder: 1,
        side: 'pro',
        roleLabel: '찬성 입론',
        occupantUserId: 1,
        occupantName: '김민준',
      },
      {
        stepOrder: 2,
        side: 'con',
        roleLabel: '반대 입론',
        occupantUserId: 2,
        occupantName: '박지호',
      },
      {
        stepOrder: 3,
        side: 'pro',
        roleLabel: '찬성 반론',
        occupantUserId: 3,
        occupantName: '이서연',
      },
      {
        stepOrder: 4,
        side: 'con',
        roleLabel: '반대 반론',
        occupantUserId: 4,
        occupantName: '정하윤',
      },
      {
        stepOrder: 5,
        side: 'pro',
        roleLabel: '찬성 보강',
        occupantUserId: 5,
        occupantName: '서준우',
      },
      {
        stepOrder: 6,
        side: 'con',
        roleLabel: '반대 보강',
        occupantUserId: 6,
        occupantName: '나 (최유나)',
      },
      {
        stepOrder: 7,
        side: 'pro',
        roleLabel: '찬성 최종 발언',
        occupantUserId: 7,
        occupantName: '강태오',
      },
      {
        stepOrder: 8,
        side: 'con',
        roleLabel: '반대 최종 발언',
        occupantUserId: 8,
        occupantName: '문하람',
      },
    ],
  },
  {
    debateRoomId: 10,
    status: 'IN_PROGRESS',
    currentStageOrder: 1,
    currentSpeakerIds: [1],
    remainingStageTimeSeconds: 120,
    stageElapsedSeconds: 0,
    participants: [],
    slots: [],
  },
  {
    debateRoomId: 10,
    status: 'IN_PROGRESS',
    currentStageOrder: 2,
    currentSpeakerIds: [],
    remainingStageTimeSeconds: 10,
    stageElapsedSeconds: 0,
    participants: [],
    slots: [],
  },
  {
    debateRoomId: 10,
    status: 'IN_PROGRESS',
    currentStageOrder: 2,
    currentSpeakerIds: [2],
    remainingStageTimeSeconds: 120,
    stageElapsedSeconds: 0,
    participants: [],
    slots: [],
  },
  {
    debateRoomId: 10,
    status: 'IN_PROGRESS',
    currentStageOrder: 3,
    currentSpeakerIds: [],
    remainingStageTimeSeconds: 10,
    stageElapsedSeconds: 0,
    participants: [],
    slots: [],
  },
  {
    debateRoomId: 10,
    status: 'IN_PROGRESS',
    currentStageOrder: 3,
    currentSpeakerIds: [3],
    remainingStageTimeSeconds: 90,
    stageElapsedSeconds: 0,
    participants: [],
    slots: [],
  },
  {
    debateRoomId: 10,
    status: 'ENDED',
    currentStageOrder: null,
    currentSpeakerIds: [],
    remainingStageTimeSeconds: 0,
    stageElapsedSeconds: 0,
    participants: [],
    slots: [],
  },
];

function getSpeakerSidePalette(side: SpeakerSide, theme: AppTheme): SpeakerSidePalette {
  if (side === 'pro') {
    return {
      border: theme.colors.secondary,
      surface: theme.colors.secondaryLight,
      text: theme.colors.secondaryPressed,
      solid: theme.colors.secondary,
      solidText: theme.colors.white,
      stageSurface: 'rgba(143, 198, 61, 0.16)',
      stageLabel: '#d8f0b4',
      ring: 'rgba(143, 198, 61, 0.42)',
    };
  }

  if (side === 'con') {
    return {
      border: theme.colors.primaryHover,
      surface: theme.colors.primaryLight,
      text: theme.colors.primaryHover,
      solid: theme.colors.primary,
      solidText: theme.colors.white,
      stageSurface: 'rgba(255, 122, 47, 0.13)',
      stageLabel: '#ffd9a8',
      ring: 'rgba(255, 122, 47, 0.42)',
    };
  }

  return {
    border: theme.colors.borderStrong,
    surface: '#f4ecd9',
    text: '#7d6d55',
    solid: theme.colors.borderStrong,
    solidText: theme.colors.white,
    stageSurface: 'rgba(180, 154, 114, 0.18)',
    stageLabel: '#eadcc7',
    ring: 'rgba(180, 154, 114, 0.42)',
  };
}

const Page = styled.div`
  height: 100svh;
  overflow: hidden;
  background: ${({ theme }) => theme.colors.background};
`;

const Main = styled.main`
  width: min(calc(100% - 24px), 1680px);
  height: 100%;
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing.sm} 0;

  @media (max-width: 760px) {
    width: calc(100% - 16px);
  }
`;

const DebateShell = styled.section`
  height: calc(100svh - 16px);
  display: grid;
  grid-template-rows: auto minmax(0, 1fr) auto;
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.xl};
  background: #312b21;
  box-shadow: ${({ theme }) => theme.shadows.lg};
`;

const TopBar = styled.header`
  min-height: 64px;
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.xl};
  border-bottom: 1px solid rgba(255, 255, 255, 0.04);
  background: #3a3328;

  @media (max-width: 760px) {
    align-items: flex-start;
    flex-direction: column;
  }
`;

const PhasePill = styled.div`
  min-width: 250px;
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  color: ${({ theme }) => theme.colors.white};
  background: ${({ theme }) => theme.colors.primary};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const ProgressText = styled.span`
  color: #c9bca6;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  white-space: nowrap;
`;

const StepBars = styled.div`
  display: grid;
  grid-template-columns: repeat(4, 86px);
  gap: ${({ theme }) => theme.spacing.xs};

  @media (max-width: 760px) {
    width: 100%;
    grid-template-columns: repeat(4, minmax(42px, 1fr));
  }
`;

const StepBar = styled.span<{ $active: boolean; $filled: boolean }>`
  height: 8px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ $active, $filled, theme }) => {
    if ($active) return theme.colors.accent;
    if ($filled) return theme.colors.secondary;
    return '#524738';
  }};
`;

const Body = styled.div`
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 274px;
  gap: ${({ theme }) => theme.spacing.lg};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.xl};
  overflow: hidden;

  @media (max-width: 960px) {
    grid-template-columns: 1fr;
    overflow: auto;
  }
`;

const MainColumn = styled.div`
  width: min(100%, calc((100svh - 360px) * 16 / 9), 980px);
  min-width: 0;
  min-height: 0;
  justify-self: center;
  display: grid;
  grid-template-rows: minmax(0, 1fr) auto;
  gap: ${({ theme }) => theme.spacing.md};
`;

const SpeakerStage = styled.section<{ $side: SpeakerSide }>`
  position: relative;
  aspect-ratio: 16 / 9;
  width: 100%;
  max-height: 100%;
  justify-self: center;
  display: grid;
  place-items: center;
  overflow: hidden;
  border: 4px solid ${({ $side, theme }) => getSpeakerSidePalette($side, theme).border};
  border-radius: ${({ theme }) => theme.radii.xl};
  background:
    radial-gradient(circle at 50% 42%, rgba(255, 255, 255, 0.08), rgba(0, 0, 0, 0.08)), #433b2f;
`;

const SpeakerBadge = styled.div<{ $side: SpeakerSide }>`
  position: absolute;
  top: ${({ theme }) => theme.spacing.lg};
  left: ${({ theme }) => theme.spacing.lg};
  min-height: 36px;
  display: inline-flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xs};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.md};
  color: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).solidText};
  background: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).solid};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const MainAvatar = styled.img`
  width: 98px;
  height: 98px;
  object-fit: contain;
`;

const SpeechTimer = styled.div`
  position: absolute;
  left: ${({ theme }) => theme.spacing.lg};
  bottom: ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  color: ${({ theme }) => theme.colors.white};
  background: rgba(15, 13, 10, 0.86);
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const AccentTime = styled.strong`
  color: ${({ theme }) => theme.colors.accent};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const ParticipantGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: ${({ theme }) => theme.spacing.md};

  @media (max-width: 760px) {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
`;

const ParticipantTile = styled.div<{ $muted: boolean }>`
  position: relative;
  aspect-ratio: 16 / 9;
  min-height: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: ${({ theme }) => theme.radii.lg};
  background: #29241c;
  opacity: ${({ $muted }) => ($muted ? 0.68 : 1)};
`;

const TileOrder = styled.span`
  position: absolute;
  top: ${({ theme }) => theme.spacing.xs};
  left: ${({ theme }) => theme.spacing.xs};
  min-width: 20px;
  height: 20px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: ${({ theme }) => theme.radii.sm};
  color: #c9bca6;
  background: rgba(0, 0, 0, 0.42);
  font-size: 11px;
`;

const TileAvatar = styled.img`
  width: 48px;
  height: 48px;
  object-fit: contain;
`;

const TileName = styled.span`
  position: absolute;
  left: ${({ theme }) => theme.spacing.sm};
  bottom: ${({ theme }) => theme.spacing.sm};
  max-width: calc(100% - 72px);
  overflow: hidden;
  color: #c9bca6;
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const TileMedia = styled.span`
  position: absolute;
  right: ${({ theme }) => theme.spacing.sm};
  bottom: ${({ theme }) => theme.spacing.sm};
  color: #b1a58f;
  font-size: 11px;
`;

const RightPanel = styled.aside`
  display: flex;
  min-width: 0;
  min-height: 0;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
`;

const TeamTimeCard = styled.div`
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.lg};
  background: #fffbf3;
  text-align: center;
`;

const TeamTimeLabel = styled.div`
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const TeamTimeValue = styled.div`
  margin-top: ${({ theme }) => theme.spacing.xs};
  color: ${({ theme }) => theme.colors.primaryPressed};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: 40px;
  line-height: 1;
`;

const TeamTimeTrack = styled.div`
  height: 8px;
  margin-top: ${({ theme }) => theme.spacing.md};
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
`;

const TeamTimeFill = styled.div<{ $percent: number }>`
  width: ${({ $percent }) => $percent}%;
  height: 100%;
  border-radius: inherit;
  background: ${({ theme }) => theme.colors.primary};
`;

const OrderCard = styled.div`
  min-height: 0;
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.lg};
  background: #fffbf3;
`;

const OrderTitle = styled.h2`
  margin: 0 0 ${({ theme }) => theme.spacing.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  font-weight: ${({ theme }) => theme.fontWeights.regular};
`;

const OrderList = styled.ol`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.xs};
  max-height: calc(100svh - 380px);
  margin: 0;
  overflow: hidden;
  padding: 0;
  list-style: none;
`;

const OrderRow = styled.li<{ $side: SpeakerSide; $status: SpeakerStatus }>`
  display: grid;
  grid-template-columns: 22px 20px minmax(0, 1fr) auto auto;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xs};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.sm};
  background: ${({ theme }) => theme.colors.backwhite};

  ${({ $side, $status, theme }) =>
    $status === 'speaking' &&
    css`
      border: 2px solid ${getSpeakerSidePalette($side, theme).border};
      background: ${getSpeakerSidePalette($side, theme).surface};
    `}

  ${({ $status }) =>
    $status === 'completed' &&
    css`
      opacity: 0.64;
    `}
`;

const OrderNo = styled.span<{ $status: SpeakerStatus }>`
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: ${({ theme }) => theme.radii.sm};
  color: ${({ $status, theme }) =>
    $status === 'speaking' ? theme.colors.white : theme.colors.textMuted};
  background: ${({ $status, theme }) =>
    $status === 'speaking' ? theme.colors.secondary : theme.colors.surfaceMuted};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: 11px;
`;

const OrderAvatar = styled.img`
  width: 18px;
  height: 18px;
  object-fit: contain;
`;

const OrderName = styled.span<{ $completed: boolean }>`
  overflow: hidden;
  color: ${({ $completed, theme }) => ($completed ? theme.colors.textSubtle : theme.colors.text)};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const SideTag = styled.span<{ $side: SpeakerSide }>`
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 2px 6px;
  color: ${({ $side, theme }) =>
    $side === 'pro' ? theme.colors.secondaryPressed : theme.colors.accentHover};
  background: ${({ $side, theme }) =>
    $side === 'pro' ? theme.colors.secondaryLight : theme.colors.accentLight};
  font-size: 10px;
  white-space: nowrap;
`;

const StatusText = styled.span<{ $status: SpeakerStatus }>`
  color: ${({ $status, theme }) =>
    $status === 'speaking' ? theme.colors.secondaryPressed : theme.colors.borderStrong};
  font-size: 10px;
  white-space: nowrap;
`;

const HelpButton = styled(Button)`
  justify-content: flex-start;
  background: #fff1e8;
  color: ${({ theme }) => theme.colors.primaryPressed};
`;

const HelpNotice = styled.span<{ $error: boolean }>`
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.secondaryLight)};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const FooterBar = styled.footer`
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.md};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.xl};
  background: #29241c;

  @media (max-width: 760px) {
    align-items: stretch;
    flex-direction: column;
  }
`;

const NextSpeakerChip = styled.div`
  min-height: 42px;
  display: inline-flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.lg};
  color: #d8c9b2;
  background: #5a5041;
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const PassButton = styled(Button)`
  min-width: 286px;

  &:disabled {
    background: #685d4a;
    color: #afa38e;
    box-shadow: none;
  }
`;

interface MockDebateRoomStateController {
  roomState: DebateRoomState;
  passToNextSpeaker: () => void;
}

function findNextSpeakingStateIndex(currentIndex: number) {
  const nextSpeakingIndex = MOCK_BACKEND_STATE_SEQUENCE.findIndex(
    (state, index) => index > currentIndex && state.currentSpeakerIds.length > 0,
  );

  if (nextSpeakingIndex >= 0) {
    return nextSpeakingIndex;
  }

  const endedIndex = MOCK_BACKEND_STATE_SEQUENCE.findIndex(
    (state, index) => index > currentIndex && state.status === 'ENDED',
  );

  return endedIndex >= 0 ? endedIndex : currentIndex;
}

function useMockDebateRoomState(): MockDebateRoomStateController {
  const [sequenceIndex, setSequenceIndex] = useState(0);
  const [remainingSeconds, setRemainingSeconds] = useState(
    MOCK_BACKEND_STATE_SEQUENCE[0].remainingStageTimeSeconds ?? 0,
  );
  const currentState = MOCK_BACKEND_STATE_SEQUENCE[sequenceIndex];
  const baseState = MOCK_BACKEND_STATE_SEQUENCE[0];

  useEffect(() => {
    const timerId = window.setInterval(() => {
      setRemainingSeconds((previous) => {
        if (previous > 1) {
          return previous - 1;
        }

        setSequenceIndex((currentIndex) => {
          const nextIndex = Math.min(currentIndex + 1, MOCK_BACKEND_STATE_SEQUENCE.length - 1);
          setRemainingSeconds(
            MOCK_BACKEND_STATE_SEQUENCE[nextIndex].remainingStageTimeSeconds ?? 0,
          );
          return nextIndex;
        });
        return 0;
      });
    }, 1000);

    return () => window.clearInterval(timerId);
  }, []);

  const passToNextSpeaker = () => {
    setSequenceIndex((currentIndex) => {
      const nextIndex = findNextSpeakingStateIndex(currentIndex);
      setRemainingSeconds(MOCK_BACKEND_STATE_SEQUENCE[nextIndex].remainingStageTimeSeconds ?? 0);
      return nextIndex;
    });
  };

  const stateWithStableRoomData = {
    ...baseState,
    ...currentState,
    participants:
      currentState.participants.length > 0 ? currentState.participants : baseState.participants,
    spectators: currentState.spectators ?? baseState.spectators,
    slots: currentState.slots.length > 0 ? currentState.slots : baseState.slots,
  };

  return {
    roomState: {
      ...stateWithStableRoomData,
      remainingStageTimeSeconds: remainingSeconds,
      stageElapsedSeconds:
        currentState.currentSpeakerIds.length > 0
          ? (currentState.remainingStageTimeSeconds ?? 0) - remainingSeconds
          : 0,
    },
    passToNextSpeaker,
  };
}

function toSpeakerUserKey(userId: string) {
  if (!userId) return null;
  return userId.startsWith('u') ? userId : (toUserKey(userId) ?? null);
}

function createTransitionDelay() {
  return new Promise<void>((resolve) => {
    window.setTimeout(resolve, PASS_TRANSITION_DELAY_MS);
  });
}

function getAvatarSrc(avatarId: string) {
  return AVATARS.find((avatar) => avatar.id === avatarId)?.icon ?? AVATARS[0].icon;
}

function getSideLabel(side: SpeakerSide) {
  if (side === 'pro') return '찬성';
  if (side === 'con') return '반대';
  return '공통';
}

function formatClock(totalSeconds: number) {
  const safeSeconds = Math.max(0, Math.ceil(totalSeconds));
  const minutes = Math.floor(safeSeconds / 60);
  const seconds = safeSeconds % 60;

  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`;
}

function toUserKey(userId: number | string | null) {
  if (!userId) return undefined;
  return `u${userId}`;
}

function getStageSeconds(stepOrder: number) {
  return DEFAULT_STAGE_SECONDS_BY_ORDER.get(stepOrder) ?? 60;
}

function getAvatarId(userId: number | null) {
  const avatarIds = ['fox', 'rabbit', 'cat', 'panda', 'tiger', 'dog', 'wolf', 'hamster'];
  if (!userId) return avatarIds[0];
  return avatarIds[(userId - 1) % avatarIds.length];
}

function getSpeakerOrderItems(state: DebateRoomState): SpeakerOrderItem[] {
  return [...state.slots]
    .sort((left, right) => left.stepOrder - right.stepOrder)
    .map((slot) => ({
      id: `slot-${slot.stepOrder}`,
      userId: toUserKey(slot.occupantUserId) ?? `slot-${slot.stepOrder}`,
      name: slot.occupantName ?? '미배정',
      avatarId: getAvatarId(slot.occupantUserId),
      side: slot.side,
      order: slot.stepOrder,
      speechLabel: slot.roleLabel,
      allocatedSeconds: getStageSeconds(slot.stepOrder),
    }));
}

function toDebateProgressState(state: DebateRoomState): DebateProgressState {
  const phase =
    state.status === 'ENDED'
      ? 'ended'
      : state.status !== 'IN_PROGRESS'
        ? 'waiting'
        : state.currentSpeakerIds.length > 0
          ? 'speaking'
          : 'preparing';
  const currentSpeakerId = state.currentSpeakerIds[0] ?? null;
  const currentStageOrder = state.currentStageOrder;
  const nextSlot =
    currentStageOrder === null
      ? state.slots[0]
      : state.slots.find((slot) => slot.stepOrder >= currentStageOrder);

  return {
    phase,
    currentStepOrder: currentStageOrder,
    currentSpeakerUserId: toUserKey(currentSpeakerId) ?? null,
    nextSpeakerUserId: toUserKey(nextSlot?.occupantUserId ?? null) ?? null,
    remainingSeconds: state.remainingStageTimeSeconds ?? 0,
    personalElapsedSeconds: state.stageElapsedSeconds ?? 0,
  };
}

function getSpeakerByUserId(speakers: SpeakerOrderItem[], userId: string | null) {
  if (!userId) return undefined;
  return speakers.find((speaker) => speaker.userId === userId);
}

function getCurrentSpeaker(progress: DebateProgressState, speakers: SpeakerOrderItem[]) {
  return (
    getSpeakerByUserId(speakers, progress.currentSpeakerUserId) ??
    getSpeakerByUserId(speakers, progress.nextSpeakerUserId) ??
    speakers[0]
  );
}

function getSpeakerRows(progress: DebateProgressState, speakers: SpeakerOrderItem[]): SpeakerRow[] {
  return [...speakers]
    .sort((left, right) => left.order - right.order)
    .map((item) => {
      const completed =
        progress.phase === 'ended' ||
        (progress.currentStepOrder !== null && item.order < progress.currentStepOrder) ||
        (progress.currentStepOrder === null &&
          progress.nextSpeakerUserId !== null &&
          item.order < (getSpeakerByUserId(speakers, progress.nextSpeakerUserId)?.order ?? 0));
      const speaking = progress.currentSpeakerUserId === item.userId;

      return {
        ...item,
        status: speaking ? 'speaking' : completed ? 'completed' : 'waiting',
      };
    });
}

function getStatusLabel(status: SpeakerStatus) {
  if (status === 'speaking') return '발언 중';
  if (status === 'completed') return '완료';
  return '대기';
}

function getParticipantTeam(state: DebateRoomState, userId: string) {
  const numericUserId = Number(userId.replace(/^u/, ''));
  return (
    state.participants.find((participant) => participant.userId === numericUserId)?.team ?? 'pro'
  );
}

function getTeamTotalSeconds(speakers: SpeakerOrderItem[], side: SpeakerSide) {
  return speakers
    .filter((speaker) => speaker.side === side)
    .reduce((total, speaker) => total + speaker.allocatedSeconds, 0);
}

function getTeamRemainingSeconds(
  speakers: SpeakerOrderItem[],
  progress: DebateProgressState,
  side: SpeakerSide,
) {
  const completedSeconds = speakers
    .filter((speaker) => speaker.side === side && speaker.order < (progress.currentStepOrder ?? 0))
    .reduce((total, speaker) => total + speaker.allocatedSeconds, 0);
  const currentSpeaker = getSpeakerByUserId(speakers, progress.currentSpeakerUserId);
  const elapsedSeconds = currentSpeaker?.side === side ? progress.personalElapsedSeconds : 0;

  return getTeamTotalSeconds(speakers, side) - completedSeconds - elapsedSeconds;
}

export function DiscussionLivePage() {
  const { roomId } = useParams<{ roomId: string }>();
  const { user } = useCurrentUser();
  const [isRequestingHelp, setIsRequestingHelp] = useState(false);
  const [isPassingSpeaker, setIsPassingSpeaker] = useState(false);
  const [helpNotice, setHelpNotice] = useState('');
  const [helpError, setHelpError] = useState(false);

  const { roomState, passToNextSpeaker } = useMockDebateRoomState();
  const speakers = useMemo(() => getSpeakerOrderItems(roomState), [roomState]);
  const progress = useMemo(() => toDebateProgressState(roomState), [roomState]);
  const currentSpeaker = getCurrentSpeaker(progress, speakers);
  const nextSpeaker = getSpeakerByUserId(speakers, progress.nextSpeakerUserId);
  const speakerRows = useMemo(() => getSpeakerRows(progress, speakers), [progress, speakers]);
  const currentUserKey = toSpeakerUserKey(user.id);
  const isMyTurn = progress.currentSpeakerUserId === currentUserKey;
  const canPass =
    isMyTurn &&
    progress.phase === 'speaking' &&
    progress.personalElapsedSeconds >= PASS_ENABLE_DELAY_SECONDS &&
    !isPassingSpeaker &&
    nextSpeaker !== undefined;
  const completedCount = speakerRows.filter((speaker) => speaker.status === 'completed').length;
  const stageSide = progress.phase === 'ended' ? 'both' : currentSpeaker.side;
  const displayTiles =
    progress.phase === 'ended'
      ? speakers
      : speakers.filter((speaker) => speaker.userId !== currentSpeaker.userId);
  const myTeam = getParticipantTeam(roomState, currentUserKey ?? user.id);
  const activeTeamRemaining = getTeamRemainingSeconds(speakers, progress, myTeam);
  const activeTeamTotal = getTeamTotalSeconds(speakers, myTeam);
  const teamTimePercent =
    activeTeamTotal > 0
      ? Math.max(0, Math.min(100, (activeTeamRemaining / activeTeamTotal) * 100))
      : 0;
  const phaseIndex = Math.max(1, Math.ceil((currentSpeaker.order || 1) / 2));

  const requestTeacherHelp = async () => {
    const debateRoomId = Number(roomId);
    if (!Number.isSafeInteger(debateRoomId) || debateRoomId <= 0 || isRequestingHelp) return;

    setIsRequestingHelp(true);
    setHelpNotice('');
    setHelpError(false);
    try {
      await createHelpRequest(debateRoomId, {
        reason: '교사 호출',
        etcText: '토론 진행 중 도움이 필요해요.',
      });
      setHelpNotice('선생님께 도움을 요청했어요.');
    } catch (error) {
      setHelpError(true);
      setHelpNotice(error instanceof Error ? error.message : '호출 요청을 보내지 못했어요.');
    } finally {
      setIsRequestingHelp(false);
    }
  };

  const passSpeakerTurn = async () => {
    if (!canPass) return;

    setIsPassingSpeaker(true);
    try {
      await createTransitionDelay();
      passToNextSpeaker();
    } finally {
      setIsPassingSpeaker(false);
    }
  };

  return (
    <Page>
      <Main>
        <DebateShell>
          <TopBar>
            <PhasePill>
              {MOCK_ROOM_INFO.title} ({MOCK_ROOM_INFO.topic})
            </PhasePill>
            <ProgressText>{phaseIndex} / 4 단계</ProgressText>
            <ProgressText>{roomId ?? 'mock-room'}</ProgressText>
            <StepBars aria-hidden="true">
              {[1, 2, 3, 4].map((step) => (
                <StepBar key={step} $active={step === phaseIndex} $filled={step < phaseIndex} />
              ))}
            </StepBars>
          </TopBar>

          <Body>
            <MainColumn>
              <SpeakerStage $side={stageSide}>
                <SpeakerBadge $side={stageSide}>
                  {isMyTurn ? '내 발언 차례' : `${currentSpeaker.name} 발언 중`}
                </SpeakerBadge>
                <MainAvatar src={getAvatarSrc(currentSpeaker.avatarId)} alt="" />
                <SpeechTimer>
                  {progress.phase === 'preparing' ? '준비 시간 ' : '남은 발언 시간 '}
                  <AccentTime>{formatClock(progress.remainingSeconds)}</AccentTime>
                  {progress.phase === 'speaking' && (
                    <> · 경과 {formatClock(progress.personalElapsedSeconds)}</>
                  )}
                </SpeechTimer>
              </SpeakerStage>

              <ParticipantGrid>
                {displayTiles.map((speaker) => {
                  const muted = speaker.userId !== progress.currentSpeakerUserId;

                  return (
                    <ParticipantTile key={speaker.id} $muted={muted}>
                      <TileOrder>{speaker.order}</TileOrder>
                      <TileAvatar src={getAvatarSrc(speaker.avatarId)} alt="" />
                      <TileName>{speaker.name}</TileName>
                      <TileMedia>카메라 {muted ? '음소거' : '마이크'}</TileMedia>
                    </ParticipantTile>
                  );
                })}
              </ParticipantGrid>
            </MainColumn>

            <RightPanel>
              <TeamTimeCard>
                <TeamTimeLabel>우리 팀 남은 시간</TeamTimeLabel>
                <TeamTimeValue>{formatClock(activeTeamRemaining)}</TeamTimeValue>
                <TeamTimeTrack>
                  <TeamTimeFill $percent={teamTimePercent} />
                </TeamTimeTrack>
              </TeamTimeCard>

              <OrderCard>
                <OrderTitle>
                  참여자 {speakerRows.length}명 · 발언 순서대로 · {completedCount}명 완료
                </OrderTitle>
                <OrderList>
                  {speakerRows.map((speaker) => {
                    const completed = speaker.status === 'completed';

                    return (
                      <OrderRow key={speaker.id} $side={speaker.side} $status={speaker.status}>
                        <OrderNo $status={speaker.status}>{speaker.order}</OrderNo>
                        <OrderAvatar src={getAvatarSrc(speaker.avatarId)} alt="" />
                        <OrderName $completed={completed}>{speaker.name}</OrderName>
                        <SideTag $side={speaker.side}>{getSideLabel(speaker.side)}</SideTag>
                        <StatusText $status={speaker.status}>
                          {speaker.status === 'waiting'
                            ? formatClock(speaker.allocatedSeconds)
                            : getStatusLabel(speaker.status)}
                        </StatusText>
                      </OrderRow>
                    );
                  })}
                </OrderList>
              </OrderCard>

              {user.role === 'student' && (
                <>
                  <HelpButton
                    variant="outline"
                    disabled={isRequestingHelp}
                    onClick={() => void requestTeacherHelp()}
                  >
                    {isRequestingHelp ? '호출 중...' : '긴급하면 선생님 호출'}
                  </HelpButton>
                  {helpNotice && <HelpNotice $error={helpError}>{helpNotice}</HelpNotice>}
                </>
              )}
            </RightPanel>
          </Body>

          <FooterBar>
            <NextSpeakerChip>
              다음 발언자 ·{' '}
              {nextSpeaker ? `${getSideLabel(nextSpeaker.side)} ${nextSpeaker.name}` : '없음'}
            </NextSpeakerChip>
            <PassButton
              variant="primary"
              size="lg"
              disabled={!canPass}
              onClick={() => void passSpeakerTurn()}
            >
              {progress.phase === 'preparing'
                ? '준비시간 (스킵할 수 없어요)'
                : isPassingSpeaker
                  ? '발언자 전환 중...'
                  : canPass
                    ? '발언권 넘기기'
                    : `발언권 넘기기 (${PASS_ENABLE_DELAY_SECONDS}초 후 활성화)`}
            </PassButton>
          </FooterBar>
        </DebateShell>
      </Main>
    </Page>
  );
}
