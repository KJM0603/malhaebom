import { useState } from 'react';
import styled from 'styled-components';
import { Header } from './components/Header';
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

const Counter = styled.button`
  font-size: ${({ theme }) => theme.fontSizes.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.sm};
  border: 1px solid ${({ theme }) => theme.colors.border};
  background: ${({ theme }) => theme.colors.primary};
  color: ${({ theme }) => theme.colors.white};
  cursor: pointer;
`;

function App() {
  const [count, setCount] = useState(0);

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
        <Counter type="button" onClick={() => setCount((c) => c + 1)}>
          count is {count}
        </Counter>
      </Container>
    </>
  );
}

export default App;
