import { useEffect, useMemo, useRef, useState, type RefObject } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { createHelpRequest } from '../api/helpRequest';
import {
  advanceWaitingRoom,
  leaveWaitingRoom,
  pauseWaitingRoom,
  resumeWaitingRoom,
  setParticipantMedia,
  type WaitingRoomState,
} from '../api/waitingRoom';
import { ApiError } from '../api/client';
import { Button } from '../components/Button';
import { AVATARS } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { useDebateRoomRuntime } from '../hooks/useDebateRoomRuntime';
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
  currentSpeakerUserIds: string[];
  nextSpeakerUserId: string | null;
  remainingSeconds: number;
  personalElapsedSeconds: number;
}

type DebateRoomState = WaitingRoomState;

const PASS_ENABLE_DELAY_SECONDS = 20;
const PASS_TRANSITION_DELAY_MS = 400;

/** 공통 발언 분할 화면에서 왼쪽에 찬성, 오른쪽에 반대가 오도록 하는 정렬 순서. */
const STAGE_SIDE_ORDER: Record<SpeakerSide, number> = { pro: 0, both: 1, con: 2 };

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
  grid-template-rows: auto auto minmax(0, 1fr) auto;
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.xl};
  background: #312b21;
  box-shadow: ${({ theme }) => theme.shadows.lg};
`;

const StatusStack = styled.div`
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.xs};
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

const LeaveRoomButton = styled.button`
  margin-left: auto;
  flex-shrink: 0;
  border: 1px solid rgba(255, 255, 255, 0.16);
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.md};
  background: rgba(255, 255, 255, 0.06);
  color: #e8e0d0;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover:not(:disabled) {
    background: rgba(255, 255, 255, 0.14);
  }

  &:disabled {
    cursor: not-allowed;
    opacity: ${({ theme }) => theme.opacity.disabled};
  }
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

const SpeakerStage = styled.section<{ $side: SpeakerSide; $split: boolean }>`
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

  ${({ $split }) =>
    $split &&
    css`
      border-color: transparent;
      background: none;
    `}

  > video {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
  }
`;

const StageSplit = styled.div<{ $count: number }>`
  position: absolute;
  inset: 0;
  display: grid;
  grid-template-columns: repeat(
    ${({ $count }) => Math.min(Math.max($count, 1), 2)},
    minmax(0, 1fr)
  );
  gap: ${({ theme }) => theme.spacing.md};
`;

const StageCell = styled.div<{ $side: SpeakerSide }>`
  position: relative;
  min-width: 0;
  min-height: 0;
  display: grid;
  place-items: center;
  overflow: hidden;
  border: 4px solid ${({ $side, theme }) => getSpeakerSidePalette($side, theme).border};
  border-radius: ${({ theme }) => theme.radii.xl};
  background:
    radial-gradient(circle at 50% 42%, rgba(255, 255, 255, 0.08), rgba(0, 0, 0, 0.08)), #433b2f;

  video {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
  }
`;

const StageCellName = styled.span<{ $side: SpeakerSide }>`
  position: absolute;
  left: ${({ theme }) => theme.spacing.sm};
  bottom: ${({ theme }) => theme.spacing.sm};
  z-index: 1;
  max-width: calc(100% - 24px);
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 3px 8px;
  color: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).solidText};
  background: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).solid};
  font-size: 11px;
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const SpeakerBadge = styled.div<{ $side: SpeakerSide }>`
  position: absolute;
  top: ${({ theme }) => theme.spacing.lg};
  left: ${({ theme }) => theme.spacing.lg};
  z-index: 1;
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
  z-index: 1;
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

const ParticipantTile = styled.div`
  position: relative;
  aspect-ratio: 16 / 9;
  min-height: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.lg};
  background: #29241c;

  video {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    object-fit: cover;
  }
`;

const TileOrder = styled.span`
  position: absolute;
  top: ${({ theme }) => theme.spacing.xs};
  left: ${({ theme }) => theme.spacing.xs};
  z-index: 1;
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
  z-index: 1;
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
  z-index: 1;
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 2px 6px;
  color: #e7dcc8;
  background: rgba(0, 0, 0, 0.42);
  font-size: 11px;
`;

const TileMuteButton = styled(Button)`
  position: absolute;
  right: ${({ theme }) => theme.spacing.sm};
  bottom: ${({ theme }) => theme.spacing.sm};
  z-index: 2;
  padding: 4px 8px;
  font-size: 10px;
  white-space: nowrap;
`;

const RightPanel = styled.aside`
  display: flex;
  min-width: 0;
  min-height: 0;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
  overflow: hidden;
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
  display: flex;
  min-width: 0;
  min-height: 0;
  flex: 1 1 0;
  flex-direction: column;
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
  min-height: 0;
  flex: 1 1 auto;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.xs};
  margin: 0;
  overflow-y: auto;
  padding: 0 ${({ theme }) => theme.spacing.xs} 0 0;
  list-style: none;

  &::-webkit-scrollbar {
    width: 8px;
  }

  &::-webkit-scrollbar-track {
    border-radius: ${({ theme }) => theme.radii.full};
    background: ${({ theme }) => theme.colors.surface};
  }

  &::-webkit-scrollbar-thumb {
    border: 2px solid ${({ theme }) => theme.colors.surface};
    border-radius: ${({ theme }) => theme.radii.full};
    background: ${({ theme }) => theme.colors.borderStrong};
  }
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

const PauseBanner = styled.div`
  min-height: 40px;
  display: flex;
  align-items: center;
  box-sizing: border-box;
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  color: #4d3b19;
  background: #f6d978;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const PausedStageLabel = styled.div`
  position: absolute;
  left: 50%;
  bottom: 50%;
  z-index: 1;
  transform: translate(-50%, 50%);
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  color: ${({ theme }) => theme.colors.white};
  background: rgba(15, 13, 10, 0.72);
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  white-space: nowrap;
`;

const TeacherControlCard = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.md};
  background: #fffbf3;
`;

const ControlTitle = styled.h2`
  margin: 0;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const ControlActions = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.xs};

  button {
    flex: 1;
  }
`;

const ControlDescription = styled.p`
  margin: 0;
  color: ${({ theme }) => theme.colors.textSubtle};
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

function toUserKey(userId: string | null) {
  if (!userId) return undefined;
  return `u${userId}`;
}

function liveKitIdentityToUserKey(identity: string) {
  const match = /^user-(\d+)$/.exec(identity);
  return match ? toUserKey(match[1]) : identity;
}

function getStageSeconds(state: DebateRoomState, stepOrder: number) {
  return Math.max(
    0,
    ...state.slots.filter((slot) => slot.stepOrder === stepOrder).map((slot) => slot.speechSeconds),
  );
}

function getAvatarId(userId: string | null) {
  const avatarIds = ['fox', 'rabbit', 'cat', 'panda', 'tiger', 'dog', 'wolf', 'hamster'];
  if (!userId) return avatarIds[0];
  const idSuffix = Number(userId.slice(-6));
  const remainder = (Number.isSafeInteger(idSuffix) ? idSuffix : 1) % avatarIds.length;
  return avatarIds[(remainder - 1 + avatarIds.length) % avatarIds.length];
}

function getSpeakerOrderItems(state: DebateRoomState): SpeakerOrderItem[] {
  return [...state.slots]
    .sort((left, right) => left.stepOrder - right.stepOrder)
    .map((slot) => ({
      id: `slot-${slot.stepOrder}-${slot.side}`,
      userId: toUserKey(slot.occupantUserId) ?? `slot-${slot.stepOrder}-${slot.side}`,
      name: slot.occupantName ?? '미배정',
      avatarId: getAvatarId(slot.occupantUserId),
      side: slot.side === 'con' ? 'con' : 'pro',
      order: slot.stepOrder,
      speechLabel: slot.roleLabel,
      allocatedSeconds: slot.speechSeconds,
    }));
}

function toDebateProgressState(state: DebateRoomState): DebateProgressState {
  const phase =
    state.status === 'FINISHED'
      ? 'ended'
      : state.status === 'WAITING'
        ? 'waiting'
        : state.status === 'PREPARING'
          ? 'preparing'
          : state.currentSpeakerIds.length > 0
            ? 'speaking'
            : 'preparing';
  const currentSpeakerUserIds = state.currentSpeakerIds
    .map((userId) => toUserKey(userId))
    .filter((userId): userId is string => !!userId);
  const currentStageOrder = state.currentStageOrder;
  const nextSlot =
    currentStageOrder === null
      ? state.slots[0]
      : state.slots.find((slot) => slot.stepOrder > currentStageOrder);

  return {
    phase,
    currentStepOrder: currentStageOrder,
    currentSpeakerUserId: currentSpeakerUserIds[0] ?? null,
    currentSpeakerUserIds,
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
    speakers.find(
      (speaker) =>
        speaker.order === progress.currentStepOrder &&
        progress.currentSpeakerUserIds.includes(speaker.userId),
    ) ??
    getNextSpeaker(progress, speakers) ??
    speakers[0]
  );
}

function getNextSpeaker(progress: DebateProgressState, speakers: SpeakerOrderItem[]) {
  if (!progress.nextSpeakerUserId) return undefined;
  return speakers.find(
    (speaker) =>
      speaker.userId === progress.nextSpeakerUserId &&
      (progress.currentStepOrder === null || speaker.order > progress.currentStepOrder),
  );
}

function getUniqueSpeakersByUserId(speakers: SpeakerOrderItem[]) {
  return [...new Map(speakers.map((speaker) => [speaker.userId, speaker])).values()];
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
      const speaking =
        item.order === progress.currentStepOrder &&
        progress.currentSpeakerUserIds.includes(item.userId);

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

function getParticipantTeam(state: DebateRoomState, userId: string): SpeakerSide {
  const currentUserId = userId.replace(/^u/, '');
  return state.participants.find((participant) => participant.userId === currentUserId)?.team ===
    'con'
    ? 'con'
    : 'pro';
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
  const sideIsSpeaking = speakers.some(
    (speaker) => speaker.side === side && progress.currentSpeakerUserIds.includes(speaker.userId),
  );
  const elapsedSeconds = sideIsSpeaking ? progress.personalElapsedSeconds : 0;

  return getTeamTotalSeconds(speakers, side) - completedSeconds - elapsedSeconds;
}

const EMPTY_ROOM_STATE: DebateRoomState = {
  debateRoomId: 0,
  status: 'WAITING',
  paused: false,
  stateVersion: -1,
  hostUserId: '',
  teacherUserId: null,
  participantCount: 0,
  canStart: false,
  currentStageOrder: null,
  currentSpeakerIds: [],
  remainingStageTimeSeconds: 0,
  stageElapsedSeconds: 0,
  stageEndsAt: null,
  teamTotalTimeSeconds: {},
  remainingTeamTimeSeconds: {},
  participants: [],
  spectators: [],
  slots: [],
};

const EMPTY_SPEAKER: SpeakerOrderItem = {
  id: 'empty-speaker',
  userId: '',
  name: '발언자 대기 중',
  avatarId: 'fox',
  side: 'both',
  order: 1,
  speechLabel: '',
  allocatedSeconds: 0,
};

function AttachedTrack({
  track,
}: {
  track: import('livekit-client').LocalTrack | import('livekit-client').RemoteTrack;
}) {
  const elementRef = useRef<HTMLMediaElement>(null);

  useEffect(() => {
    const element = elementRef.current;
    if (!element) return;
    track.attach(element);
    return () => {
      track.detach(element);
    };
  }, [track]);

  if (track.kind === 'video') {
    return (
      <video
        ref={elementRef as unknown as RefObject<HTMLVideoElement>}
        autoPlay
        playsInline
        muted
      />
    );
  }
  return <audio ref={elementRef as unknown as RefObject<HTMLAudioElement>} autoPlay />;
}

export function DiscussionLivePage() {
  const { roomId } = useParams<{ roomId: string }>();
  const navigate = useNavigate();
  const { user } = useCurrentUser();
  const [isRequestingHelp, setIsRequestingHelp] = useState(false);
  const [helpNotice, setHelpNotice] = useState('');
  const [helpError, setHelpError] = useState(false);
  const [advanceNotice, setAdvanceNotice] = useState('');
  const [isAdvancing, setIsAdvancing] = useState(false);
  const [controlPending, setControlPending] = useState('');
  const [controlNotice, setControlNotice] = useState('');
  const [isLeavingRoom, setIsLeavingRoom] = useState(false);
  const [leaveError, setLeaveError] = useState('');

  const {
    debateRoomId,
    currentUserId,
    isParticipant,
    state: liveRoomState,
    error: stateError,
    connected: stateConnected,
    applyState,
    liveKit,
  } = useDebateRoomRuntime();

  const snapshotRoomState = liveRoomState ?? EMPTY_ROOM_STATE;
  const [clockNow, setClockNow] = useState(() => Date.now());
  useEffect(() => {
    if (!snapshotRoomState.stageEndsAt) return;
    const timerId = window.setInterval(() => setClockNow(Date.now()), 1000);
    return () => window.clearInterval(timerId);
  }, [snapshotRoomState.stageEndsAt]);
  const roomState = useMemo(() => {
    if (!snapshotRoomState.stageEndsAt) return snapshotRoomState;
    const stageEndsAt = Date.parse(snapshotRoomState.stageEndsAt);
    const remainingStageTimeSeconds = Math.max(0, Math.ceil((stageEndsAt - clockNow) / 1000));
    const stageSeconds = snapshotRoomState.currentStageOrder
      ? getStageSeconds(snapshotRoomState, snapshotRoomState.currentStageOrder)
      : 0;
    const snapshotStageRemaining = snapshotRoomState.remainingStageTimeSeconds ?? 0;
    const elapsedSinceSnapshot = Math.max(0, snapshotStageRemaining - remainingStageTimeSeconds);
    const activeStageSides = new Set(
      snapshotRoomState.slots
        .filter((slot) => slot.stepOrder === snapshotRoomState.currentStageOrder)
        .map((slot) => slot.side),
    );
    const remainingTeamTimeSeconds = {
      ...snapshotRoomState.remainingTeamTimeSeconds,
    };
    if (snapshotRoomState.status === 'IN_PROGRESS' && elapsedSinceSnapshot > 0) {
      activeStageSides.forEach((side) => {
        const snapshotTeamRemaining = remainingTeamTimeSeconds[side];
        if (snapshotTeamRemaining !== undefined) {
          remainingTeamTimeSeconds[side] = Math.max(
            0,
            snapshotTeamRemaining - elapsedSinceSnapshot,
          );
        }
      });
    }
    return {
      ...snapshotRoomState,
      remainingStageTimeSeconds,
      remainingTeamTimeSeconds,
      stageElapsedSeconds:
        snapshotRoomState.status === 'IN_PROGRESS'
          ? Math.max(0, stageSeconds - remainingStageTimeSeconds)
          : 0,
    };
  }, [clockNow, snapshotRoomState]);
  const speakers = useMemo(() => getSpeakerOrderItems(roomState), [roomState]);
  const progress = useMemo(() => toDebateProgressState(roomState), [roomState]);
  const currentSpeaker = getCurrentSpeaker(progress, speakers) ?? EMPTY_SPEAKER;
  const nextSpeaker = getNextSpeaker(progress, speakers);
  const speakerRows = useMemo(() => getSpeakerRows(progress, speakers), [progress, speakers]);
  const currentUserKey = toUserKey(currentUserId);
  const isMyTurn = !!currentUserKey && progress.currentSpeakerUserIds.includes(currentUserKey);
  const hasNextStage =
    progress.currentStepOrder !== null &&
    speakers.some((speaker) => speaker.order > (progress.currentStepOrder ?? 0));
  // 마지막 발언자는 다음 발언자가 없어도 넘기기 버튼으로 토론을 끝낼 수 있다(서버가 FINISHED 전환).
  const canPass =
    roomState.status === 'IN_PROGRESS' &&
    !roomState.paused &&
    roomState.currentSpeakerIds.length === 1 &&
    roomState.currentSpeakerIds[0] === currentUserId &&
    progress.personalElapsedSeconds >= PASS_ENABLE_DELAY_SECONDS &&
    !isAdvancing;
  const completedCount = speakerRows.filter((speaker) => speaker.status === 'completed').length;
  const activeSpeakers = useMemo(
    () =>
      getUniqueSpeakersByUserId(
        speakers.filter(
          (speaker) =>
            speaker.order === progress.currentStepOrder &&
            progress.currentSpeakerUserIds.includes(speaker.userId),
        ),
      ).sort((left, right) => STAGE_SIDE_ORDER[left.side] - STAGE_SIDE_ORDER[right.side]),
    [progress.currentStepOrder, progress.currentSpeakerUserIds, speakers],
  );
  const stageSide =
    progress.phase === 'ended' || activeSpeakers.length > 1 ? 'both' : currentSpeaker.side;
  const stageUserIds = new Set(
    (activeSpeakers.length > 0 ? activeSpeakers : [currentSpeaker]).map(
      (speaker) => speaker.userId,
    ),
  );
  const displayTiles = getUniqueSpeakersByUserId(
    progress.phase === 'ended'
      ? speakers
      : speakers.filter((speaker) => !stageUserIds.has(speaker.userId)),
  );
  const myTeam = getParticipantTeam(roomState, user.id);
  const activeTeamRemaining =
    roomState.remainingTeamTimeSeconds?.[myTeam] ??
    getTeamRemainingSeconds(speakers, progress, myTeam);
  const activeTeamTotal =
    roomState.teamTotalTimeSeconds?.[myTeam] ?? getTeamTotalSeconds(speakers, myTeam);
  const teamTimePercent =
    activeTeamTotal > 0
      ? Math.max(0, Math.min(100, (activeTeamRemaining / activeTeamTotal) * 100))
      : 0;
  const stageOrders = [...new Set(speakers.map((speaker) => speaker.order))];
  const phaseCount = Math.max(1, stageOrders.length);
  const currentStageIndex =
    progress.currentStepOrder === null
      ? 0
      : Math.max(0, stageOrders.indexOf(progress.currentStepOrder));
  const phaseIndex = progress.phase === 'ended' ? phaseCount : currentStageIndex + 1;
  const renderedStageOrders = stageOrders.length > 0 ? stageOrders : [0];
  const passActionLabel = hasNextStage ? '발언권 넘기기' : '토론 끝내기';
  const passButtonLabel =
    progress.phase === 'preparing'
      ? '준비시간 (스킵할 수 없어요)'
      : isAdvancing
        ? hasNextStage
          ? '발언자 전환 중...'
          : '토론 종료 중...'
        : canPass
          ? passActionLabel
          : progress.phase === 'ended'
            ? '토론이 종료됐어요'
            : roomState.currentSpeakerIds.length > 1
              ? '동시 발언 단계는 자동 전환돼요'
              : !isMyTurn
                ? '현재 발언자만 넘길 수 있어요'
                : `${passActionLabel} (${PASS_ENABLE_DELAY_SECONDS}초 후 활성화)`;
  const localVideoTrack = liveKit.localTracks.find((track) => track.kind === 'video');
  const remoteVideoTracks = useMemo(
    () =>
      new Map(
        liveKit.remoteTracks
          .filter((entry) => entry.kind === 'video')
          .map((entry) => [liveKitIdentityToUserKey(entry.identity), entry.track]),
      ),
    [liveKit.remoteTracks],
  );
  const currentSpeakerVideoTrack =
    currentSpeaker.userId === currentUserKey
      ? localVideoTrack
      : remoteVideoTracks.get(currentSpeaker.userId);
  const currentSpeakerParticipant = roomState.participants.find(
    (participant) => participant.userId === currentSpeaker.userId.replace(/^u/, ''),
  );
  const currentSpeakerMicEnabled =
    currentSpeakerParticipant?.audioEnabled ??
    (progress.phase === 'speaking' &&
      progress.currentSpeakerUserIds.includes(currentSpeaker.userId));
  const currentSpeakerVideoEnabled = currentSpeakerParticipant?.videoEnabled ?? true;
  const teacherUserKey = toUserKey(roomState.teacherUserId);
  const teacherVideoTrack =
    teacherUserKey === currentUserKey
      ? localVideoTrack
      : teacherUserKey
        ? remoteVideoTracks.get(teacherUserKey)
        : undefined;
  const remoteAudioTracks = liveKit.remoteTracks.filter((entry) => entry.kind === 'audio');
  const isTeacher = user.role === 'teacher';
  const isActiveDebate = roomState.status === 'PREPARING' || roomState.status === 'IN_PROGRESS';

  useEffect(() => {
    if (liveRoomState?.status !== 'FINISHED') return;
    if (user.role === 'teacher') {
      navigate(`/teacher/rooms/${roomId}/result?spectator=1`);
      return;
    }
    navigate(`/rooms/${roomId}/result${isParticipant ? '' : '?spectator=1'}`);
  }, [isParticipant, liveRoomState?.status, navigate, roomId, user.role]);

  const leaveRoom = async () => {
    if (isLeavingRoom) return;

    setIsLeavingRoom(true);
    setLeaveError('');
    try {
      await leaveWaitingRoom(debateRoomId);
      navigate('/');
    } catch (error) {
      setLeaveError(error instanceof Error ? error.message : '토론방을 나가지 못했어요.');
      setIsLeavingRoom(false);
    }
  };

  const passTurn = async () => {
    if (!canPass || isAdvancing) return;
    setIsAdvancing(true);
    setAdvanceNotice('');
    try {
      await createTransitionDelay();
      applyState(await advanceWaitingRoom(debateRoomId));
    } catch (error) {
      const code = error instanceof ApiError ? error.code : '';
      setAdvanceNotice(
        code === 'DEBATE_EARLY_ADVANCE_NOT_ALLOWED'
          ? '아직 발언을 넘길 수 없는 단계입니다.'
          : code === 'DEBATE_MEDIA_CONTROL_FAILED'
            ? '미디어 전환에 실패해 현재 상태를 유지했습니다. 잠시 후 다시 시도해 주세요.'
            : error instanceof Error
              ? error.message
              : '발언권을 넘기지 못했습니다.',
      );
    } finally {
      setIsAdvancing(false);
    }
  };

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

  const toggleDebatePause = async () => {
    if (!isTeacher || !isActiveDebate || controlPending) return;
    setControlPending('pause');
    setControlNotice('');
    try {
      const nextState = roomState.paused
        ? await resumeWaitingRoom(debateRoomId)
        : await pauseWaitingRoom(debateRoomId);
      applyState(nextState);
    } catch (error) {
      setControlNotice(error instanceof Error ? error.message : '토론 제어에 실패했어요.');
    } finally {
      setControlPending('');
    }
  };

  const toggleParticipantMedia = async (userId: string, mediaType: 'audio', enabled: boolean) => {
    if (!isTeacher || !isActiveDebate || controlPending) return;
    const pendingKey = `${userId}:${mediaType}`;
    setControlPending(pendingKey);
    setControlNotice('');
    try {
      applyState(await setParticipantMedia(debateRoomId, userId, mediaType, enabled));
    } catch (error) {
      setControlNotice(error instanceof Error ? error.message : '미디어 제어에 실패했어요.');
    } finally {
      setControlPending('');
    }
  };

  return (
    <Page>
      <Main>
        <DebateShell>
          <TopBar>
            <PhasePill>토론방 #{roomId}</PhasePill>
            <ProgressText>
              {phaseIndex} / {phaseCount} 단계
            </ProgressText>
            <ProgressText>{stateConnected ? '실시간 연결됨' : '실시간 연결 중'}</ProgressText>
            <ProgressText>
              {liveKit.status === 'connected' ? '미디어 연결됨' : '미디어 연결 중'}
            </ProgressText>
            <StepBars aria-hidden="true">
              {renderedStageOrders.map((stageOrder, index) => (
                <StepBar
                  key={stageOrder}
                  $active={progress.phase !== 'ended' && index + 1 === phaseIndex}
                  $filled={progress.phase === 'ended' || index + 1 < phaseIndex}
                />
              ))}
            </StepBars>
            {!isParticipant && (
              <LeaveRoomButton
                type="button"
                disabled={isLeavingRoom}
                onClick={() => void leaveRoom()}
              >
                토론방 나가기
              </LeaveRoomButton>
            )}
          </TopBar>

          <StatusStack>
            {(stateError || liveKit.error || advanceNotice || leaveError) && (
              <HelpNotice $error>
                {stateError || liveKit.error || advanceNotice || leaveError}
                {liveKit.status === 'error' && (
                  <Button variant="outline" size="sm" onClick={liveKit.retry}>
                    미디어 재연결
                  </Button>
                )}
              </HelpNotice>
            )}

            {roomState.paused && <PauseBanner>선생님이 토론을 일시정지했어요.</PauseBanner>}
          </StatusStack>

          <Body>
            <MainColumn>
              <SpeakerStage
                $side={roomState.paused ? 'both' : stageSide}
                $split={!roomState.paused && activeSpeakers.length > 1}
              >
                <SpeakerBadge $side={roomState.paused ? 'both' : stageSide}>
                  {roomState.paused
                    ? '선생님 안내 중'
                    : activeSpeakers.length > 1
                      ? isMyTurn
                        ? '공통 발언 · 내 차례'
                        : '공통 발언 중'
                      : isMyTurn
                        ? '내 발언 차례'
                        : `${currentSpeaker.name} 발언 중`}
                </SpeakerBadge>
                {roomState.paused ? (
                  <>
                    {teacherVideoTrack ? (
                      <AttachedTrack track={teacherVideoTrack} />
                    ) : (
                      <MainAvatar src={getAvatarSrc(getAvatarId(roomState.teacherUserId))} alt="" />
                    )}
                    <PausedStageLabel>토론 일시정지</PausedStageLabel>
                  </>
                ) : activeSpeakers.length > 1 ? (
                  <StageSplit $count={activeSpeakers.length}>
                    {activeSpeakers.map((speaker) => {
                      const videoTrack =
                        speaker.userId === currentUserKey
                          ? localVideoTrack
                          : remoteVideoTracks.get(speaker.userId);
                      const participant = roomState.participants.find(
                        (item) => item.userId === speaker.userId.replace(/^u/, ''),
                      );

                      return (
                        <StageCell key={speaker.userId} $side={speaker.side}>
                          {videoTrack &&
                          (roomState.participants.find(
                            (participant) =>
                              participant.userId === speaker.userId.replace(/^u/, ''),
                          )?.videoEnabled ??
                            true) ? (
                            <AttachedTrack track={videoTrack} />
                          ) : (
                            <MainAvatar src={getAvatarSrc(speaker.avatarId)} alt="" />
                          )}
                          <StageCellName $side={speaker.side}>
                            {getSideLabel(speaker.side)} · {speaker.name}
                          </StageCellName>
                          {isTeacher && participant && (
                            <TileMuteButton
                              size="sm"
                              variant={participant.audioEnabled ? 'danger' : 'outline'}
                              disabled={!isActiveDebate || !!controlPending}
                              onClick={() =>
                                void toggleParticipantMedia(
                                  participant.userId,
                                  'audio',
                                  !participant.audioEnabled,
                                )
                              }
                            >
                              {participant.audioEnabled ? '마이크 끄기' : '마이크 켜기'}
                            </TileMuteButton>
                          )}
                        </StageCell>
                      );
                    })}
                  </StageSplit>
                ) : currentSpeakerVideoTrack && currentSpeakerVideoEnabled ? (
                  <AttachedTrack track={currentSpeakerVideoTrack} />
                ) : (
                  <MainAvatar src={getAvatarSrc(currentSpeaker.avatarId)} alt="" />
                )}
                {!roomState.paused && isTeacher && currentSpeakerParticipant && (
                  <TileMuteButton
                    size="sm"
                    variant={currentSpeakerMicEnabled ? 'danger' : 'outline'}
                    disabled={!isActiveDebate || !!controlPending}
                    onClick={() =>
                      void toggleParticipantMedia(
                        currentSpeakerParticipant.userId,
                        'audio',
                        !currentSpeakerParticipant.audioEnabled,
                      )
                    }
                  >
                    {currentSpeakerMicEnabled ? '마이크 끄기' : '마이크 켜기'}
                  </TileMuteButton>
                )}
                <SpeechTimer>
                  {roomState.paused
                    ? '일시정지 · 남은 발언 시간 '
                    : progress.phase === 'preparing'
                      ? '준비 시간 '
                      : '남은 발언 시간 '}
                  <AccentTime>{formatClock(progress.remainingSeconds)}</AccentTime>
                  {!roomState.paused && progress.phase === 'speaking' && (
                    <> · 경과 {formatClock(progress.personalElapsedSeconds)}</>
                  )}
                </SpeechTimer>
              </SpeakerStage>

              <ParticipantGrid>
                {displayTiles.map((speaker) => {
                  const participant = roomState.participants.find(
                    (item) => item.userId === speaker.userId.replace(/^u/, ''),
                  );
                  const micOn =
                    participant?.audioEnabled ??
                    (progress.phase === 'speaking' &&
                      progress.currentSpeakerUserIds.includes(speaker.userId));
                  const videoTrack =
                    speaker.userId === currentUserKey
                      ? localVideoTrack
                      : remoteVideoTracks.get(speaker.userId);
                  const videoEnabled = participant?.videoEnabled ?? true;

                  return (
                    <ParticipantTile key={speaker.id}>
                      <TileOrder>{speaker.order}</TileOrder>
                      {videoTrack && videoEnabled ? (
                        <AttachedTrack track={videoTrack} />
                      ) : (
                        <TileAvatar src={getAvatarSrc(speaker.avatarId)} alt="" />
                      )}
                      <TileName>{speaker.name}</TileName>
                      {!isTeacher && (
                        <TileMedia>{micOn ? '🎤 마이크 켜짐' : '🔇 마이크 꺼짐'}</TileMedia>
                      )}
                      {isTeacher && participant && (
                        <TileMuteButton
                          size="sm"
                          variant={participant.audioEnabled ? 'danger' : 'outline'}
                          disabled={!isActiveDebate || !!controlPending}
                          onClick={() =>
                            void toggleParticipantMedia(
                              participant.userId,
                              'audio',
                              !participant.audioEnabled,
                            )
                          }
                        >
                          {participant.audioEnabled ? '마이크 끄기' : '마이크 켜기'}
                        </TileMuteButton>
                      )}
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
                  발언 순서 {speakerRows.length}개 · {completedCount}개 완료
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

              {isTeacher && (
                <TeacherControlCard>
                  <ControlTitle>선생님 제어</ControlTitle>
                  <ControlActions>
                    <Button
                      size="sm"
                      variant={roomState.paused ? 'primary' : 'secondary'}
                      disabled={!isActiveDebate || !!controlPending}
                      onClick={() => void toggleDebatePause()}
                    >
                      {controlPending === 'pause'
                        ? '처리 중...'
                        : roomState.paused
                          ? '토론 재개'
                          : '토론 일시정지'}
                    </Button>
                  </ControlActions>
                  <ControlDescription>
                    각 참가자의 화면에서 마이크를 제어할 수 있어요.
                  </ControlDescription>
                  {controlNotice && <HelpNotice $error>{controlNotice}</HelpNotice>}
                </TeacherControlCard>
              )}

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

          <div aria-hidden="true" style={{ display: 'none' }}>
            {remoteAudioTracks.map((entry) => (
              <AttachedTrack key={entry.id} track={entry.track} />
            ))}
          </div>

          <FooterBar>
            <NextSpeakerChip>
              다음 발언자 ·{' '}
              {nextSpeaker
                ? `${getSideLabel(nextSpeaker.side)} ${nextSpeaker.name}`
                : '없음 (마지막 발언이에요)'}
            </NextSpeakerChip>
            <PassButton
              variant="primary"
              size="lg"
              disabled={!canPass || isAdvancing}
              onClick={() => void passTurn()}
            >
              {passButtonLabel}
            </PassButton>
          </FooterBar>
        </DebateShell>
      </Main>
    </Page>
  );
}
