import { lazy, Suspense, useState } from 'react';
import { Route, Routes, useNavigate } from 'react-router-dom';
import styled from 'styled-components';
import { AppHeader } from './components/AppHeader';
import { Button } from './components/Button';
import { RequireAuth, RequireLoggedIn, RootRoute } from './components/RouteGuards';
import { StatusBadge } from './components/StatusBadge';
import { Modal } from './components/Modal';
import { Input } from './components/Input';
import { Card } from './components/Card';
import { AVATARS } from './constants/avatars';
import { useCurrentUser } from './hooks/useCurrentUser';
import { theme } from './styles/theme';

const DebateRoomRuntimeProvider = lazy(() =>
  import('./hooks/DebateRoomRuntimeProvider').then((m) => ({
    default: m.DebateRoomRuntimeProvider,
  })),
);
const DiscussionRoomCreatePage = lazy(() =>
  import('./pages/DiscussionRoomCreatePage').then((m) => ({ default: m.DiscussionRoomCreatePage })),
);
const DiscussionDeviceCheckPage = lazy(() =>
  import('./pages/DiscussionDeviceCheckPage').then((m) => ({
    default: m.DiscussionDeviceCheckPage,
  })),
);
const DiscussionLivePage = lazy(() =>
  import('./pages/DiscussionLivePage').then((m) => ({ default: m.DiscussionLivePage })),
);
const DiscussionLobbyPage = lazy(() =>
  import('./pages/DiscussionLobbyPage').then((m) => ({ default: m.DiscussionLobbyPage })),
);
const GroupEmptyStatePage = lazy(() =>
  import('./pages/GroupEmptyStatePage').then((m) => ({ default: m.GroupEmptyStatePage })),
);
const IntroPage = lazy(() => import('./pages/IntroPage').then((m) => ({ default: m.IntroPage })));
const KakaoCallbackPage = lazy(() =>
  import('./pages/KakaoCallbackPage').then((m) => ({ default: m.KakaoCallbackPage })),
);
const LoginPage = lazy(() => import('./pages/LoginPage').then((m) => ({ default: m.LoginPage })));
const MainPage = lazy(() => import('./pages/MainPage').then((m) => ({ default: m.MainPage })));
const OnboardingPage = lazy(() =>
  import('./pages/OnboardingPage').then((m) => ({ default: m.OnboardingPage })),
);
const LiveKitDevPage = lazy(() =>
  import('./pages/LiveKitDevPage').then((m) => ({ default: m.LiveKitDevPage })),
);
const MyPage = lazy(() => import('./pages/MyPage').then((m) => ({ default: m.MyPage })));
const ResultPage = lazy(() =>
  import('./pages/ResultPage').then((m) => ({ default: m.ResultPage })),
);
const TeamResultPage = lazy(() =>
  import('./pages/TeamResultPage').then((m) => ({ default: m.TeamResultPage })),
);
const TeacherDashboardPage = lazy(() =>
  import('./pages/TeacherDashboardPage').then((m) => ({ default: m.TeacherDashboardPage })),
);

const Container = styled.main`
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing.lg};
  min-height: 100svh;
  text-align: center;
`;

const Title = styled.h1`
  font-size: ${({ theme }) => theme.fontSizes['4xl']};
  color: ${({ theme }) => theme.colors.text};
`;

const AvatarRow = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const AvatarPreview = styled.img`
  width: 44px;
  height: 44px;
  border-radius: ${({ theme }) => theme.radii.full};
  object-fit: cover;
`;

const ButtonRow = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const FormRow = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
  width: 100%;
  max-width: 300px;
`;

const RoomGrid = styled.div`
  display: flex;
  flex-wrap: wrap;
  gap: ${({ theme }) => theme.spacing.lg};
  width: 100%;
  max-width: 700px;
`;

const RoomCard = styled(Card)`
  flex: 1;
  min-width: 260px;
  text-align: left;
`;

const RoomHeader = styled.div`
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const RoomIcon = styled.div<{ $bg: string }>`
  width: 44px;
  height: 44px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 13px;
  background: ${({ $bg }) => $bg};
  font-size: ${({ theme }) => theme.fontSizes.xl};
`;

const RoomTitle = styled.div`
  margin: ${({ theme }) => theme.spacing.sm} 0 ${({ theme }) => theme.spacing['2xs']};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const RoomCreator = styled.span`
  font-weight: ${({ theme }) => theme.fontWeights.regular};
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const RoomTopic = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.md};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const RoomTags = styled.div`
  display: flex;
  flex-wrap: wrap;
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

const SpectateButton = styled(Button)`
  border-color: ${({ theme }) => theme.colors.accent};
  color: ${({ theme }) => theme.colors.accentHover};
`;

const ModalTitle = styled.h2`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const ModalBody = styled.p`
  color: ${({ theme }) => theme.colors.textMuted};
  margin-bottom: ${({ theme }) => theme.spacing.lg};
`;

function ComponentShowcase() {
  const navigate = useNavigate();
  const { user, setRole } = useCurrentUser();
  const [count, setCount] = useState(0);
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [name, setName] = useState('');
  const [code, setCode] = useState('');

  return (
    <>
      <AppHeader
        title="말해봄"
        role="teacher"
        notificationCount={3}
        avatarSrc={AVATARS[0].icon}
        avatarAlt={AVATARS[0].label}
      />
      <AppHeader
        title="말해봄 (학생)"
        role="student"
        avatarSrc={AVATARS[1].icon}
        avatarAlt={AVATARS[1].label}
      />
      <Container>
        <Title>frontend 세팅 완료</Title>
        <AvatarRow>
          {AVATARS.map((avatar) => (
            <AvatarPreview key={avatar.id} src={avatar.icon} alt={avatar.label} />
          ))}
        </AvatarRow>
        <ButtonRow>
          <Button variant="primary" onClick={() => setCount((c) => c + 1)}>
            count is {count}
          </Button>
          <Button variant="secondary">보조</Button>
          <Button variant="outline">아웃라인</Button>
          <Button variant="danger">삭제</Button>
        </ButtonRow>
        <ButtonRow>
          <Button size="sm">Small</Button>
          <Button size="md">Medium</Button>
          <Button size="lg">Large</Button>
          <Button disabled>비활성</Button>
        </ButtonRow>
        <ButtonRow>
          <StatusBadge status="waiting" />
          <StatusBadge status="inProgress" />
          <StatusBadge status="completed" />
        </ButtonRow>
        <Button onClick={() => setIsModalOpen(true)}>모달 열기</Button>
        <ButtonRow>
          <Button variant="outline" onClick={() => navigate('/groups')}>
            그룹 빈 상태 ({user.role === 'teacher' ? '선생님' : '학생'} 계정으로 확인 중)
          </Button>
          <Button
            variant="outline"
            onClick={() => setRole(user.role === 'teacher' ? 'student' : 'teacher')}
          >
            {user.role === 'teacher' ? '학생 계정으로 전환' : '선생님 계정으로 전환'}
          </Button>
        </ButtonRow>
        <FormRow>
          <Input
            label="실명"
            placeholder="이름을 입력해 주세요"
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
          <Input
            label="교사 인증 코드"
            placeholder="예: AB39"
            value={code}
            onChange={(e) => setCode(e.target.value)}
            error={code.length > 0 && code !== 'AB39'}
            helperText={
              code.length === 0
                ? undefined
                : code === 'AB39'
                  ? '인증되었어요'
                  : '코드를 다시 확인해 주세요'
            }
          />
          <Input placeholder="비활성 입력" disabled />
        </FormRow>
        <RoomGrid>
          <RoomCard size="lg" borderColor={theme.colors.secondary}>
            <RoomHeader>
              <RoomIcon $bg="#DCF0B8">♻️</RoomIcon>
              <StatusBadge status="waiting" tone="solid" />
            </RoomHeader>
            <RoomTitle>
              4학년 2반 1조 <RoomCreator>(박서준)</RoomCreator>
            </RoomTitle>
            <RoomTopic>교실에서 일회용품을 금지해야 한다</RoomTopic>
            <RoomTags>
              <RoomTag>칼 포퍼 토론</RoomTag>
              <RoomTag>4/8</RoomTag>
              <RoomTag>관전 1</RoomTag>
            </RoomTags>
            <Button
              variant="secondary"
              fullWidth
              onClick={() => navigate('/rooms/mock-room/device-check')}
            >
              입장하기 →
            </Button>
          </RoomCard>
          <RoomCard size="lg" borderColor={theme.colors.accent}>
            <RoomHeader>
              <RoomIcon $bg="#FFD3A6">📱</RoomIcon>
              <StatusBadge status="inProgress" tone="solid" />
            </RoomHeader>
            <RoomTitle>
              4학년 2반 3조 <RoomCreator>(김도윤)</RoomCreator>
            </RoomTitle>
            <RoomTopic>교실에서 스마트폰을 허용해야 한다</RoomTopic>
            <RoomTags>
              <RoomTag>링컨-더글러스 토론</RoomTag>
              <RoomTag>8/8</RoomTag>
              <RoomTag>관전 3</RoomTag>
            </RoomTags>
            <SpectateButton variant="outline" fullWidth>
              관전하기
            </SpectateButton>
          </RoomCard>
        </RoomGrid>
      </Container>
      <Modal isOpen={isModalOpen} onClose={() => setIsModalOpen(false)} maxWidth="360px">
        <ModalTitle>호출 알림</ModalTitle>
        <ModalBody>테스트용 모달 내용입니다.</ModalBody>
        <Button onClick={() => setIsModalOpen(false)}>닫기</Button>
      </Modal>
    </>
  );
}

function App() {
  return (
    <Suspense fallback={null}>
      <Routes>
        <Route path="/" element={<RootRoute intro={<IntroPage />} main={<MainPage />} />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/oauth/kakao/callback" element={<KakaoCallbackPage />} />
        <Route
          path="/onboarding"
          element={
            <RequireLoggedIn>
              <OnboardingPage />
            </RequireLoggedIn>
          }
        />
        {/* 컴포넌트 개발용 쇼케이스 페이지. 실제 화면 흐름에는 포함되지 않는다. */}
        <Route path="/dev/showcase" element={<ComponentShowcase />} />
        <Route path="/dev/livekit" element={<LiveKitDevPage />} />
        <Route
          path="/mypage"
          element={
            <RequireAuth>
              <MyPage />
            </RequireAuth>
          }
        />
        <Route
          path="/mypage/result/:discussionId"
          element={
            <RequireAuth>
              <ResultPage />
            </RequireAuth>
          }
        />
        <Route
          path="/teacher/mypage"
          element={
            <RequireAuth>
              <TeacherDashboardPage />
            </RequireAuth>
          }
        />
        <Route
          path="/teacher/mypage/result/:discussionId"
          element={
            <RequireAuth>
              <ResultPage role="teacher" />
            </RequireAuth>
          }
        />
        <Route
          path="/teacher/rooms/new"
          element={
            <RequireAuth>
              <DiscussionRoomCreatePage />
            </RequireAuth>
          }
        />
        <Route
          path="/rooms/new"
          element={
            <RequireAuth>
              <DiscussionRoomCreatePage />
            </RequireAuth>
          }
        />
        <Route
          path="/groups"
          element={
            <RequireAuth>
              <GroupEmptyStatePage />
            </RequireAuth>
          }
        />
        <Route
          path="/rooms/:roomId/device-check"
          element={
            <RequireAuth>
              <DiscussionDeviceCheckPage />
            </RequireAuth>
          }
        />
        <Route
          path="/rooms/:roomId"
          element={
            <RequireAuth>
              <DebateRoomRuntimeProvider />
            </RequireAuth>
          }
        >
          <Route path="lobby" element={<DiscussionLobbyPage />} />
          <Route path="debate" element={<DiscussionLivePage />} />
        </Route>
        {/* 토론 종료 직후 뜨는 화면: 참여자는 다음(개인 평가)으로, 선생님·관전자는 팀 결과만 보고 방 목록으로 나간다 */}
        <Route
          path="/rooms/:roomId/result"
          element={
            <RequireAuth>
              <TeamResultPage />
            </RequireAuth>
          }
        />
        <Route
          path="/teacher/rooms/:roomId/result"
          element={
            <RequireAuth>
              <TeamResultPage role="teacher" />
            </RequireAuth>
          }
        />
        {/* 팀 평가 결과의 "다음 페이지"로 넘어오는 개인 결과 화면. 마이페이지 기록에서 보는
          것과 같은 ResultPage를 그대로 재사용하되, /mypage 하위가 아닌 이 흐름 전용 경로로 둔다. */}
        <Route
          path="/rooms/:discussionId/result/me"
          element={
            <RequireAuth>
              <ResultPage />
            </RequireAuth>
          }
        />
      </Routes>
    </Suspense>
  );
}

export default App;
