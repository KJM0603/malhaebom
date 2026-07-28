import { useState } from 'react';
import styled, { css } from 'styled-components';
import { AppHeader } from '../components/AppHeader';
import { AVATARS } from '../constants/avatars';

type TeacherTab = 'mypage' | 'rooms' | 'students' | 'stats';

const TAB_LABEL: Record<TeacherTab, string> = {
  mypage: '마이페이지',
  rooms: '토론방',
  students: '학생 관리',
  stats: '통계',
};

const PLACEHOLDER_LABEL: Record<TeacherTab, string> = {
  mypage: '마이페이지',
  rooms: '토론방 관리',
  students: '학생 관리',
  stats: '통계',
};

const TabBar = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
  padding: ${({ theme }) => theme.spacing.lg} 28px 0;
`;

const TabButton = styled.button<{ $active: boolean }>`
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.md} ${({ theme }) => theme.radii.md} 0 0;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  ${({ $active, theme }) =>
    $active
      ? css`
          background: ${theme.colors.backwhite};
          border: 1px solid ${theme.colors.surfaceMuted};
          border-bottom: none;
          color: ${theme.colors.primary};
        `
      : css`
          background: transparent;
          border: 1px solid transparent;
          color: ${theme.colors.textMuted};

          &:hover {
            color: ${theme.colors.text};
          }
        `}
`;

const Container = styled.main`
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 50svh;
  border-top: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.textMuted};
`;

export function TeacherDashboardPage() {
  const [tab, setTab] = useState<TeacherTab>('mypage');

  return (
    <>
      <AppHeader
        title="마이페이지"
        role="teacher"
        avatarSrc={AVATARS[0].icon}
        avatarAlt={AVATARS[0].label}
        notificationCount={3}
      />
      <TabBar>
        {(Object.keys(TAB_LABEL) as TeacherTab[]).map((key) => (
          <TabButton key={key} type="button" $active={tab === key} onClick={() => setTab(key)}>
            {TAB_LABEL[key]}
          </TabButton>
        ))}
      </TabBar>
      <Container>{PLACEHOLDER_LABEL[tab]} 화면은 아직 구현되지 않았어요.</Container>
    </>
  );
}
