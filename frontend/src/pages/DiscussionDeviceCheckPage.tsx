import { useEffect, useRef } from 'react';
import { useLocation, useNavigate, useParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { useMediaDeviceCheck } from '../hooks/useMediaDeviceCheck';
import { findAvatarByProfileImageId } from '../constants/avatars';

const Page = styled.div`
  min-height: 100svh;
  background: ${({ theme }) => theme.colors.background};
`;

const Main = styled.main`
  width: min(1040px, calc(100% - 48px));
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing['3xl']} 0;
  display: grid;
  grid-template-columns: minmax(0, 1.25fr) 340px;
  gap: ${({ theme }) => theme.spacing.lg};
  align-items: stretch;

  @media (max-width: 860px) {
    grid-template-columns: 1fr;
  }
`;

const PreviewCard = styled(Card)`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.lg};
  background: #fffbf3;
`;

const SideCard = styled(Card)`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.lg};
  background: ${({ theme }) => theme.colors.backwhite};
`;

const TitleGroup = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.xs};
`;

const Title = styled.h1`
  margin: 0;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes['3xl']};
`;

const Description = styled.p`
  margin: 0;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const VideoFrame = styled.div`
  position: relative;
  aspect-ratio: 16 / 9;
  overflow: hidden;
  border: 1px solid ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.lg};
  background: ${({ theme }) => theme.colors.text};
`;

const PreviewVideo = styled.video<{ $hidden: boolean }>`
  width: 100%;
  height: 100%;
  object-fit: cover;
  transform: scaleX(-1);
  opacity: ${({ $hidden }) => ($hidden ? 0 : 1)};
`;

const VideoFallback = styled.div`
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: ${({ theme }) => theme.spacing.xl};
  color: ${({ theme }) => theme.colors.white};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.lg};
  text-align: center;
`;

const ControlRow = styled.div`
  display: flex;
  flex-wrap: wrap;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const MeterGroup = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const MeterHeader = styled.div`
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const MeterTrack = styled.div`
  height: 16px;
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
`;

const MeterFill = styled.div<{ $level: number; $active: boolean }>`
  width: ${({ $level }) => $level}%;
  height: 100%;
  border-radius: inherit;
  background: ${({ $active, theme }) => ($active ? theme.colors.secondary : theme.colors.textSubtle)};
  transition: width ${({ theme }) => theme.transitions.fast};
`;

const StatusBox = styled.div<{ $tone: 'ready' | 'waiting' | 'error' }>`
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.md};
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};

  ${({ $tone, theme }) =>
    $tone === 'ready' &&
    css`
      background: ${theme.colors.secondaryLight};
      border: 1px solid ${theme.colors.secondary};
    `}

  ${({ $tone, theme }) =>
    $tone === 'waiting' &&
    css`
      background: ${theme.colors.accentLight};
      border: 1px solid ${theme.colors.accent};
    `}

  ${({ $tone, theme }) =>
    $tone === 'error' &&
    css`
      background: ${theme.colors.dangerLight};
      border: 1px solid ${theme.colors.danger};
    `}
`;

const CheckList = styled.ul`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const CheckItem = styled.li<{ $done: boolean }>`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  color: ${({ $done, theme }) => ($done ? theme.colors.secondaryPressed : theme.colors.textMuted)};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const Dot = styled.span<{ $done: boolean }>`
  width: 10px;
  height: 10px;
  flex: none;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ $done, theme }) => ($done ? theme.colors.secondary : theme.colors.borderStrong)};
`;

const ActionStack = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
`;

function getAvatarSrc(profileImageId: number) {
  return findAvatarByProfileImageId(profileImageId).icon;
}

export function DiscussionDeviceCheckPage() {
  const navigate = useNavigate();
  const location = useLocation();
  const { roomId = 'mock-room' } = useParams<{ roomId: string }>();
  const { user } = useCurrentUser();
  const routeState = location.state as {
    roomName?: string | null;
    debateTopic?: string | null;
  } | null;
  const videoRef = useRef<HTMLVideoElement>(null);
  const {
    status,
    stream,
    cameraEnabled,
    microphoneEnabled,
    micLevel,
    message,
    isChecking,
    isReady,
    requestDevices,
    toggleCamera,
    toggleMicrophone,
    cleanup,
  } = useMediaDeviceCheck();

  const hasError = status === 'denied' || status === 'unavailable' || status === 'error';
  const statusTone = isReady ? 'ready' : hasError ? 'error' : 'waiting';

  useEffect(() => {
    void requestDevices();
  }, [requestDevices]);

  useEffect(() => {
    if (!videoRef.current) {
      return;
    }

    videoRef.current.srcObject = stream;
  }, [stream]);

  const enterLobby = () => {
    window.sessionStorage.setItem(`room:${roomId}:device-check`, 'complete');
    if (routeState) {
      window.sessionStorage.setItem(`room:${roomId}:meta`, JSON.stringify(routeState));
    }
    cleanup();
    navigate(`/rooms/${roomId}/lobby`, { state: routeState ?? undefined });
  };

  return (
    <Page>
      <AppHeader
        title="입장 전 장치 확인"
        role={user.role}
        avatarSrc={getAvatarSrc(user.profileImageId)}
        avatarAlt={user.name}
      />
      <Main>
        <PreviewCard size="lg">
          <TitleGroup>
            <Title>카메라와 마이크를 확인해 주세요</Title>
            <Description>
              대기방에 들어가기 전에 내 화면과 목소리가 정상적으로 잡히는지 확인합니다.
            </Description>
          </TitleGroup>

          <VideoFrame>
            <PreviewVideo
              ref={videoRef}
              $hidden={!isReady || !cameraEnabled}
              autoPlay
              muted
              playsInline
            />
            {(!isReady || !cameraEnabled) && (
              <VideoFallback>
                {isChecking
                  ? '권한을 기다리는 중이에요'
                  : cameraEnabled
                    ? '카메라 미리보기가 여기에 표시돼요'
                    : '카메라가 꺼져 있어요'}
              </VideoFallback>
            )}
          </VideoFrame>

          <MeterGroup>
            <MeterHeader>
              <span>마이크 입력</span>
              <span>{microphoneEnabled ? `${micLevel}%` : '꺼짐'}</span>
            </MeterHeader>
            <MeterTrack aria-label="마이크 입력 크기">
              <MeterFill $level={microphoneEnabled ? micLevel : 0} $active={microphoneEnabled} />
            </MeterTrack>
          </MeterGroup>

          <ControlRow>
            <Button variant="outline" disabled={!isReady} onClick={toggleCamera}>
              {cameraEnabled ? '카메라 끄기' : '카메라 켜기'}
            </Button>
            <Button variant="outline" disabled={!isReady} onClick={toggleMicrophone}>
              {microphoneEnabled ? '마이크 끄기' : '마이크 켜기'}
            </Button>
            <Button variant="secondary" disabled={isChecking} onClick={() => void requestDevices()}>
              다시 확인
            </Button>
          </ControlRow>
        </PreviewCard>

        <SideCard size="lg">
          <TitleGroup>
            <Title>확인 상태</Title>
            <Description>권한을 허용한 뒤 미리보기를 확인해 주세요.</Description>
          </TitleGroup>

          <StatusBox $tone={statusTone}>{message}</StatusBox>

          <CheckList>
            <CheckItem $done={isReady}>
              <Dot $done={isReady} />
              카메라 권한 확인
            </CheckItem>
            <CheckItem $done={isReady}>
              <Dot $done={isReady} />
              마이크 권한 확인
            </CheckItem>
            <CheckItem $done={isReady}>
              <Dot $done={isReady} />
              대기방 입장 준비
            </CheckItem>
          </CheckList>

          <ActionStack>
            <Button variant="primary" size="lg" disabled={!isReady} onClick={enterLobby}>
              대기방 입장
            </Button>
            <Button variant="outline" onClick={() => navigate('/')}>
              방 목록으로 돌아가기
            </Button>
          </ActionStack>
        </SideCard>
      </Main>
    </Page>
  );
}
