import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import {
  enterWaitingRoom,
  fetchWaitingRoomState,
  leaveWaitingRoom,
  resetWaitingRoomRoles,
  selectWaitingRoomRole,
  setWaitingRoomReady,
  spectateWaitingRoom,
  startWaitingRoom,
  toggleWaitingRoomSpectator,
  type WaitingRoomState,
} from '../api/waitingRoom';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { StatusBadge } from '../components/StatusBadge';
import { AVATARS, findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';

type TeamSide = 'pro' | 'con';
type LobbyMode = 'participant' | 'spectator';
type LobbyPhase = 'waiting' | 'countdown';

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

interface ChatMessage {
  id: string;
  senderId: string;
  senderName: string;
  text: string;
  createdAt: Date;
  filterResult: 'clean' | 'masked';
}

const MAX_CHAT_LENGTH = 120;
const COUNTDOWN_SECONDS = 5;
const INAPPROPRIATE_CHAT_PATTERNS = [
  '시발',
  '씨발',
  '병신',
  '바보',
  '멍청',
  '꺼져',
  '죽어',
  '좆',
  '뒤져',
  '새끼',
  '머저리',
  '등신',
];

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

const MyTag = styled.span`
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

const AssigneeName = styled.div`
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
  border: 1px solid
    ${({ $masked, theme }) => ($masked ? theme.colors.accent : theme.colors.borderMuted)};
  background: ${({ $mine, theme }) => ($mine ? theme.colors.secondaryLight : theme.colors.backwhite)};
`;

const ChatWho = styled.div`
  display: flex;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: 11px;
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
  border: 2px solid ${({ theme }) => theme.colors.border};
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
  }
`;

const ChatNotice = styled.p<{ $error?: boolean }>`
  min-height: 18px;
  margin: ${({ theme }) => theme.spacing.xs} 0 0;
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.textSubtle)};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  line-height: ${({ theme }) => theme.lineHeights.tight};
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

const DeviceStatusGroup = styled.div`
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

const CountdownOverlay = styled.div`
  position: fixed;
  inset: 0;
  z-index: ${({ theme }) => theme.zIndex.overlay};
  display: flex;
  align-items: center;
  justify-content: center;
  padding: ${({ theme }) => theme.spacing['3xl']};
  background: rgba(32, 29, 23, 0.72);
  backdrop-filter: blur(2px);
`;

const CountdownPanel = styled.div`
  width: min(1040px, 100%);
  min-height: min(760px, calc(100svh - 96px));
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing.lg};
  border: 2px solid rgba(255, 197, 49, 0.42);
  border-radius: 36px;
  padding: ${({ theme }) => theme.spacing['4xl']} ${({ theme }) => theme.spacing['3xl']};
  background: #2c281f;
  box-shadow: 0 28px 64px rgba(15, 13, 10, 0.45);
  text-align: center;

  @media (max-width: 760px) {
    min-height: calc(100svh - 48px);
    padding: ${({ theme }) => theme.spacing['3xl']} ${({ theme }) => theme.spacing.lg};
  }
`;

const CountdownEyebrow = styled.div`
  border-radius: ${({ theme }) => theme.radii.full};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.xl};
  background: rgba(255, 197, 49, 0.16);
  color: #ffe1a5;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.xl};
`;

const CountdownNumber = styled.div`
  color: #ffcf4a;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: 180px;
  line-height: 1;
  text-shadow: 0 18px 36px rgba(255, 197, 49, 0.16);

  @media (max-width: 560px) {
    font-size: 128px;
  }
`;

const CountdownTitle = styled.h2`
  margin: 0;
  color: ${({ theme }) => theme.colors.white};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes['3xl']};
`;

const CountdownDescription = styled.p`
  max-width: 620px;
  margin: 0;
  color: #d8cfbf;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const CountdownTeamGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: ${({ theme }) => theme.spacing.md};
  width: min(560px, 100%);
  margin-top: ${({ theme }) => theme.spacing.sm};

  @media (max-width: 560px) {
    grid-template-columns: 1fr;
  }
`;

const CountdownTeamCard = styled.div<{ $side: TeamSide }>`
  min-height: 108px;
  border: 2px solid ${({ $side }) => ($side === 'pro' ? '#b9e879' : '#ffd36a')};
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  background: ${({ $side }) =>
    $side === 'pro'
      ? 'linear-gradient(135deg, rgba(143, 198, 61, 0.92), rgba(94, 138, 31, 0.82))'
      : 'linear-gradient(135deg, rgba(255, 197, 49, 0.94), rgba(255, 122, 47, 0.84))'};
  box-shadow: ${({ $side }) =>
    $side === 'pro'
      ? '0 12px 28px rgba(94, 138, 31, 0.28)'
      : '0 12px 28px rgba(255, 122, 47, 0.24)'};
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const CountdownTeamTitle = styled.h2<{ $side: TeamSide }>`
  margin: 0;
  color: ${({ theme }) => theme.colors.white};
  font-size: ${({ theme }) => theme.fontSizes.lg};
  text-shadow: 0 1px 2px rgba(45, 36, 20, 0.35);
`;

const CountdownNameList = styled.ul`
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
`;

const CountdownName = styled.li`
  color: ${({ theme }) => theme.colors.white};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.md};
  text-shadow: 0 1px 2px rgba(45, 36, 20, 0.38);
  white-space: nowrap;
`;

const CountdownCancelButton = styled(Button)`
  min-width: 220px;
  margin-top: ${({ theme }) => theme.spacing.md};
  background: rgba(255, 255, 255, 0.08);
  color: ${({ theme }) => theme.colors.white};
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

function sideEmoji(side: TeamSide) {
  return side === 'pro' ? '👍' : '👎';
}

function escapeRegExp(value: string) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function maskInappropriateChatText(text: string) {
  let maskedText = text;
  const matchedPatterns = new Set<string>();

  INAPPROPRIATE_CHAT_PATTERNS.forEach((pattern) => {
    const matcher = new RegExp(escapeRegExp(pattern), 'gi');

    maskedText = maskedText.replace(matcher, (matched) => {
      matchedPatterns.add(pattern);
      return '*'.repeat(matched.length);
    });
  });

  return {
    text: maskedText,
    filterResult: matchedPatterns.size > 0 ? 'masked' : 'clean',
  } satisfies Pick<ChatMessage, 'text' | 'filterResult'>;
}

export function DiscussionLobbyPage() {
  const navigate = useNavigate();
  const { roomId = '' } = useParams<{ roomId: string }>();
  const { user } = useCurrentUser();
  const debateRoomId = Number(roomId);
  const deviceCheckComplete =
    window.sessionStorage.getItem(`room:${roomId}:device-check`) === 'complete';
  const currentUserId = user.id;
  const [waitingState, setWaitingState] = useState<WaitingRoomState | null>(null);
  const [waitingError, setWaitingError] = useState('');
  const [isWaitingActionPending, setIsWaitingActionPending] = useState(false);
  const [lobbyMode, setLobbyMode] = useState<LobbyMode>('participant');
  const [lobbyPhase, setLobbyPhase] = useState<LobbyPhase>('waiting');
  const [countdownRemaining, setCountdownRemaining] = useState(COUNTDOWN_SECONDS);
  const [selectedRoleIds, setSelectedRoleIds] = useState<string[]>([]);
  const [releasedRoleIds, setReleasedRoleIds] = useState<string[]>([]);
  const [ready, setReady] = useState(false);
  const [chatMessages, setChatMessages] = useState<ChatMessage[]>([]);
  const [chatText, setChatText] = useState('');
  const [chatNotice, setChatNotice] = useState('');
  const [chatNoticeError, setChatNoticeError] = useState(false);
  const chatListRef = useRef<HTMLDivElement>(null);
  const toAvatarId = useCallback(
    (userId: string) => {
      if (userId === currentUserId) return findAvatarByProfileImageId(user.profileImageId).id;
      const index = Math.abs(Number(userId) || 0) % AVATARS.length;
      return AVATARS[index].id;
    },
    [currentUserId, user.profileImageId],
  );
  const apiParticipants = useMemo<LobbyParticipant[]>(
    () =>
      (waitingState?.participants ?? []).map((participant) => ({
        id: String(participant.userId),
        name: participant.userName,
        avatarId: toAvatarId(String(participant.userId)),
        status: participant.ready ? 'ready' : 'waiting',
      })),
    [toAvatarId, waitingState],
  );
  const apiSpectators = useMemo<LobbyParticipant[]>(
    () =>
      (waitingState?.spectators ?? []).map((spectator) => ({
        id: String(spectator.userId),
        name: spectator.userName,
        avatarId: toAvatarId(String(spectator.userId)),
        status: 'waiting',
      })),
    [toAvatarId, waitingState],
  );
  const roleSlots = useMemo<DebateRoleSlot[]>(
    () =>
      (waitingState?.slots ?? [])
        .filter((slot) => slot.side === 'pro' || slot.side === 'con')
        .map((slot) => ({
          id: String(slot.stepOrder),
          side: slot.side as TeamSide,
          order: slot.stepOrder,
          title: slot.roleLabel,
          description: '',
          seconds: 0,
          assignedUserId: slot.occupantUserId ? String(slot.occupantUserId) : undefined,
        })),
    [waitingState],
  );
  const isSpectating = lobbyMode === 'spectator';
  const isHost = currentUserId === String(waitingState?.hostUserId ?? '');
  const countdownActive = lobbyPhase === 'countdown';
  const currentUserParticipant = useMemo(
    () =>
      apiParticipants.find((participant) => participant.id === currentUserId) ?? {
        id: currentUserId,
        name: user.name,
        avatarId: findAvatarByProfileImageId(user.profileImageId).id,
        status: ready ? ('ready' as const) : ('waiting' as const),
      },
    [apiParticipants, currentUserId, ready, user.name, user.profileImageId],
  );

  const participants = apiParticipants;
  const spectators = apiSpectators;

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
  const selectedTeamLabel = selectedSide ? sideLabel(selectedSide) : undefined;
  const selectedSummary =
    selectedSlots.length > 0
      ? `${selectedTeamLabel} ${selectedSlots.map((slot) => slot.title).join(', ')} 선택됨`
      : '아직 선택한 역할이 없어요. 한 팀의 역할을 골라 주세요.';
  const assignedCount = roleSlots.filter(
    (slot) =>
      selectedRoleIds.includes(slot.id) ||
      (!!slot.assignedUserId && !releasedRoleIds.includes(slot.id)),
  ).length;
  const footerSummary = isSpectating
    ? '관전 중입니다. 관전을 취소하면 토론 역할을 다시 선택할 수 있어요.'
    : isHost
      ? `${selectedSummary} 방장은 모두 준비되면 토론을 시작할 수 있어요.`
      : selectedSummary;
  const participantSeatFull =
    lobbyMode === 'spectator' && participants.length >= (waitingState?.participantCount ?? 0);
  const spectatorButtonDisabled =
    (lobbyMode === 'participant' && selectedSlots.length > 0) ||
    (lobbyMode === 'spectator' && participantSeatFull);
  const spectatorButtonHint =
    lobbyMode === 'participant' && selectedSlots.length > 0
      ? '역할 선택을 해제하면 관전할 수 있어요.'
      : lobbyMode === 'spectator' && participantSeatFull
        ? '참여자 정원이 가득 차서 돌아갈 수 없어요.'
        : undefined;
  const readyButtonDisabled = isSpectating || selectedSlots.length === 0;
  const readyButtonHint = isSpectating
    ? '관전자는 준비할 수 없어요.'
    : selectedSlots.length === 0
      ? '역할을 먼저 선택해 주세요.'
      : undefined;
  const startBlockedReason = !isHost
    ? '방장만 토론을 시작할 수 있어요.'
    : !waitingState?.canStart
      ? '모든 참여자가 역할을 하나 이상 선택해야 해요.'
      : undefined;
  const startButtonDisabled = countdownActive || isWaitingActionPending || !!startBlockedReason;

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
  const countdownTeamMembers = useMemo(() => {
    const teamMembers: Record<TeamSide, string[]> = {
      pro: [],
      con: [],
    };
    const seen = {
      pro: new Set<string>(),
      con: new Set<string>(),
    } satisfies Record<TeamSide, Set<string>>;

    roleSlots.forEach((slot) => {
      const assignedUserId = selectedRoleIds.includes(slot.id)
        ? currentUserId
        : releasedRoleIds.includes(slot.id)
          ? undefined
          : slot.assignedUserId;

      if (!assignedUserId || seen[slot.side].has(assignedUserId)) {
        return;
      }

      const participant =
        assignedUserId === currentUserId
          ? currentUserParticipant
          : participantById.get(assignedUserId);
      if (!participant) {
        return;
      }

      seen[slot.side].add(assignedUserId);
      teamMembers[slot.side].push(participant.name);
    });

    return teamMembers;
  }, [
    currentUserId,
    currentUserParticipant,
    participantById,
    releasedRoleIds,
    roleSlots,
    selectedRoleIds,
  ]);

  const applyWaitingState = useCallback(
    (nextState: WaitingRoomState) => {
      setWaitingState(nextState);
      const participant = nextState.participants.find(
        (item) => String(item.userId) === currentUserId,
      );
      const spectator = nextState.spectators.some((item) => String(item.userId) === currentUserId);
      setLobbyMode(spectator ? 'spectator' : 'participant');
      setReady(participant?.ready ?? false);
      setSelectedRoleIds((participant?.slotOrders ?? []).map(String));
      setReleasedRoleIds([]);
    },
    [currentUserId],
  );

  useEffect(() => {
    if (!Number.isSafeInteger(debateRoomId) || debateRoomId <= 0 || !currentUserId) {
      setWaitingError('올바른 토론방 번호가 아니에요.');
      return;
    }

    let cancelled = false;
    setIsWaitingActionPending(true);
    setWaitingError('');
    fetchWaitingRoomState(debateRoomId)
      .then(async (state) => {
        const joined =
          state.participants.some((item) => String(item.userId) === currentUserId) ||
          state.spectators.some((item) => String(item.userId) === currentUserId);
        return joined ? state : enterWaitingRoom(debateRoomId);
      })
      .then((state) => {
        if (!cancelled) applyWaitingState(state);
      })
      .catch((error) => {
        if (!cancelled) {
          setWaitingError(
            error instanceof Error ? error.message : '대기방 정보를 불러오지 못했어요.',
          );
        }
      })
      .finally(() => {
        if (!cancelled) setIsWaitingActionPending(false);
      });

    return () => {
      cancelled = true;
    };
  }, [applyWaitingState, currentUserId, debateRoomId]);

  useEffect(() => {
    if (waitingState?.status === 'IN_PROGRESS' && !countdownActive) {
      navigate(`/rooms/${roomId}/debate`);
    }
  }, [countdownActive, navigate, roomId, waitingState?.status]);

  useEffect(() => {
    if (!waitingState || countdownActive || isWaitingActionPending) return;

    const intervalId = window.setInterval(() => {
      fetchWaitingRoomState(debateRoomId)
        .then(applyWaitingState)
        .catch(() => {
          // 일시적인 재조회 실패는 현재 상태를 유지하고 다음 주기에 다시 시도한다.
        });
    }, 3000);

    return () => window.clearInterval(intervalId);
  }, [applyWaitingState, countdownActive, debateRoomId, isWaitingActionPending, waitingState]);

  useEffect(() => {
    const list = chatListRef.current;
    if (!list) {
      return;
    }

    list.scrollTop = list.scrollHeight;
  }, [chatMessages]);

  useEffect(() => {
    if (!countdownActive) {
      return;
    }

    const timerId = window.setInterval(() => {
      setCountdownRemaining((prev) => {
        if (prev <= 1) {
          window.clearInterval(timerId);
          navigate(`/rooms/${roomId}/debate`);
          return 0;
        }

        return prev - 1;
      });
    }, 1000);

    return () => window.clearInterval(timerId);
  }, [countdownActive, navigate, roomId]);

  const handleRoleClick = async (slot: DebateRoleSlot) => {
    const occupiedByOther = !!slot.assignedUserId && slot.assignedUserId !== currentUserId;
    const assignedToMe = slot.assignedUserId === currentUserId;
    const selectedByMe =
      selectedRoleIds.includes(slot.id) || (assignedToMe && !releasedRoleIds.includes(slot.id));
    const lockedByOppositeTeam = !!selectedSide && selectedSide !== slot.side;

    if (
      countdownActive ||
      isSpectating ||
      occupiedByOther ||
      (!selectedByMe && lockedByOppositeTeam)
    ) {
      return;
    }

    if (selectedByMe) return;

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      applyWaitingState(await selectWaitingRoomRole(debateRoomId, slot.order));
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '역할을 선택하지 못했어요.');
    } finally {
      setIsWaitingActionPending(false);
    }
  };

  const resetRoles = async () => {
    if (countdownActive) {
      return;
    }

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      applyWaitingState(await resetWaitingRoomRoles(debateRoomId));
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '역할을 초기화하지 못했어요.');
    } finally {
      setIsWaitingActionPending(false);
    }
  };

  const toggleSpectatorMode = async () => {
    if (countdownActive) {
      return;
    }

    if (participantSeatFull) {
      return;
    }

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      const nextState =
        lobbyMode === 'participant'
          ? await spectateWaitingRoom(debateRoomId)
          : await toggleWaitingRoomSpectator(debateRoomId);
      applyWaitingState(nextState);
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '참여 상태를 바꾸지 못했어요.');
    } finally {
      setIsWaitingActionPending(false);
    }
  };

  const handleChatSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();

    const nextText = chatText.trim();
    if (!nextText) {
      setChatNotice('메시지를 입력한 뒤 전송해 주세요.');
      setChatNoticeError(true);
      return;
    }

    const filteredChat = maskInappropriateChatText(nextText);
    const nextMessage: ChatMessage = {
      id: `local-${Date.now()}`,
      senderId: currentUserId,
      senderName: user.name,
      text: filteredChat.text,
      createdAt: new Date(),
      filterResult: filteredChat.filterResult,
    };

    setChatMessages((prev) => [...prev, nextMessage]);
    setChatText('');
    setChatNotice('');
    setChatNoticeError(false);
  };

  const toggleReady = async () => {
    if (readyButtonDisabled || isWaitingActionPending) return;

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      applyWaitingState(await setWaitingRoomReady(debateRoomId, !ready));
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '준비 상태를 바꾸지 못했어요.');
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

  const handleStartCountdown = async () => {
    if (startButtonDisabled) {
      return;
    }

    setIsWaitingActionPending(true);
    setWaitingError('');
    try {
      applyWaitingState(await startWaitingRoom(debateRoomId));
      setCountdownRemaining(COUNTDOWN_SECONDS);
      setLobbyPhase('countdown');
    } catch (error) {
      setWaitingError(error instanceof Error ? error.message : '토론을 시작하지 못했어요.');
    } finally {
      setIsWaitingActionPending(false);
    }
  };

  const handleCancelCountdown = () => {
    if (!isHost) {
      return;
    }

    setCountdownRemaining(COUNTDOWN_SECONDS);
    setLobbyPhase('waiting');
  };

  const roleRows = [];
  for (let i = 0; i < roleSlots.length; i += 2) {
    roleRows.push(roleSlots.slice(i, i + 2));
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
            <RoomTitle>토론방 #{roomId}</RoomTitle>
            <RoomMeta>역할을 선택하고 준비 상태를 확인해 주세요.</RoomMeta>
          </RoomTitleGroup>
          <HeaderChips>
            {!countdownActive && (
              <Button
                variant="outline"
                disabled={isWaitingActionPending}
                onClick={() => void leaveRoom()}
              >
                토론방 나가기
              </Button>
            )}
            <StatusBadge status={countdownActive ? 'inProgress' : 'waiting'} tone="solid" />
            {isHost && <Chip $tone="orange">방장</Chip>}
            <Chip $tone="orange">
              {assignedCount}/{waitingState?.slots.length ?? 0} 역할 선택
            </Chip>
          </HeaderChips>
        </RoomHeaderInner>
      </RoomHeader>

      {waitingError && (
        <Main>
          <EmptyState>{waitingError}</EmptyState>
        </Main>
      )}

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

                  return (
                    <PersonRow
                      key={participant.id}
                      $current={isCurrent}
                      title={roleTitle || undefined}
                    >
                      <PersonAvatar src={getAvatarSrc(participant.avatarId)} alt="" />
                      <PersonName>{participant.name}</PersonName>
                      {isCurrent && <MyTag>나</MyTag>}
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

                  return (
                    <PersonRow key={spectator.id} $current={isCurrent}>
                      <PersonAvatar src={getAvatarSrc(spectator.avatarId)} alt="" />
                      <PersonName>{spectator.name}</PersonName>
                      {isCurrent && <MyTag>나</MyTag>}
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
                <TeamTitle>
                  {sideEmoji(side)} {sideLabel(side)}
                </TeamTitle>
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
            {roleRows.map((row) => (
              <RolePair key={row.map((slot) => slot.id).join('-')}>
                {row.map((slot) => {
                  const assignedToMe = slot.assignedUserId === currentUserId;
                  const releasedByMe = releasedRoleIds.includes(slot.id);
                  const selected =
                    selectedRoleIds.includes(slot.id) || (assignedToMe && !releasedByMe);
                  const assignedUserId = selected
                    ? currentUserId
                    : releasedByMe
                      ? undefined
                      : slot.assignedUserId;
                  const assignee = assignedUserId ? participantById.get(assignedUserId) : undefined;
                  const assigneeLabel =
                    assignedUserId === currentUserId ? '나' : (assignee?.name ?? '');
                  const occupiedByOther =
                    !!slot.assignedUserId && slot.assignedUserId !== currentUserId;
                  const disabled =
                    countdownActive ||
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
                        {assignee && <AssigneeName>{assigneeLabel}</AssigneeName>}
                        <RoleName>{slot.title}</RoleName>
                        {slot.description && <RoleDescription>{slot.description}</RoleDescription>}
                        <RoleFooter>
                          {slot.seconds > 0 && <MiniBadge>{formatSeconds(slot.seconds)}</MiniBadge>}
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
            {chatMessages.map((message) => (
              <ChatBubble
                key={message.id}
                $mine={message.senderId === currentUserId}
                $masked={message.filterResult === 'masked'}
              >
                <ChatWho>
                  <span>{message.senderId === currentUserId ? '나' : message.senderName}</span>
                  <ChatMeta>{formatChatTime(message.createdAt)}</ChatMeta>
                </ChatWho>
                <ChatText>{message.text}</ChatText>
              </ChatBubble>
            ))}
          </ChatList>
          <ChatForm onSubmit={handleChatSubmit}>
            <ChatInput
              aria-label="채팅 메시지"
              maxLength={MAX_CHAT_LENGTH}
              placeholder="채팅 WebSocket 연결이 필요해요"
              value={chatText}
              disabled
              onChange={(event) => {
                setChatText(event.target.value);
                if (chatNoticeError) {
                  setChatNotice('');
                  setChatNoticeError(false);
                }
              }}
            />
            <Button type="submit" variant="secondary" disabled>
              전송
            </Button>
          </ChatForm>
          <ChatNotice $error={chatNoticeError}>
            {chatNotice && `${chatNotice} `}
            {chatText.length}/{MAX_CHAT_LENGTH}
          </ChatNotice>
        </ChatPanel>
      </Main>

      <FooterBar>
        <FooterInner>
          <DeviceStatusGroup>
            <Chip $tone={deviceCheckComplete ? 'green' : 'orange'}>
              {deviceCheckComplete ? '장치 확인 완료' : '장치 확인 전'}
            </Chip>
          </DeviceStatusGroup>
          <FooterStatus>
            {countdownActive
              ? '모든 참여자가 같은 시점에 토론 화면으로 이동하도록 카운트다운 중이에요.'
              : footerSummary}
            {!countdownActive &&
              !isSpectating &&
              !isHost &&
              ready &&
              selectedSlots.length > 0 &&
              ' · 준비 완료 상태예요.'}
            {!countdownActive &&
              isHost &&
              startBlockedReason &&
              ` · 시작 조건: ${startBlockedReason}`}
          </FooterStatus>
          <ActionGroup>
            {selectedSlots.length > 0 && !countdownActive && (
              <Button
                variant="outline"
                disabled={isWaitingActionPending}
                onClick={() => void resetRoles()}
              >
                다시 선택하기
              </Button>
            )}
            {!isHost && (
              <LobbyActionButton
                variant={ready ? 'primary' : 'secondary'}
                $disabledShadow={ready ? 'primary' : 'secondary'}
                disabled={countdownActive || readyButtonDisabled || isWaitingActionPending}
                title={readyButtonHint}
                onClick={() => void toggleReady()}
              >
                {ready ? '준비 취소' : '준비 완료'}
              </LobbyActionButton>
            )}
            {isHost && (
              <LobbyActionButton
                variant="primary"
                $disabledShadow="primary"
                disabled={startButtonDisabled}
                title={startBlockedReason}
                onClick={() => void handleStartCountdown()}
              >
                토론 시작
              </LobbyActionButton>
            )}
          </ActionGroup>
          {selectedRoleIds.length === 0}
        </FooterInner>
      </FooterBar>
      {countdownActive && (
        <CountdownOverlay role="status" aria-live="assertive">
          <CountdownPanel>
            <CountdownEyebrow>토론 시작까지</CountdownEyebrow>
            <CountdownNumber>{countdownRemaining}</CountdownNumber>
            <CountdownTitle>토론방 #{roomId}</CountdownTitle>
            <CountdownDescription>
              준비가 완료됐어요. 카운트다운이 끝나면 토론 화면으로 이동합니다.
            </CountdownDescription>
            <CountdownTeamGrid>
              {(['pro', 'con'] as TeamSide[]).map((side) => (
                <CountdownTeamCard key={side} $side={side}>
                  <CountdownTeamTitle $side={side}>{sideLabel(side)}</CountdownTeamTitle>
                  <CountdownNameList>
                    {countdownTeamMembers[side].map((name) => (
                      <CountdownName key={`${side}-${name}`}>{name}</CountdownName>
                    ))}
                  </CountdownNameList>
                </CountdownTeamCard>
              ))}
            </CountdownTeamGrid>
            {isHost && (
              <CountdownCancelButton variant="outline" onClick={handleCancelCountdown}>
                준비 해제 (시작 취소)
              </CountdownCancelButton>
            )}
          </CountdownPanel>
        </CountdownOverlay>
      )}
    </Page>
  );
}
