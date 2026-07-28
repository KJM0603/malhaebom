import styled from 'styled-components';
import { AppHeader } from '../components/AppHeader';
import { AVATARS } from '../constants/avatars';

const Container = styled.main`
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 60svh;
  color: ${({ theme }) => theme.colors.textMuted};
`;

export function MyPage() {
  return (
    <>
      <AppHeader
        title="마이페이지"
        role="student"
        avatarSrc={AVATARS[1].icon}
        avatarAlt={AVATARS[1].label}
      />
      <Container>마이페이지 화면은 아직 구현되지 않았어요.</Container>
    </>
  );
}
