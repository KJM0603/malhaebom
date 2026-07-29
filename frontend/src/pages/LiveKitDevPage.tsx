import { useEffect, useRef, useState } from 'react';
import { LocalTrack, RemoteTrack, Room, RoomEvent, type RemoteParticipant } from 'livekit-client';
import styled from 'styled-components';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { Input } from '../components/Input';
import { requestLiveKitToken, type LiveKitParticipantType } from '../api/livekit';

type ConnectionStatus = 'disconnected' | 'connecting' | 'connected' | 'error';

interface RemoteTrackEntry {
  id: string;
  identity: string;
  track: RemoteTrack;
}

const Page = styled.div`
  min-height: 100svh;
  background: ${({ theme }) => theme.colors.background};
`;

const Main = styled.main`
  width: min(calc(100% - 48px), 1100px);
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing['3xl']} 0;
`;

const Title = styled.h1`
  margin: 0 0 ${({ theme }) => theme.spacing.sm};
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes['3xl']};
`;

const Description = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.xl};
  color: ${({ theme }) => theme.colors.textMuted};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const Layout = styled.div`
  display: grid;
  grid-template-columns: 300px minmax(0, 1fr);
  gap: ${({ theme }) => theme.spacing.lg};

  @media (max-width: 780px) {
    grid-template-columns: 1fr;
  }
`;

const Form = styled(Card)`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
  align-self: start;
`;

const SelectLabel = styled.label`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.xs};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const Select = styled.select`
  box-sizing: border-box;
  width: 100%;
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border: 2px solid ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.md};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.text};
  font: inherit;
`;

const ActionRow = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const Status = styled.p<{ $error?: boolean }>`
  margin: 0;
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.textMuted)};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
  overflow-wrap: anywhere;
`;

const Stage = styled(Card)`
  min-height: 520px;
`;

const StageHeader = styled.div`
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const StageTitle = styled.h2`
  margin: 0;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.xl};
`;

const RoomInfo = styled.span`
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const TrackGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: ${({ theme }) => theme.spacing.md};
`;

const TrackCard = styled.div`
  min-height: 180px;
  overflow: hidden;
  border-radius: ${({ theme }) => theme.radii.lg};
  background: #241f16;
`;

const TrackLabel = styled.p`
  margin: 0;
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  color: ${({ theme }) => theme.colors.white};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const TrackContainer = styled.div`
  min-height: 140px;

  video {
    display: block;
    width: 100%;
    min-height: 140px;
    object-fit: cover;
  }

  audio {
    width: 100%;
    margin: 48px 0;
  }
`;

function TrackView({ track }: { track: LocalTrack | RemoteTrack }) {
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) {
      return;
    }

    const element = track.attach();
    element.autoplay = true;
    if (element instanceof HTMLVideoElement) {
      element.playsInline = true;
    }
    container.appendChild(element);

    return () => {
      track.detach(element);
      element.remove();
    };
  }, [track]);

  return <TrackContainer ref={containerRef} />;
}

export function LiveKitDevPage() {
  const [roomId, setRoomId] = useState('1');
  const [userId, setUserId] = useState('1');
  const [participantType, setParticipantType] = useState<LiveKitParticipantType>('PARTICIPANT');
  const [status, setStatus] = useState<ConnectionStatus>('disconnected');
  const [roomName, setRoomName] = useState('');
  const [localTracks, setLocalTracks] = useState<LocalTrack[]>([]);
  const [remoteTracks, setRemoteTracks] = useState<RemoteTrackEntry[]>([]);
  const [errorMessage, setErrorMessage] = useState('');
  const roomRef = useRef<Room | null>(null);

  const disconnectRoom = async () => {
    const room = roomRef.current;
    roomRef.current = null;
    if (room) {
      await room.disconnect();
    }
    setLocalTracks([]);
    setRemoteTracks([]);
    setRoomName('');
    setStatus('disconnected');
  };

  useEffect(() => {
    return () => {
      const room = roomRef.current;
      if (room) {
        void room.disconnect();
      }
    };
  }, []);

  const connectRoom = async () => {
    const parsedRoomId = Number(roomId);
    const parsedUserId = Number(userId);

    if (!Number.isInteger(parsedRoomId) || parsedRoomId <= 0) {
      setErrorMessage('방 ID는 양의 정수여야 합니다.');
      return;
    }
    if (!Number.isInteger(parsedUserId) || parsedUserId <= 0) {
      setErrorMessage('사용자 ID는 양의 정수여야 합니다.');
      return;
    }

    setErrorMessage('');
    setStatus('connecting');

    try {
      await disconnectRoom();
      const tokenData = await requestLiveKitToken(parsedRoomId, parsedUserId, participantType);
      const room = new Room({ adaptiveStream: true, dynacast: true });
      roomRef.current = room;

      room.on(RoomEvent.Connected, () => setStatus('connected'));
      room.on(RoomEvent.Disconnected, () => {
        setStatus('disconnected');
        setLocalTracks([]);
        setRemoteTracks([]);
      });
      room.on(RoomEvent.TrackSubscribed, (track, publication, participant: RemoteParticipant) => {
        setRemoteTracks((previous) => [
          ...previous,
          {
            id: `${participant.identity}-${publication.trackSid}`,
            identity: participant.identity,
            track,
          },
        ]);
      });
      room.on(
        RoomEvent.TrackUnsubscribed,
        (_track, publication, participant: RemoteParticipant) => {
          const trackId = `${participant.identity}-${publication.trackSid}`;
          setRemoteTracks((previous) => previous.filter((entry) => entry.id !== trackId));
        },
      );

      await room.connect(tokenData.serverUrl, tokenData.token);

      if (participantType === 'PARTICIPANT') {
        await room.localParticipant.enableCameraAndMicrophone();
        const tracks = Array.from(room.localParticipant.trackPublications.values())
          .map((publication) => publication.track)
          .filter((track): track is LocalTrack => track instanceof LocalTrack);
        setLocalTracks(tracks);
      }

      setRoomName(tokenData.roomName);
    } catch (error) {
      const room = roomRef.current;
      roomRef.current = null;
      if (room) {
        await room.disconnect();
      }
      setStatus('error');
      setErrorMessage(error instanceof Error ? error.message : 'LiveKit 연결에 실패했습니다.');
    }
  };

  const isConnected = status === 'connected' || status === 'connecting';

  return (
    <Page>
      <AppHeader title="LiveKit 개발 테스트" role="student" />
      <Main>
        <Title>LiveKit 직접 연결 테스트</Title>
        <Description>
          Backend에서 개발용 토큰을 발급받아 로컬 LiveKit 방에 접속합니다. 같은 방 ID로 두 탭을 열어
          음성과 영상을 확인할 수 있습니다.
        </Description>
        <Layout>
          <Form size="md">
            <Input
              label="토론방 ID"
              type="number"
              min={1}
              value={roomId}
              disabled={isConnected}
              onChange={(event) => setRoomId(event.target.value)}
            />
            <Input
              label="더미 사용자 ID"
              type="number"
              min={1}
              value={userId}
              disabled={isConnected}
              onChange={(event) => setUserId(event.target.value)}
            />
            <SelectLabel>
              접속 유형
              <Select
                value={participantType}
                disabled={isConnected}
                onChange={(event) =>
                  setParticipantType(event.target.value as LiveKitParticipantType)
                }
              >
                <option value="PARTICIPANT">참여자</option>
                <option value="SPECTATOR">관전자</option>
              </Select>
            </SelectLabel>
            <ActionRow>
              <Button fullWidth disabled={isConnected} onClick={() => void connectRoom()}>
                {status === 'connecting' ? '연결 중...' : '접속'}
              </Button>
              <Button
                fullWidth
                variant="outline"
                disabled={!isConnected}
                onClick={() => void disconnectRoom()}
              >
                나가기
              </Button>
            </ActionRow>
            <Status $error={status === 'error'}>
              상태:{' '}
              {status === 'connected' ? '연결됨' : status === 'connecting' ? '연결 중' : status}
            </Status>
            {roomName && <Status>LiveKit 방: {roomName}</Status>}
            {errorMessage && <Status $error>{errorMessage}</Status>}
          </Form>

          <Stage size="lg">
            <StageHeader>
              <StageTitle>미디어</StageTitle>
              <RoomInfo>{remoteTracks.length}개 원격 track</RoomInfo>
            </StageHeader>
            <TrackGrid>
              {localTracks.map((track) => (
                <TrackCard key={`local-${track.sid}`}>
                  <TrackLabel>내 미디어</TrackLabel>
                  <TrackView track={track} />
                </TrackCard>
              ))}
              {remoteTracks.map((entry) => (
                <TrackCard key={entry.id}>
                  <TrackLabel>{entry.identity}의 미디어</TrackLabel>
                  <TrackView track={entry.track} />
                </TrackCard>
              ))}
            </TrackGrid>
          </Stage>
        </Layout>
      </Main>
    </Page>
  );
}
