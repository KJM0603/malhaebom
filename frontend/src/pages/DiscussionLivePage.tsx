import { useParams } from 'react-router-dom';
import styled from 'styled-components';
import { AppHeader } from '../components/AppHeader';
import { Card } from '../components/Card';
import { StatusBadge } from '../components/StatusBadge';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { findAvatarByProfileImageId } from '../constants/avatars';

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
  grid-template-columns: minmax(0, 1fr) 280px;
  gap: ${({ theme }) => theme.spacing.xl};
  background: ${({ theme }) => theme.colors.backwhite};

  @media (max-width: 760px) {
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

const Title = styled.h1`
  margin: 0;
  font-size: ${({ theme }) => theme.fontSizes['3xl']};
`;

const Topic = styled.p`
  max-width: 520px;
  margin: 0;
  color: #c9bca6;
  font-size: ${({ theme }) => theme.fontSizes.md};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const SpeakerCard = styled.div`
  margin-top: ${({ theme }) => theme.spacing.lg};
  border: 1px solid rgba(255, 197, 49, 0.32);
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.lg};
  background: rgba(255, 197, 49, 0.1);
`;

const SpeakerLabel = styled.div`
  color: #ffd9a8;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const SpeakerName = styled.div`
  margin-top: ${({ theme }) => theme.spacing.xs};
  color: ${({ theme }) => theme.colors.accent};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const SidePanel = styled.aside`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
`;

const SideTitle = styled.h2`
  margin: 0;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const SideText = styled.p`
  margin: 0;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

function getAvatarSrc(profileImageId: number) {
  return findAvatarByProfileImageId(profileImageId).icon;
}

export function DiscussionLivePage() {
  const { roomId } = useParams<{ roomId: string }>();
  const { user } = useCurrentUser();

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
            <StatusBadge status="inProgress" tone="solid" />
            <Title>일회용품 금지 토론</Title>
            <Topic>교실에서 일회용품 사용을 금지해야 한다</Topic>
            <SpeakerCard>
              <SpeakerLabel>첫 번째 발언</SpeakerLabel>
              <SpeakerName>{user.name} 준비 완료</SpeakerName>
            </SpeakerCard>
          </Stage>
          <SidePanel>
            <Card size="md">
              <SideTitle>토론방</SideTitle>
              <SideText>{roomId ?? 'mock-room'}</SideText>
            </Card>
            <Card size="md">
              <SideTitle>연동 예정</SideTitle>
              <SideText>
                이 화면은 카운트다운 이후 진입 확인용 임시 화면입니다. 실제 발언 순서, WebRTC,
                타이머는 백엔드 실시간 이벤트와 연결하면서 교체합니다.
              </SideText>
            </Card>
          </SidePanel>
        </LivePanel>
      </Main>
    </Page>
  );
}
