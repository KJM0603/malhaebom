import { useState } from 'react';
import styled from 'styled-components';

const Container = styled.main`
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
  min-height: 100svh;
  text-align: center;
`;

const Title = styled.h1`
  font-size: ${({ theme }) => theme.fontSizes.xl};
  color: ${({ theme }) => theme.colors.text};
`;

const Counter = styled.button`
  font-size: ${({ theme }) => theme.fontSizes.md};
  padding: 8px 16px;
  border-radius: 8px;
  border: 1px solid ${({ theme }) => theme.colors.border};
  background: ${({ theme }) => theme.colors.primary};
  color: #fff;
  cursor: pointer;
`;

function App() {
  const [count, setCount] = useState(0);

  return (
    <Container>
      <Title>frontend 세팅 완료</Title>
      <Counter type="button" onClick={() => setCount((c) => c + 1)}>
        count is {count}
      </Counter>
    </Container>
  );
}

export default App;
