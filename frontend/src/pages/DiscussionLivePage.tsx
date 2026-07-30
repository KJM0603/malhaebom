import { useMemo, useState } from 'react';
import { useParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { createHelpRequest } from '../api/helpRequest';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { StatusBadge } from '../components/StatusBadge';
import { AVATARS, findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import type { AppTheme } from '../styles/theme';

type SpeakerSide = 'pro' | 'con' | 'both';
type SpeakerStatus = 'waiting' | 'speaking' | 'completed';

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

const MOCK_SPEAKER_ORDER: SpeakerOrderItem[] = [
  {
    id: 'u2',
    name: '김민준',
    avatarId: 'fox',
    side: 'pro',
    order: 1,
    speechLabel: '찬성 입론',
    allocatedSeconds: 120,
  },
  {
    id: 'u4',
    name: '박지호',
    avatarId: 'rabbit',
    side: 'con',
    order: 2,
    speechLabel: '반대 입론',
    allocatedSeconds: 120,
  },
  {
    id: 'u3',
    name: '이서연',
    avatarId: 'cat',
    side: 'pro',
    order: 3,
    speechLabel: '찬성 반론',
    allocatedSeconds: 90,
  },
  {
    id: 'u5',
    name: '정하윤',
    avatarId: 'dog',
    side: 'con',
    order: 4,
    speechLabel: '반대 반론',
    allocatedSeconds: 90,
  },
  {
    id: 'u8',
    name: '서준우',
    avatarId: 'tiger',
    side: 'pro',
    order: 5,
    speechLabel: '찬성 최종 발언',
    allocatedSeconds: 60,
  },
  {
    id: 'u6',
    name: '문하람',
    avatarId: 'hamster',
    side: 'con',
    order: 6,
    speechLabel: '반대 최종 발언',
    allocatedSeconds: 60,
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
      stageSurface: 'rgba(143, 198, 61, 0.12)',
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
    stageSurface: 'rgba(180, 154, 114, 0.14)',
    stageLabel: '#eadcc7',
    ring: 'rgba(180, 154, 114, 0.42)',
  };
}

const Page = styled.div`
  min-height: 100svh;
  background: ${({ theme }) => theme.colors.background};
`;

const Main = styled.main`
  width: min(calc(100% - 48px), ${({ theme }) => theme.layout.maxWidth});
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing['4xl']} 0;
`;

const LivePanel = styled(Card)`
  min-height: 520px;
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  gap: ${({ theme }) => theme.spacing.xl};
  background: ${({ theme }) => theme.colors.backwhite};

  @media (max-width: 860px) {
    grid-template-columns: 1fr;
  }
`;

const Stage = styled.section`
  min-height: 420px;
  border-radius: ${({ theme }) => theme.radii.xl};
  padding: ${({ theme }) => theme.spacing['3xl']};
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing.md};
  background: radial-gradient(circle at 50% 35%, #4a4132, #241f16);
  color: ${({ theme }) => theme.colors.white};
`;

const StageHeader = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const RoomChip = styled.span`
  display: inline-flex;
  align-items: center;
  max-width: 180px;
  min-height: 24px;
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.md};
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.sm};
  background: rgba(255, 255, 255, 0.12);
  color: #d8c9b2;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const Title = styled.h1`
  margin: 0;
  color: ${({ theme }) => theme.colors.white};
  font-size: ${({ theme }) => theme.fontSizes['3xl']};
`;

const Topic = styled.p`
  max-width: 560px;
  margin: 0;
  color: #c9bca6;
  font-size: ${({ theme }) => theme.fontSizes.md};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const SpeakerCard = styled.div<{ $side: SpeakerSide }>`
  margin-top: ${({ theme }) => theme.spacing.lg};
  border: 1px solid ${({ $side, theme }) => getSpeakerSidePalette($side, theme).border};
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.lg};
  background: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).stageSurface};
`;

const SpeakerLabel = styled.div<{ $side: SpeakerSide }>`
  color: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).stageLabel};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const SpeakerInfo = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-top: ${({ theme }) => theme.spacing.md};
`;

const CurrentAvatar = styled.img<{ $side: SpeakerSide }>`
  width: 58px;
  height: 58px;
  flex: none;
  border-radius: ${({ theme }) => theme.radii.full};
  object-fit: cover;
  box-shadow: 0 0 0 3px ${({ $side, theme }) => getSpeakerSidePalette($side, theme).ring};
`;

const SpeakerNameGroup = styled.div`
  min-width: 0;
`;

const SpeakerName = styled.div<{ $side: SpeakerSide }>`
  overflow: hidden;
  color: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).solid};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const SpeakerMeta = styled.div`
  margin-top: ${({ theme }) => theme.spacing.xs};
  color: #d8c9b2;
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const StageActions = styled.div`
  display: flex;
  flex-wrap: wrap;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-top: ${({ theme }) => theme.spacing.lg};
`;

const HelpNotice = styled.span<{ $error: boolean }>`
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.secondaryLight)};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const SidePanel = styled.aside`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
`;

const SideCard = styled(Card)`
  display: flex;
  min-height: 0;
  flex-direction: column;
`;

const PanelTitleRow = styled.div`
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const SideTitle = styled.h2`
  margin: 0;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const CountText = styled.span`
  flex: none;
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const SpeakerList = styled.ol`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
  min-height: 0;
  max-height: 484px;
  margin: 0;
  padding: 0;
  overflow-y: auto;
  list-style: none;
`;

const SpeakerRow = styled.li<{ $side: SpeakerSide; $status: SpeakerStatus }>`
  display: grid;
  grid-template-columns: auto minmax(0, 1fr) auto;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.surface};
  transition:
    background ${({ theme }) => theme.transitions.base},
    border ${({ theme }) => theme.transitions.base},
    opacity ${({ theme }) => theme.transitions.base};

  ${({ $side, $status, theme }) =>
    $status === 'speaking' &&
    css`
      border: 2px solid ${getSpeakerSidePalette($side, theme).border};
      background: ${getSpeakerSidePalette($side, theme).surface};
      box-shadow: ${theme.shadows.sm};
    `}

  ${({ $status, theme }) =>
    $status === 'completed' &&
    css`
      border-color: ${theme.colors.border};
      background: ${theme.colors.borderMuted};
      opacity: 0.78;
    `}
`;

const OrderNo = styled.span<{ $side: SpeakerSide; $status: SpeakerStatus }>`
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  flex: none;
  border-radius: ${({ theme }) => theme.radii.sm};
  background: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).surface};
  color: ${({ $side, theme }) => getSpeakerSidePalette($side, theme).text};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: 11px;

  ${({ $status, $side, theme }) =>
    $status === 'speaking' &&
    css`
      background: ${getSpeakerSidePalette($side, theme).solid};
      color: ${getSpeakerSidePalette($side, theme).solidText};
    `}

  ${({ $status, theme }) =>
    $status === 'completed' &&
    css`
      background: ${theme.colors.border};
      color: ${theme.colors.textSubtle};
    `}
`;

const PersonBlock = styled.div`
  display: flex;
  align-items: center;
  min-width: 0;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const PersonAvatar = styled.img<{ $muted: boolean }>`
  width: 34px;
  height: 34px;
  flex: none;
  border-radius: ${({ theme }) => theme.radii.full};
  object-fit: cover;
  ${({ $muted }) =>
    $muted &&
    css`
      filter: grayscale(1);
    `}
`;

const PersonText = styled.div`
  min-width: 0;
`;

const PersonName = styled.span<{ $completed: boolean }>`
  display: block;
  overflow: hidden;
  color: ${({ $completed, theme }) => ($completed ? theme.colors.textSubtle : theme.colors.text)};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  text-overflow: ellipsis;
  white-space: nowrap;
  ${({ $completed }) =>
    $completed &&
    css`
      text-decoration: line-through;
    `}
`;

const SpeechLabel = styled.span`
  display: block;
  margin-top: 2px;
  overflow: hidden;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  text-overflow: ellipsis;
  white-space: nowrap;
`;

const RowMeta = styled.div`
  display: flex;
  align-items: flex-end;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.xs};
`;

const TimeText = styled.span<{ $active: boolean; $side: SpeakerSide }>`
  color: ${({ $active, $side, theme }) =>
    $active ? getSpeakerSidePalette($side, theme).text : theme.colors.textSubtle};
  font-size: 11px;
  white-space: nowrap;
`;

const SideTag = styled.span<{ $side: SpeakerSide; $completed: boolean }>`
  display: inline-flex;
  align-items: center;
  min-height: 20px;
  padding: 2px ${({ theme }) => theme.spacing.sm};
  border-radius: ${({ theme }) => theme.radii.sm};
  background: ${({ $side, $completed, theme }) => {
    if ($completed) return theme.colors.border;
    return getSpeakerSidePalette($side, theme).surface;
  }};
  color: ${({ $side, $completed, theme }) => {
    if ($completed) return theme.colors.textSubtle;
    return getSpeakerSidePalette($side, theme).text;
  }};
  font-size: 11px;
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  white-space: nowrap;
`;

const StateText = styled.span<{ $side: SpeakerSide; $status: SpeakerStatus }>`
  color: ${({ $side, $status, theme }) => {
    if ($status === 'speaking') return getSpeakerSidePalette($side, theme).text;
    if ($status === 'completed') return theme.colors.textSubtle;
    return theme.colors.borderStrong;
  }};
  font-size: 11px;
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  white-space: nowrap;
`;

/** 현재 로그인한 유저 본인의 아바타. */
function getAvatarSrc(profileImageId: number) {
  return findAvatarByProfileImageId(profileImageId).icon;
}

/** 발언 순서 목업 참가자용 아바타(아직 실제 참가자 API와 연동되지 않은 자리표시자). */
function getMockAvatarSrc(avatarId: string) {
  return AVATARS.find((avatar) => avatar.id === avatarId)?.icon ?? AVATARS[0].icon;
}

function formatSeconds(seconds: number) {
  const minutes = Math.floor(seconds / 60);
  const restSeconds = seconds % 60;

  if (minutes === 0) return `${restSeconds}초`;
  if (restSeconds === 0) return `${minutes}분`;
  return `${minutes}분 ${restSeconds}초`;
}

function getStatusLabel(status: SpeakerStatus) {
  if (status === 'speaking') return '발언 중';
  if (status === 'completed') return '완료';
  return '대기';
}

function getSideLabel(side: SpeakerSide) {
  if (side === 'pro') return '찬성';
  if (side === 'con') return '반대';
  return '공통';
}

function buildSpeakerRows(items: SpeakerOrderItem[], currentOrder: number): SpeakerRow[] {
  return [...items]
    .sort((left, right) => left.order - right.order)
    .map((item) => {
      const status =
        item.order === currentOrder
          ? 'speaking'
          : item.order < currentOrder
            ? 'completed'
            : 'waiting';

      return {
        ...item,
        status,
      };
    });
}

export function DiscussionLivePage() {
  const { roomId } = useParams<{ roomId: string }>();
  const { user } = useCurrentUser();
  const [currentOrder, setCurrentOrder] = useState(3);
  const [isRequestingHelp, setIsRequestingHelp] = useState(false);
  const [helpNotice, setHelpNotice] = useState('');
  const [helpError, setHelpError] = useState(false);

  const speakerRows = useMemo(
    () => buildSpeakerRows(MOCK_SPEAKER_ORDER, currentOrder),
    [currentOrder],
  );
  const currentSpeaker =
    speakerRows.find((speaker) => speaker.status === 'speaking') ?? speakerRows[0];
  const completedCount = speakerRows.filter((speaker) => speaker.status === 'completed').length;

  const handleNextSpeaker = () => {
    setCurrentOrder((order) => (order >= speakerRows.length ? 1 : order + 1));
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

  return (
    <Page>
      <AppHeader
        title="토론 진행"
        role={user.role}
        avatarSrc={getAvatarSrc(user.profileImageId)}
        avatarAlt={user.name}
      />
      <Main>
        <LivePanel size="lg">
          <Stage>
            <StageHeader>
              <StatusBadge status="inProgress" tone="solid" />
              <RoomChip>{roomId ?? 'mock-room'}</RoomChip>
            </StageHeader>
            <Title>일회용품 금지 토론</Title>
            <Topic>교실에서 일회용품 사용을 금지해야 한다</Topic>
            <SpeakerCard $side={currentSpeaker.side}>
              <SpeakerLabel $side={currentSpeaker.side}>
                {currentSpeaker.order}번째 발언 · {currentSpeaker.speechLabel}
              </SpeakerLabel>
              <SpeakerInfo>
                <CurrentAvatar
                  src={getMockAvatarSrc(currentSpeaker.avatarId)}
                  alt=""
                  $side={currentSpeaker.side}
                />
                <SpeakerNameGroup>
                  <SpeakerName $side={currentSpeaker.side}>{currentSpeaker.name}</SpeakerName>
                  <SpeakerMeta>
                    {getSideLabel(currentSpeaker.side)} · 부여 시간{' '}
                    {formatSeconds(currentSpeaker.allocatedSeconds)}
                  </SpeakerMeta>
                </SpeakerNameGroup>
              </SpeakerInfo>
            </SpeakerCard>
            <StageActions>
              {user.role === 'student' && (
                <Button
                  size="sm"
                  variant="danger"
                  disabled={isRequestingHelp}
                  onClick={() => void requestTeacherHelp()}
                >
                  {isRequestingHelp ? '호출 중…' : '선생님 호출'}
                </Button>
              )}
              <Button size="sm" variant="secondary" onClick={handleNextSpeaker}>
                다음 발언
              </Button>
              <Button size="sm" variant="outline" disabled>
                {completedCount}/{speakerRows.length} 완료
              </Button>
              {helpNotice && <HelpNotice $error={helpError}>{helpNotice}</HelpNotice>}
            </StageActions>
          </Stage>
          <SidePanel>
            <SideCard size="md">
              <PanelTitleRow>
                <SideTitle>참여자 발언 순서</SideTitle>
                <CountText>{speakerRows.length}명</CountText>
              </PanelTitleRow>
              <SpeakerList aria-live="polite">
                {speakerRows.map((speaker) => {
                  const completed = speaker.status === 'completed';
                  const speaking = speaker.status === 'speaking';

                  return (
                    <SpeakerRow key={speaker.id} $side={speaker.side} $status={speaker.status}>
                      <OrderNo $side={speaker.side} $status={speaker.status}>
                        {speaker.order}
                      </OrderNo>
                      <PersonBlock>
                        <PersonAvatar
                          src={getMockAvatarSrc(speaker.avatarId)}
                          alt=""
                          $muted={completed}
                        />
                        <PersonText>
                          <PersonName $completed={completed}>{speaker.name}</PersonName>
                          <SpeechLabel>{speaker.speechLabel}</SpeechLabel>
                        </PersonText>
                      </PersonBlock>
                      <RowMeta>
                        <SideTag $side={speaker.side} $completed={completed}>
                          {getSideLabel(speaker.side)}
                        </SideTag>
                        <TimeText $active={speaking} $side={speaker.side}>
                          {formatSeconds(speaker.allocatedSeconds)}
                        </TimeText>
                        <StateText $side={speaker.side} $status={speaker.status}>
                          {getStatusLabel(speaker.status)}
                        </StateText>
                      </RowMeta>
                    </SpeakerRow>
                  );
                })}
              </SpeakerList>
            </SideCard>
          </SidePanel>
        </LivePanel>
      </Main>
    </Page>
  );
}
