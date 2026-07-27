import { useState } from 'react';
import styled from 'styled-components';
import { Header } from './components/Header';
import { Button } from './components/Button';
import { StatusBadge } from './components/StatusBadge';
import { Modal } from './components/Modal';
import { AVATARS } from './constants/avatars';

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

function App() {
  const [count, setCount] = useState(0);
  const [isModalOpen, setIsModalOpen] = useState(false);

  return (
    <>
      <Header
        title="말해봄"
        role="teacher"
        onBack={() => {}}
        onForward={() => {}}
        notificationCount={3}
        avatarSrc={AVATARS[0].icon}
        avatarAlt={AVATARS[0].label}
      />
      <Header
        title="마이페이지"
        role="student"
        onBack={() => {}}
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
      </Container>
      <Modal isOpen={isModalOpen} onClose={() => setIsModalOpen(false)} maxWidth="360px">
        <ModalTitle>호출 알림</ModalTitle>
        <ModalBody>테스트용 모달 내용입니다.</ModalBody>
        <Button onClick={() => setIsModalOpen(false)}>닫기</Button>
      </Modal>
    </>
  );
}

export default App;
