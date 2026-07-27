import { useState } from 'react';
import styled from 'styled-components';
import { Header } from './components/Header';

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
        avatarEmoji="🍎"
        avatarBg="#FFD9B0"
      />
      <Header
        title="마이페이지"
        role="student"
        onBack={() => {}}
        avatarEmoji="🐻"
        avatarBg="#FFE0A6"
      />
      <Container>
        <Title>frontend 세팅 완료</Title>
        <Counter type="button" onClick={() => setCount((c) => c + 1)}>
          count is {count}
        </Counter>
      </Container>
    </>
  );
}

export default App;
