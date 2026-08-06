import { useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { useLocation, useNavigate, useParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import {
  leaveWaitingRoom,
  releaseWaitingRoomRole,
  resetWaitingRoomRoles,
  selectWaitingRoomRole,
  spectateWaitingRoom,
  startWaitingRoom,
  toggleWaitingRoomSpectator,
} from '../api/waitingRoom';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Modal } from '../components/Modal';
import { Card } from '../components/Card';
import { StatusBadge } from '../components/StatusBadge';
import { AVATARS, findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { useDebateRoomRuntime } from '../hooks/useDebateRoomRuntime';

type TeamSide = 'pro' | 'con';
type LobbyMode = 'participant' | 'spectator';

interface LobbyParticipant {
  id: string;
  name: string;
  avatarId: string;
  status: 'ready' | 'waiting';
}

interface DebateRoleSlot {
  id: string;
  side: TeamSide;
  order: number;
  title: string;
  description: string;
  seconds: number;
  assignedUserId?: string;
}

const MAX_CHAT_LENGTH = 120;

const Page = styled.div`
  min-height: 100svh;
  background: ${({ theme }) => theme.colors.background};
  padding-bottom: 84px;
`;

const RoomHeader = styled.section`
  border-bottom: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.backwhite};
`;

const RoomHeaderInner = styled.div`
  width: calc(100% - 48px);
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing.lg} 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.lg};

  @media (max-width: 760px) {
    align-items: flex-start;
    flex-direction: column;
  }
`;

const RoomTitleGroup = styled.div`
  min-width: 0;
`;

const RoomTitle = styled.h1`
  margin: 0 0 ${({ theme }) => theme.spacing.xs};
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const RoomMeta = styled.p`
  margin: 0;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const HeaderChips = styled.div`
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const Chip = styled.span<{ $tone?: 'green' | 'orange' }>`
  display: inline-flex;
  align-items: center;
  min-height: 34px;
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.md};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  background: ${({ theme }) => theme.colors.surface};

  ${({ $tone, theme }) =>
    $tone === 'green' &&
    css`
      color: ${theme.colors.secondaryPressed};
      background: ${theme.colors.secondaryLight};
    `}

  ${({ $tone, theme }) =>
    $tone === 'orange' &&
    css`
      color: ${theme.colors.accentHover};
      background: ${theme.colors.primaryLight};
    `}
`;

const AbortedModalTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const AbortedModalDescription = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const LeaveRoomButton = styled.button`
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 34px;
  border: none;
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.lg};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.md};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ theme }) => theme.colors.white};
  background: ${({ theme }) => theme.colors.borderStrong};
  box-shadow: 0 3px 0 ${({ theme }) => theme.colors.textMuted};
  cursor: pointer;
  transition:
    background ${({ theme }) => theme.transitions.fast},
    box-shadow ${({ theme }) => theme.transitions.fast},
    transform ${({ theme }) => theme.transitions.fast},
    opacity ${({ theme }) => theme.transitions.fast};

  &:hover:not(:disabled) {
    background: ${({ theme }) => theme.colors.textMuted};
  }

  &:active:not(:disabled) {
    transform: translateY(2px);
    box-shadow: none;
  }

  &:disabled {
    cursor: not-allowed;
    opacity: ${({ theme }) => theme.opacity.disabled};
    box-shadow: none;
  }
`;

const Main = styled.main`
  width: calc(100% - 48px);
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing.xl} 0;
  height: calc(100svh - 254px);
  min-height: 520px;
  display: grid;
  grid-template-columns: 230px minmax(720px, 1fr) 340px;
  gap: ${({ theme }) => theme.spacing.lg};
  align-items: stretch;
  overflow: hidden;

  @media (max-width: 1040px) {
    grid-template-columns: 220px minmax(0, 1fr);
  }

  @media (max-width: 760px) {
    height: auto;
    min-height: 0;
    grid-template-columns: 1fr;
    overflow: visible;
  }
`;

const SideStack = styled.aside`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
  min-height: 0;
`;

const Panel = styled(Card)`
  background: #fffbf3;
`;

const PeoplePanel = styled(Panel)`
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
`;

const PanelTitleRow = styled.div`
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const PanelTitle = styled.h2`
  margin: 0;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const CountText = styled.span`
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const PanelHint = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.sm};
  color: ${({ theme }) => theme.colors.accentHover};
  font-size: 11px;
  line-height: ${({ theme }) => theme.lineHeights.tight};
`;

const PersonList = styled.div`
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
  overflow-y: auto;
  overflow-y: overlay;
  margin-right: -8px;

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

const PersonRow = styled.div<{ $current?: boolean }>`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  min-width: 0;
  border: 1.5px solid
    ${({ $current, theme }) => {
      if (!$current) {
        return theme.colors.borderMuted;
      }

      return theme.colors.accent;
    }};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm};
  background: ${({ $current, theme }) => {
    if (!$current) {
      return theme.colors.backwhite;
    }

    return theme.colors.accentLight;
  }};
`;

const PersonAvatar = styled.img`
  width: 30px;
  height: 30px;
  flex: none;
  border-radius: ${({ theme }) => theme.radii.full};
  object-fit: cover;
`;

const PersonName = styled.span`
  flex: 1;
  min-width: 0;
  overflow: hidden;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const HostTag = styled.span`
  flex: none;
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 3px 7px;
  color: ${({ theme }) => theme.colors.accentHover};
  background: ${({ theme }) => theme.colors.backwhite};
  font-size: 11px;
  white-space: nowrap;
`;

const ReadyMark = styled.span<{ $tone: 'neutral' | 'ready' | 'pro' | 'con' }>`
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 3px 7px;
  color: ${({ $tone, theme }) => {
    if ($tone === 'pro' || $tone === 'ready') {
      return theme.colors.secondaryPressed;
    }
    if ($tone === 'con') {
      return theme.colors.primaryPressed;
    }
    return theme.colors.textMuted;
  }};
  background: ${({ $tone, theme }) => {
    if ($tone === 'pro' || $tone === 'ready') {
      return theme.colors.secondaryLight;
    }
    if ($tone === 'con') {
      return theme.colors.primaryLight;
    }
    return theme.colors.surfaceMuted;
  }};
  font-size: 11px;
  white-space: nowrap;
`;

const EmptyState = styled.div`
  border: 1px dashed ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.md};
  color: ${({ theme }) => theme.colors.textMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  line-height: ${({ theme }) => theme.lineHeights.base};
  text-align: center;
`;

const PanelActions = styled.div`
  display: inline-flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const LobbyActionButton = styled(Button)<{ $disabledShadow: 'primary' | 'secondary' }>`
  &:disabled {
    opacity: 0.72;
    box-shadow: 0 3px 0
      ${({ $disabledShadow, theme }) =>
        $disabledShadow === 'primary'
          ? theme.colors.primaryPressed
          : theme.colors.secondaryPressed};
  }
`;

const SpectatorButton = styled(LobbyActionButton)`
  flex: none;
  min-width: 82px;
`;

const RoleArea = styled.section`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
  min-width: 0;
  min-height: 0;
  border: 1px solid ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.xl};
  background: rgba(255, 251, 243, 0.72);
  padding: ${({ theme }) => theme.spacing.md};
  overflow: hidden;
`;

const TeamHeaderGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: ${({ theme }) => theme.spacing.md};

  @media (max-width: 760px) {
    grid-template-columns: 1fr;
  }
`;

const TeamHeading = styled.div<{ $side: TeamSide; $disabled: boolean }>`
  border: 1px solid
    ${({ $side, theme }) => ($side === 'pro' ? theme.colors.secondary : theme.colors.accent)};
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.md};
  background: ${({ $side, theme }) =>
    $side === 'pro' ? theme.colors.secondaryLight : theme.colors.accentLight};
  color: ${({ $side, theme }) =>
    $side === 'pro' ? theme.colors.secondaryPressed : theme.colors.accentHover};
  text-align: center;
  opacity: ${({ $disabled }) => ($disabled ? 0.45 : 1)};
`;

const TeamTitle = styled.h2`
  margin: 0 0 ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.xl};
`;

const TeamHint = styled.p`
  margin: 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const RoleRows = styled.div`
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
  overflow-y: auto;
  overflow-y: overlay;
  margin-right: -10px;

  &::-webkit-scrollbar {
    width: 10px;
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

  @media (max-width: 760px) {
    max-height: 540px;
  }
`;

const RolePair = styled.div`
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: ${({ theme }) => theme.spacing.md};

  @media (max-width: 760px) {
    grid-template-columns: 1fr;
  }
`;

const RoleButton = styled.button<{
  $side: TeamSide;
  $selected: boolean;
  $occupied: boolean;
  $highlighted: boolean;
}>`
  min-height: 78px;
  display: grid;
  grid-template-columns: 34px 38px minmax(0, 1fr);
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  border-radius: ${({ theme }) => theme.radii.lg};
  border: 2px solid ${({ theme }) => theme.colors.borderMuted};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.text};
  text-align: left;
  cursor: pointer;
  transition:
    background ${({ theme }) => theme.transitions.fast},
    border-color ${({ theme }) => theme.transitions.fast},
    box-shadow ${({ theme }) => theme.transitions.fast},
    opacity ${({ theme }) => theme.transitions.fast};

  &:hover:not(:disabled) {
    box-shadow: ${({ theme }) => theme.shadows.sm};
  }

  &:disabled {
    cursor: not-allowed;
    opacity: ${({ $occupied, theme }) => ($occupied ? 1 : theme.opacity.disabled)};
  }

  ${({ $side, $selected, theme }) =>
    $selected &&
    css`
      border-color: ${$side === 'pro' ? theme.colors.secondary : theme.colors.primary};
      background: ${$side === 'pro' ? theme.colors.secondaryLight : theme.colors.dangerLight};
      box-shadow: ${theme.shadows.sm};
    `}

  ${({ $side, $occupied, theme }) =>
    $occupied &&
    css`
      border-color: ${$side === 'pro' ? theme.colors.secondary : theme.colors.accent};
      background: ${theme.colors.backwhite};
    `}

  ${({ $highlighted, theme }) =>
    $highlighted &&
    css`
      border-color: ${theme.colors.danger};
      box-shadow: 0 0 0 1px ${theme.colors.danger};
    `}
`;

const RoleSlotPlaceholder = styled.div`
  min-height: 78px;
  border: 2px dashed ${({ theme }) => theme.colors.borderMuted};
  border-radius: ${({ theme }) => theme.radii.lg};
  opacity: 0.45;

  @media (max-width: 760px) {
    display: none;
  }
`;

const OrderBadge = styled.span<{ $side: TeamSide; $selected: boolean }>`
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: ${({ theme }) => theme.radii.md};
  color: ${({ $selected, theme }) => ($selected ? theme.colors.white : theme.colors.textMuted)};
  background: ${({ $side, $selected, theme }) => {
    if ($selected) {
      return $side === 'pro' ? theme.colors.secondary : theme.colors.primary;
    }
    return theme.colors.surfaceMuted;
  }};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const RoleContent = styled.div`
  min-width: 0;
`;

const RoleAvatarSlot = styled.div`
  display: flex;
  align-items: center;
  justify-content: center;
  width: 38px;
  height: 38px;
  flex: none;
`;

const RoleAvatar = styled.img`
  width: 38px;
  height: 38px;
  flex: none;
  border-radius: ${({ theme }) => theme.radii.full};
  object-fit: cover;
  background: ${({ theme }) => theme.colors.surfaceMuted};
`;

const AssigneeLine = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xs};
  min-width: 0;
`;

const AssigneeName = styled.div`
  flex: 1;
  min-width: 0;
  overflow: hidden;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const RoleName = styled.div`
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const RoleDescription = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.xs};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  line-height: ${({ theme }) => theme.lineHeights.tight};
`;

const RoleFooter = styled.div`
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xs};
`;

const MiniBadge = styled.span<{ $selected?: boolean }>`
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 4px 8px;
  color: ${({ $selected, theme }) =>
    $selected ? theme.colors.secondaryPressed : theme.colors.textMuted};
  background: ${({ $selected, theme }) =>
    $selected ? theme.colors.secondaryLight : theme.colors.surfaceMuted};
  font-size: 11px;
`;

const ChatPanel = styled(Panel)`
  min-height: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid ${({ theme }) => theme.colors.border};
  box-shadow: none;

  @media (max-width: 1040px) {
    grid-column: 1 / -1;
  }
`;

const ChatList = styled.div`
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
  overflow-y: auto;
  overflow-y: overlay;
  margin-right: -8px;
  padding-right: ${({ theme }) => theme.spacing.xs};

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

const ChatBubble = styled.div<{ $mine: boolean; $masked: boolean }>`
  align-self: ${({ $mine }) => ($mine ? 'flex-end' : 'flex-start')};
  width: fit-content;
  max-width: min(100%, 260px);
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  border: ${({ $masked, theme }) => ($masked ? `1px solid ${theme.colors.accent}` : 'none')};
  background: ${({ $mine, theme }) => ($mine ? theme.colors.secondaryLight : theme.colors.backwhite)};
  text-align: left;
`;

const ChatWho = styled.div`
  display: flex;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: 11px;
  text-align: left;
`;

const ChatText = styled.div`
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
  overflow-wrap: anywhere;
`;

const ChatMeta = styled.span`
  flex: none;
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const ChatForm = styled.form`
  display: flex;
  align-items: stretch;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-top: ${({ theme }) => theme.spacing.md};
`;

const ChatInput = styled.input`
  flex: 1;
  min-width: 0;
  border: 1px solid ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: 0 ${({ theme }) => theme.spacing.md};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.text};
  font-family: ${({ theme }) => theme.fonts.body};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  outline: none;

  &::placeholder {
    color: ${({ theme }) => theme.colors.textSubtle};
  }

  &:focus {
    border-color: ${({ theme }) => theme.colors.primary};
    box-shadow: none;
  }
`;

const ChatNotice = styled.p<{ $error?: boolean }>`
  min-height: 18px;
  margin: ${({ theme }) => theme.spacing.xs} 0 0;
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.textSubtle)};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  line-height: ${({ theme }) => theme.lineHeights.tight};
`;

const CountdownBackdrop = styled.div`
  position: fixed;
  inset: 0;
  z-index: ${({ theme }) => theme.zIndex.modal};
  display: grid;
  place-items: center;
  padding: ${({ theme }) => theme.spacing.xl};
  background: rgba(15, 13, 10, 0.62);
`;

const CountdownDialog = styled.div`
  width: min(100%, 440px);
  border: 2px solid ${({ theme }) => theme.colors.accent};
  border-radius: ${({ theme }) => theme.radii.xl};
  padding: ${({ theme }) => theme.spacing['2xl']};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: 0 24px 64px rgba(15, 13, 10, 0.34);
  text-align: center;
`;

const CountdownLabel = styled.div`
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const CountdownNumber = styled.div`
  margin: ${({ theme }) => theme.spacing.md} 0;
  color: ${({ theme }) => theme.colors.primaryPressed};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: clamp(72px, 15vw, 132px);
  line-height: 0.9;
`;

const CountdownHint = styled.p`
  margin: 0;
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const FooterBar = styled.section`
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: ${({ theme }) => theme.zIndex.sticky};
  min-height: 84px;
  border-top: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.backwhite};
`;

const FooterInner = styled.div`
  width: calc(100% - 48px);
  margin: 0 auto;
  min-height: 83px;
  padding: ${({ theme }) => theme.spacing.md} 0;
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};

  @media (max-width: 760px) {
    align-items: stretch;
    flex-direction: column;
  }
`;

const FooterLeftActions = styled.div`
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};

  @media (max-width: 760px) {
    flex-wrap: wrap;
  }
`;

const FooterStatus = styled.div`
  flex: 1;
  min-width: 0;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const ActionGroup = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};

  @media (max-width: 760px) {
    flex-direction: column;
  }
`;

function getAvatarSrc(avatarId: string) {
  return AVATARS.find((avatar) => avatar.id === avatarId)?.icon ?? AVATARS[0].icon;
}

function formatSeconds(seconds: number) {
  const minutes = Math.floor(seconds / 60);
  const rest = seconds % 60;
  return rest === 0 ? `${minutes}분` : `${minutes}분 ${rest}초`;
}

function formatChatTime(date: Date) {
  return new Intl.DateTimeFormat('ko-KR', {
    hour: '2-digit',
    minute: '2-digit',
  }).format(date);
}

function sideLabel(side: TeamSide) {
  return side === 'pro' ? '찬성팀' : '반대팀';
}

function roleSlotId(side: TeamSide, stepOrder: number) {
  return `${side}:${stepOrder}`;
}

export function DiscussionLobbyPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { roomId = '' } = useParams<{ roomId: string }>();
  const { user } = useCurrentUser();
  const routeState = location.state as {
    roomName?: string | null;
    debateTopic?: string | null;
  } | null;
  const storedRoomMeta = useMemo(() => {
    const raw = window.sessionStorage.getItem(`room:${roomId}:meta`);
    if (!raw) {
      return null;
    }

    try {
      return JSON.parse(raw) as { roomName?: string | null; debateTopic?: string | null };
    } catch {
      return null;
    }
  }, [roomId]);
  const {
    debateRoomId,
    currentUserId,
    state: waitingState,
    error: stateError,
    connected: stateConnected,
    applyState,
    abortedNotice,
    liveKit: lobbyLiveKit,
    chatMessages,
    chatError,
    sendChatMessage,
  } = useDebateRoomRuntime();
  const [waitingError, setWaitingError] = useState('');
  const [isWaitingActionPending, setIsWaitingActionPending] = useState(false);
  const [highlightedRoleIds, setHighlightedRoleIds] = useState<string[]>([]);
  const [lobbyMode, setLobbyMode] = useState<LobbyMode>('participant');
  const [selectedRoleIds, setSelectedRoleIds] = useState<string[]>([]);
  const [releasedRoleIds, setReleasedRoleIds] = useState<string[]>([]);
  const [chatText, setChatText] = useState('');
  const [chatNotice, setChatNotice] = useState('');
  const [chatNoticeError, setChatNoticeError] = useState(false);
  const [countdownNow, setCountdownNow] = useState(() => Date.now());
  const chatListRef = useRef<HTMLDivElement>(null);
  const abortedHandledRef = useRef(false);
  const [isAbortedModalOpen, setIsAbortedModalOpen] = useState(false);
  const apiParticipants = useMemo<LobbyParticipant[]>(
    () =>
      (waitingState?.participants ?? []).map((participant) => ({
        id: participant.userId,
        name: participant.userName,
        avatarId: findAvatarByProfileImageId(participant.profileImageId).id,
        status: participant.ready ? 'ready' : 'waiting',
      })),
    [waitingState],
  );
  const apiSpectators = useMemo<LobbyParticipant[]>(
    () =>
      (waitingState?.spectators ?? []).map((spectator) => ({
        id: spectator.userId,
        name: spectator.userName,
        avatarId: findAvatarByProfileImageId(spectator.profileImageId).id,
        status: 'waiting',
      })),
    [waitingState],
  );
  const roleSlots = useMemo<DebateRoleSlot[]>(
    () =>
      (waitingState?.slots ?? [])
        .filter((slot) => slot.side === 'pro' || slot.side === 'con')
        .map((slot) => ({
          id: roleSlotId(slot.side as TeamSide, slot.stepOrder),
          side: slot.side as TeamSide,
          order: slot.stepOrder,
          title: slot.roleLabel,
          description: '',
          seconds: slot.speechSeconds,
          assignedUserId: slot.occupantUserId ?? undefined,
        })),
    [waitingState],
  );
  const isSpectating = lobbyMode === 'spectator';
  const isHost = currentUserId === waitingState?.hostUserId;
  const hostUserId = waitingState?.hostUserId;
  const participants = apiParticipants;
  const spectators = apiSpectators;
  const currentUserIdCandidates = useMemo(
    () =>
      new Set(
        [currentUserId, user.id, user.id.replace(/^u/, '')].map((id) => id.trim()).filter(Boolean),
      ),
    [currentUserId, user.id],
  );
  const currentUserName = user.name.trim();

  const selectedSlots = useMemo(
    () =>
      roleSlots.filter(
        (slot) =>
          selectedRoleIds.includes(slot.id) ||
          (slot.assignedUserId === currentUserId && !releasedRoleIds.includes(slot.id)),
      ),
    [currentUserId, releasedRoleIds, roleSlots, selectedRoleIds],
  );
  const selectedSide = selectedSlots[0]?.side;
  const assignedCount = roleSlots.filter(
    (slot) =>
      selectedRoleIds.includes(slot.id) ||
      (!!slot.assignedUserId && !releasedRoleIds.includes(slot.id)),
  ).length;
  const unassignedRoleIds = roleSlots
    .filter(
      (slot) =>
        !selectedRoleIds.includes(slot.id) &&
        (!slot.assignedUserId || releasedRoleIds.includes(slot.id)),
    )
    .map((slot) => slot.id);
  const allRolesAssigned = roleSlots.length > 0 && unassignedRoleIds.length === 0;
  const footerSummary = isSpectating
    ? '관전 중입니다. 관전을 취소하면 토론 역할을 다시 선택할 수 있어요.'
    : isHost
      ? '방장은 모두 준비되면 토론을 시작할 수 있어요.'
      : selectedSlots.length > 0
        ? '선택한 역할로 토론 시작을 기다려 주세요.'
        : '한 팀의 역할을 골라 주세요.';
  const participantSeatFull =
    lobbyMode === 'spectator' && participants.length >= (waitingState?.participantCount ?? 0);
  const isTeacherViewer = user.role === 'teacher';
  const spectatorButtonDisabled =
    (isTeacherViewer && isSpectating) ||
    (lobbyMode === 'participant' && selectedSlots.length > 0) ||
    (lobbyMode === 'spectator' && participantSeatFull);
  const spectatorButtonHint =
    isTeacherViewer && isSpectating
      ? '그룹 관리자는 관전만 할 수 있어요.'
      : lobbyMode === 'participant' && selectedSlots.length > 0
        ? '역할 선택을 해제하면 관전할 수 있어요.'
        : lobbyMode === 'spectator' && participantSeatFull
          ? '참여자 정원이 가득 차서 돌아갈 수 없어요.'
          : undefined;
  const participantMediaReady =
    lobbyLiveKit.status === 'connected' &&
    lobbyLiveKit.localTracks.some((track) => track.kind === 'audio') &&
    lobbyLiveKit.localTracks.some((track) => track.kind === 'video');
  const startBlockedReason = !isHost
    ? '방장만 토론을 시작할 수 있어요.'
    : !allRolesAssigned
      ? '모든 발언 역할을 배정해야 해요.'
      : !waitingState?.canStart
        ? '모든 참여자가 역할을 선택하고 모든 발언 역할을 배정해야 해요.'
        : undefined;
  const startButtonDisabled = isWaitingActionPending;
  const chatInputDisabled = waitingState?.status !== 'WAITING' || !stateConnected;
  const chatPlaceholder = stateConnected ? '메시지를 입력해 주세요' : '채팅 연결 중이에요';
  const roomTitle =
    waitingState?.debateTopic?.trim() ||
    routeState?.debateTopic?.trim() ||
    storedRoomMeta?.debateTopic?.trim() ||
    waitingState?.roomName?.trim() ||
    routeState?.roomName?.trim() ||
    storedRoomMeta?.roomName?.trim();
  const waitingStatusMessage =
    waitingError || lobbyLiveKit.error || '토론방 상태를 불러오는 중입니다.';
  const showStartCountdown = waitingState?.status === 'PREPARING';
  const countdownSeconds =
    showStartCountdown && waitingState.stageEndsAt
      ? Math.max(1, Math.ceil((Date.parse(waitingState.stageEndsAt) - countdownNow) / 1000))
      : Math.max(1, waitingState?.remainingStageTimeSeconds ?? 5);

  const participantRoleByUserId = useMemo(() => {
    const map = new Map<string, DebateRoleSlot[]>();

    roleSlots.forEach((slot) => {
      const assignedUserId = selectedRoleIds.includes(slot.id)
        ? currentUserId
        : releasedRoleIds.includes(slot.id)
          ? undefined
          : slot.assignedUserId;
      if (!assignedUserId) {
        return;
      }
      map.set(assignedUserId, [...(map.get(assignedUserId) ?? []), slot]);
    });

    return map;
  }, [currentUserId, releasedRoleIds, roleSlots, selectedRoleIds]);

  const participantById = useMemo(
    () => new Map(participants.map((participant) => [participant.id, participant])),
    [participants],
  );
  useEffect(() => {
    if (stateError) {
      setWaitingError(stateError);
    } else if (waitingState) {
      setWaitingError('');
    }
  }, [stateError, waitingState]);

  useEffect(() => {
    if (!chatError) {
      return;
    }
    setChatNotice(chatError);
    setChatNoticeError(true);
  }, [chatError]);

  useEffect(() => {
    setHighlightedRoleIds((previous) => {
      const next = previous.filter((roleId) =>
        roleSlots.some((slot) => slot.id === roleId && !slot.assignedUserId),
      );
      return next.length === previous.length ? previous : next;
    });
  }, [roleSlots]);

  useEffect(() => {
    if (!waitingState) {
      return;
    }

    const participant = waitingState.participants.find((item) => item.userId === currentUserId);
    const spectator = waitingState.spectators.some((item) => item.userId === currentUserId);
    setLobbyMode(spectator ? 'spectator' : 'participant');
    setSelectedRoleIds(
      participant?.team === 'pro' || participant?.team === 'con'
        ? participant.slotOrders.map((stepOrder) =>
            roleSlotId(participant.team as TeamSide, stepOrder),
          )
        : [],
    );
    setReleasedRoleIds([]);
  }, [currentUserId, waitingState]);

  useEffect(() => {
    if (!abortedNotice || abortedHandledRef.current) {
      return;
    }

    abortedHandledRef.current = true;
    setIsAbortedModalOpen(true);
  }, [abortedNotice]);

  useEffect(() => {
    if (abortedNotice) {
      return;
    }

    if (waitingState?.status === 'IN_PROGRESS') {
      navigate(`/rooms/${roomId}/debate`);
    }
    if (waitingState?.status === 'FINISHED') {
      navigate(
        user.role === 'teacher' ? `/teacher/rooms/${roomId}/result` : `/rooms/${roomId}/result`,
        { replace: true },
      );
    }
  }, [abortedNotice, navigate, roomId, user.role, waitingState?.status]);

  useEffect(() => {
    if (!showStartCountdown) {
      return;
    }

    setCountdownNow(Date.now());
    const timerId = window.setInterval(() => setCountdownNow(Date.now()), 250);
    return () => window.clearInterval(timerId);
  }, [showStartCountdown, waitingState?.stageEndsAt]);

  useEffect(() => {
    const list = chatListRef.current;
    if (!list) {
      return;
    }

    list.scrollTop = list.scrollHeight;
  }, [chatMessages]);

  const handleRoleClick = async (slot: DebateRoleSlot) => {
    const occupiedByOther = !!slot.assignedUserId && slot.assignedUserId !== currentUserId;
    const assignedToMe = slot.assignedUserId === currentUserId;
    const selectedByMe =
      selectedRoleIds.includes(slot.id) || (assignedToMe && !releasedRoleIds.includes(slot.id));
    const lockedByOppositeTeam = !!selectedSide && selectedSide !== slot.side;

    if (isSpectating || occupiedByOther || (!selectedByMe && lockedByOppositeTeam)) {
      return;
    }

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      const nextState = selectedByMe
        ? await releaseWaitingRoomRole(debateRoomId, slot.order, slot.side)
        : await selectWaitingRoomRole(debateRoomId, slot.order, slot.side);
      applyState(nextState);
    } catch (error) {
      setWaitingError(
        error instanceof Error
          ? error.message
          : selectedByMe
            ? '역할을 해제하지 못했어요.'
            : '역할을 선택하지 못했어요.',
      );
    } finally {
      setIsWaitingActionPending(false);
    }
  };

  const resetRoles = async () => {
    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      applyState(await resetWaitingRoomRoles(debateRoomId));
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '역할을 초기화하지 못했어요.');
    } finally {
      setIsWaitingActionPending(false);
    }
  };

  const leaveRoom = async () => {
    if (isWaitingActionPending) return;

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      await leaveWaitingRoom(debateRoomId);
      navigate('/');
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '토론방을 나가지 못했어요.');
      setIsWaitingActionPending(false);
    }
  };

  const toggleSpectatorMode = async () => {
    if (participantSeatFull || (isTeacherViewer && isSpectating)) {
      return;
    }

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      const nextState =
        lobbyMode === 'participant'
          ? await spectateWaitingRoom(debateRoomId)
          : await toggleWaitingRoomSpectator(debateRoomId);
      applyState(nextState);
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '참여 상태를 바꾸지 못했어요.');
    } finally {
      setIsWaitingActionPending(false);
    }
  };

  const handleChatSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();

    const nextText = chatText.trim();
    if (!nextText) {
      setChatNotice('메시지를 입력한 뒤 전송해 주세요.');
      setChatNoticeError(true);
      return;
    }

    try {
      await sendChatMessage(nextText);
      setChatText('');
      setChatNotice('');
      setChatNoticeError(false);
    } catch (error) {
      setChatNotice(error instanceof Error ? error.message : '메시지를 전송하지 못했습니다.');
      setChatNoticeError(true);
    }
  };

  const handleStartDebate = async () => {
    if (startButtonDisabled) {
      return;
    }

    if (!allRolesAssigned || !waitingState?.canStart) {
      setHighlightedRoleIds(unassignedRoleIds);
      alert(
        unassignedRoleIds.length > 0
          ? '모든 발언 역할을 먼저 배정해 주세요.'
          : '모든 참여자가 역할을 하나 이상 선택해야 해요.',
      );
      return;
    }

    setHighlightedRoleIds([]);

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      applyState(await startWaitingRoom(debateRoomId));
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '토론을 시작하지 못했어요.');
    } finally {
      setIsWaitingActionPending(false);
    }
  };

  // 상단 팀 헤더(왼쪽 찬성, 오른쪽 반대)와 열이 일치하도록 side별로 나눠 발언 순서대로 짝을 맞춘다.
  const proRoleSlots = roleSlots
    .filter((slot) => slot.side === 'pro')
    .sort((left, right) => left.order - right.order);
  const conRoleSlots = roleSlots
    .filter((slot) => slot.side === 'con')
    .sort((left, right) => left.order - right.order);
  const roleRows: (DebateRoleSlot | undefined)[][] = [];
  for (let i = 0; i < Math.max(proRoleSlots.length, conRoleSlots.length); i += 1) {
    roleRows.push([proRoleSlots[i], conRoleSlots[i]]);
  }

  const getParticipantRoleTag = (participant: LobbyParticipant, roles: DebateRoleSlot[]) => {
    if (roles.length > 0) {
      return roles[0].side === 'pro' ? '찬성' : '반대';
    }

    return participant.status === 'ready' ? '준비' : '대기';
  };

  const getParticipantTagTone = (participant: LobbyParticipant, roles: DebateRoleSlot[]) => {
    if (roles[0]?.side === 'pro') {
      return 'pro';
    }

    if (roles[0]?.side === 'con') {
      return 'con';
    }

    return participant.status === 'ready' ? 'ready' : 'neutral';
  };

  return (
    <Page>
      <AppHeader
        title="토론 대기방"
        role={user.role}
        avatarSrc={findAvatarByProfileImageId(user.profileImageId).icon}
        avatarAlt={user.name}
      />

      <RoomHeader>
        <RoomHeaderInner>
          <RoomTitleGroup>
            <RoomTitle>{roomTitle || `토론방 #${roomId}`}</RoomTitle>
            <RoomMeta>역할을 선택하고 준비 상태를 확인해 주세요.</RoomMeta>
          </RoomTitleGroup>
          <HeaderChips>
            <StatusBadge status="waiting" tone="solid" />
            <Chip $tone={stateConnected ? 'green' : 'orange'}>
              {stateConnected ? '실시간 연결' : '연결 중'}
            </Chip>
            <Chip $tone={participantMediaReady || isSpectating ? 'green' : 'orange'}>
              {isSpectating
                ? lobbyLiveKit.status === 'connected'
                  ? '미디어 관전 연결'
                  : '미디어 연결 중'
                : participantMediaReady
                  ? '마이크 카메라 연결 확인'
                  : '마이크 카메라 연결 확인 중'}
            </Chip>
            <Chip $tone="orange">
              {assignedCount}/{waitingState?.slots.length ?? 0} 역할 선택
            </Chip>
          </HeaderChips>
        </RoomHeaderInner>
      </RoomHeader>

      {!waitingState && (
        <Main>
          <EmptyState role="alert" aria-live="assertive">
            {waitingStatusMessage}
            {lobbyLiveKit.status === 'error' && (
              <>
                {' '}
                <Button variant="outline" size="sm" onClick={lobbyLiveKit.retry}>
                  미디어 다시 연결
                </Button>
              </>
            )}
          </EmptyState>
        </Main>
      )}

      {waitingState && (
        <Main>
          <SideStack>
            <PeoplePanel size="md">
              <PanelTitleRow>
                <PanelTitle>참여자 목록</PanelTitle>
                <CountText>{participants.length}명</CountText>
              </PanelTitleRow>
              <PersonList>
                {participants.length === 0 ? (
                  <EmptyState>아직 참여자가 없어요.</EmptyState>
                ) : (
                  participants.map((participant) => {
                    const participantRoles = participantRoleByUserId.get(participant.id) ?? [];
                    const tag = getParticipantRoleTag(participant, participantRoles);
                    const tagTone = getParticipantTagTone(participant, participantRoles);
                    const roleTitle = participantRoles.map((role) => role.title).join(', ');
                    const isCurrent = participant.id === currentUserId;
                    const isParticipantHost = participant.id === hostUserId;

                    return (
                      <PersonRow
                        key={participant.id}
                        $current={isCurrent}
                        title={roleTitle || undefined}
                      >
                        <PersonAvatar src={getAvatarSrc(participant.avatarId)} alt="" />
                        <PersonName>{participant.name}</PersonName>
                        {isParticipantHost && <HostTag>방장</HostTag>}
                        <ReadyMark $tone={tagTone}>{tag}</ReadyMark>
                      </PersonRow>
                    );
                  })
                )}
              </PersonList>
            </PeoplePanel>

            <PeoplePanel size="md">
              <PanelTitleRow>
                <PanelTitle>관전자 목록</PanelTitle>
                <PanelActions>
                  <CountText>{spectators.length}명</CountText>
                  <SpectatorButton
                    variant={isSpectating ? 'primary' : 'secondary'}
                    $disabledShadow={isSpectating ? 'primary' : 'secondary'}
                    size="sm"
                    disabled={spectatorButtonDisabled || isWaitingActionPending}
                    title={spectatorButtonHint}
                    onClick={toggleSpectatorMode}
                  >
                    {isSpectating ? '관전취소' : '관전하기'}
                  </SpectatorButton>
                </PanelActions>
              </PanelTitleRow>
              {spectatorButtonHint && <PanelHint>{spectatorButtonHint}</PanelHint>}
              <PersonList>
                {spectators.length === 0 ? (
                  <EmptyState>아직 관전자가 없어요.</EmptyState>
                ) : (
                  spectators.map((spectator) => {
                    const isCurrent = spectator.id === currentUserId;
                    const isSpectatorHost = spectator.id === hostUserId;

                    return (
                      <PersonRow key={spectator.id} $current={isCurrent}>
                        <PersonAvatar src={getAvatarSrc(spectator.avatarId)} alt="" />
                        <PersonName>{spectator.name}</PersonName>
                        {isSpectatorHost && <HostTag>방장</HostTag>}
                        <ReadyMark $tone="neutral">관전</ReadyMark>
                      </PersonRow>
                    );
                  })
                )}
              </PersonList>
            </PeoplePanel>
          </SideStack>

          <RoleArea>
            <TeamHeaderGrid>
              {(['pro', 'con'] as TeamSide[]).map((side) => (
                <TeamHeading
                  key={side}
                  $side={side}
                  $disabled={isSpectating || (!!selectedSide && selectedSide !== side)}
                >
                  <TeamTitle>{sideLabel(side)}</TeamTitle>
                  <TeamHint>
                    {selectedSide === side
                      ? '이 팀 안에서 여러 발언 역할을 고를 수 있어요'
                      : selectedSide
                        ? '반대팀을 선택 중이라 잠시 비활성화됐어요'
                        : '역할을 선택하면 다른팀 선택이 잠겨요'}
                  </TeamHint>
                </TeamHeading>
              ))}
            </TeamHeaderGrid>

            <RoleRows>
              {roleRows.map((row, rowIndex) => (
                <RolePair key={row.map((slot) => slot?.id ?? `empty-${rowIndex}`).join('-')}>
                  {row.map((slot, cellIndex) => {
                    if (!slot) {
                      return (
                        <RoleSlotPlaceholder
                          key={`placeholder-${rowIndex}-${cellIndex}`}
                          aria-hidden="true"
                        />
                      );
                    }

                    const assignedToMe = slot.assignedUserId === currentUserId;
                    const releasedByMe = releasedRoleIds.includes(slot.id);
                    const selected =
                      selectedRoleIds.includes(slot.id) || (assignedToMe && !releasedByMe);
                    const assignedUserId = selected
                      ? currentUserId
                      : releasedByMe
                        ? undefined
                        : slot.assignedUserId;
                    const assignee = assignedUserId
                      ? participantById.get(assignedUserId)
                      : undefined;
                    const assigneeLabel = assignee?.name ?? '';
                    const isAssigneeHost = assignedUserId === hostUserId;
                    const occupiedByOther =
                      !!slot.assignedUserId && slot.assignedUserId !== currentUserId;
                    const disabled =
                      isWaitingActionPending ||
                      isSpectating ||
                      occupiedByOther ||
                      (!!selectedSide && selectedSide !== slot.side);

                    return (
                      <RoleButton
                        key={slot.id}
                        type="button"
                        $side={slot.side}
                        $selected={selected}
                        $occupied={!!assignee && !selected}
                        $highlighted={highlightedRoleIds.includes(slot.id) && !slot.assignedUserId}
                        disabled={disabled}
                        aria-pressed={selected}
                        onClick={() => handleRoleClick(slot)}
                      >
                        <OrderBadge $side={slot.side} $selected={selected}>
                          {slot.order}
                        </OrderBadge>
                        <RoleAvatarSlot>
                          {assignee && <RoleAvatar src={getAvatarSrc(assignee.avatarId)} alt="" />}
                        </RoleAvatarSlot>
                        <RoleContent>
                          {assignee && (
                            <AssigneeLine>
                              <AssigneeName>{assigneeLabel}</AssigneeName>
                              {isAssigneeHost && <HostTag>방장</HostTag>}
                            </AssigneeLine>
                          )}
                          <RoleName>{slot.title}</RoleName>
                          {slot.description && (
                            <RoleDescription>{slot.description}</RoleDescription>
                          )}
                          <RoleFooter>
                            {slot.seconds > 0 && (
                              <MiniBadge>{formatSeconds(slot.seconds)}</MiniBadge>
                            )}
                            {assignee ? (
                              <MiniBadge $selected={selected}>
                                {selected ? '클릭해 해제' : '참여 확정'}
                              </MiniBadge>
                            ) : null}
                          </RoleFooter>
                        </RoleContent>
                      </RoleButton>
                    );
                  })}
                </RolePair>
              ))}
            </RoleRows>
          </RoleArea>

          <ChatPanel size="md">
            <PanelTitleRow>
              <PanelTitle>실시간 채팅</PanelTitle>
              <CountText>{chatMessages.length}개</CountText>
            </PanelTitleRow>
            <ChatList ref={chatListRef} aria-live="polite">
              {chatMessages.map((message) => {
                const isMine =
                  currentUserIdCandidates.has(message.senderId.trim()) ||
                  (currentUserName.length > 0 && message.senderName.trim() === currentUserName);

                return (
                  <ChatBubble key={message.id} $mine={isMine} $masked={false}>
                    <ChatWho>
                      <span>{message.senderName}</span>
                      <ChatMeta>{formatChatTime(message.sentAt)}</ChatMeta>
                    </ChatWho>
                    <ChatText>{message.content}</ChatText>
                  </ChatBubble>
                );
              })}
            </ChatList>
            <ChatForm onSubmit={handleChatSubmit}>
              <ChatInput
                aria-label="채팅 메시지"
                maxLength={MAX_CHAT_LENGTH}
                placeholder={chatPlaceholder}
                value={chatText}
                disabled={chatInputDisabled}
                onChange={(event) => {
                  setChatText(event.target.value);
                  if (chatNoticeError) {
                    setChatNotice('');
                    setChatNoticeError(false);
                  }
                }}
              />
              <Button type="submit" variant="secondary" disabled={chatInputDisabled}>
                전송
              </Button>
            </ChatForm>
            <ChatNotice $error={chatNoticeError}>
              {chatNotice && `${chatNotice} `}
              {chatText.length}/{MAX_CHAT_LENGTH}
            </ChatNotice>
          </ChatPanel>
        </Main>
      )}

      {showStartCountdown && (
        <CountdownBackdrop role="dialog" aria-modal="true" aria-live="assertive">
          <CountdownDialog>
            <CountdownLabel>토론을 곧 시작합니다</CountdownLabel>
            <CountdownNumber>{countdownSeconds}</CountdownNumber>
            <CountdownHint>카운트다운이 끝나면 토론 화면으로 이동합니다.</CountdownHint>
          </CountdownDialog>
        </CountdownBackdrop>
      )}

      <FooterBar>
        <FooterInner>
          <FooterLeftActions>
            <LeaveRoomButton disabled={isWaitingActionPending} onClick={() => void leaveRoom()}>
              토론방 나가기
            </LeaveRoomButton>
          </FooterLeftActions>
          <FooterStatus>
            {footerSummary}
            {isHost && startBlockedReason && ` · 시작 조건: ${startBlockedReason}`}
          </FooterStatus>
          <ActionGroup>
            {selectedSlots.length > 0 && (
              <Button
                variant="outline"
                disabled={isWaitingActionPending}
                onClick={() => void resetRoles()}
              >
                다시 선택하기
              </Button>
            )}
            {isHost && (
              <LobbyActionButton
                variant="primary"
                $disabledShadow="primary"
                disabled={startButtonDisabled}
                title={startBlockedReason}
                onClick={() => void handleStartDebate()}
              >
                토론 시작
              </LobbyActionButton>
            )}
          </ActionGroup>
        </FooterInner>
      </FooterBar>

      <Modal
        isOpen={isAbortedModalOpen}
        onClose={() => navigate('/', { replace: true })}
        maxWidth="360px"
      >
        <AbortedModalTitle>토론 종료</AbortedModalTitle>
        <AbortedModalDescription>{abortedNotice}</AbortedModalDescription>
        <Button fullWidth onClick={() => navigate('/', { replace: true })}>
          확인
        </Button>
      </Modal>
    </Page>
  );
}
