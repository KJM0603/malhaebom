import { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { ApiError } from '../api/client';
import { fetchGroupStudents, fetchManagedGroups } from '../api/group';
import { fetchGroupHelpRequests, type HelpRequestLog } from '../api/helpRequest';
import { fetchStudentProfile, type StudentProfileResponse } from '../api/student';
import { updateProfileImage, withdrawAccount } from '../api/user';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { Modal } from '../components/Modal';
import { AVATARS, findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import type { GroupStudent, GroupSummary } from '../types/group';

interface StudentCriteria {
  claim: string;
  oppose: string;
  role: string;
  clarity: string;
}

interface StudentDebate {
  debateRoomId?: number;
  groupId?: number;
  icon: string;
  title: string;
  meta: string;
}

interface StudentFeedbackPoint {
  head: string;
  text: string;
}

const FEEDBACK_HEADS = ['꾸준히 잘하는 점', '최근 달라진 점', '앞으로 더 해볼 점'];

interface Student {
  id: string;
  studentId?: number;
  groupId?: number;
  avatarId: string;
  name: string;
  count: number;
  group: string;
  criteria: StudentCriteria;
  debates: StudentDebate[];
  feedback: StudentFeedbackPoint[];
  summary: string;
}

interface CallLogEntry {
  id: string;
  avatarId: string;
  sender: string;
  reason: string;
  room: string;
  rel: string;
  daysAgo: number;
}

const STUDENTS: Student[] = [
  {
    id: 's1',
    avatarId: 'rabbit',
    name: '박지호',
    count: 5,
    group: '4학년 2반 토론반',
    criteria: { claim: '⭐⭐⭐', oppose: '⭐⭐', role: '⭐⭐', clarity: '⭐⭐⭐' },
    debates: [
      { icon: '♻️', title: '일회용품 금지 토론', meta: '찬성팀 · 6/12' },
      { icon: '📱', title: '스마트폰 사용 토론', meta: '반대팀 · 5/28' },
    ],
    feedback: [
      {
        head: '꾸준히 잘하는 점',
        text: '상대 주장을 정확히 요약한 뒤 되받아치는 순발력이 뛰어나요.',
      },
      { head: '최근 달라진 점', text: '근거를 사례와 함께 제시하는 빈도가 크게 늘었어요.' },
      { head: '앞으로 더 해볼 점', text: '팀원 발언을 이어받아 연결하면 기여도가 더 커질 거예요.' },
    ],
    summary: '다섯 번의 토론을 거치며 논증 구성 능력이 꾸준히 성장했어요.',
  },
  {
    id: 's2',
    avatarId: 'cat',
    name: '이서연',
    count: 4,
    group: '4학년 2반 토론반',
    criteria: { claim: '⭐⭐', oppose: '⭐⭐⭐', role: '⭐⭐', clarity: '⭐⭐' },
    debates: [
      { icon: '♻️', title: '일회용품 금지 토론', meta: '반대팀 · 6/12' },
      { icon: '🍔', title: '급식 잔반 토론', meta: '찬성팀 · 5/20' },
    ],
    feedback: [
      { head: '꾸준히 잘하는 점', text: '질문 의도를 정확히 파악해 침착하게 답변해요.' },
      { head: '최근 달라진 점', text: '반론의 논리적 연결이 이전보다 훨씬 탄탄해졌어요.' },
      { head: '앞으로 더 해볼 점', text: '발언을 조금 더 길게 가져가면 설득력이 커질 거예요.' },
    ],
    summary: '상대 이해·대응 능력이 두드러지게 발전하고 있어요.',
  },
  {
    id: 's3',
    avatarId: 'fox',
    name: '김민준',
    count: 6,
    group: '4학년 2반 토론반',
    criteria: { claim: '⭐⭐⭐', oppose: '⭐⭐⭐', role: '⭐⭐⭐', clarity: '⭐⭐' },
    debates: [
      { icon: '📱', title: '스마트폰 사용 토론', meta: '찬성팀 · 5/28' },
      { icon: '🏫', title: '교복 자율화 토론', meta: '반대팀 · 5/14' },
    ],
    feedback: [
      { head: '꾸준히 잘하는 점', text: '맡은 발언 순서를 성실히 수행하며 팀 흐름을 잘 지켜요.' },
      { head: '최근 달라진 점', text: '근거에 구체적 수치를 더하는 습관이 자리 잡았어요.' },
      { head: '앞으로 더 해볼 점', text: '핵심 단어를 천천히 강조하면 전달력이 좋아질 거예요.' },
    ],
    summary: '전 영역에서 고르게 우수한 수행을 보이고 있어요.',
  },
  {
    id: 's4',
    avatarId: 'panda',
    name: '정하윤',
    count: 3,
    group: '5학년 1반 토론반',
    criteria: { claim: '⭐', oppose: '⭐⭐', role: '⭐', clarity: '⭐⭐' },
    debates: [
      { icon: '🍔', title: '급식 잔반 토론', meta: '반대팀 · 5/20' },
      { icon: '📱', title: '스마트폰 사용 토론', meta: '반대팀 · 5/28' },
    ],
    feedback: [
      { head: '꾸준히 잘하는 점', text: '또렷한 목소리로 예의를 지키며 발언해요.' },
      { head: '최근 달라진 점', text: '상대 주장을 인정한 뒤 반박하는 태도가 생겼어요.' },
      { head: '앞으로 더 해볼 점', text: '주장을 뒷받침하는 근거를 한 문장 더 붙여봐요.' },
    ],
    summary: '아직 참여 횟수는 적지만 발전 가능성이 보여요.',
  },
  {
    id: 's5',
    avatarId: 'tiger',
    name: '강태오',
    count: 7,
    group: '4학년 2반 토론반',
    criteria: { claim: '⭐⭐⭐', oppose: '⭐⭐', role: '⭐⭐⭐', clarity: '⭐⭐⭐' },
    debates: [
      { icon: '📱', title: '스마트폰 사용 토론', meta: '찬성팀 · 5/28' },
      { icon: '🍔', title: '급식 잔반 토론', meta: '반대팀 · 5/20' },
    ],
    feedback: [
      { head: '꾸준히 잘하는 점', text: '토론 흐름을 정리하며 쟁점을 잘 종합해요.' },
      { head: '최근 달라진 점', text: '질문 뒤 상대 근거의 빈틈을 정확히 짚어내요.' },
      { head: '앞으로 더 해볼 점', text: '반박 뒤 우리 팀 근거를 한 번 더 강조해봐요.' },
    ],
    summary: '참여 횟수가 가장 많고 전 영역에서 안정적이에요.',
  },
  {
    id: 's6',
    avatarId: 'wolf',
    name: '한지우',
    count: 2,
    group: '4학년 2반 토론반',
    criteria: { claim: '⭐', oppose: '⭐', role: '⭐⭐', clarity: '⭐' },
    debates: [{ icon: '🏫', title: '교복 자율화 토론', meta: '찬성팀 · 5/14' }],
    feedback: [
      { head: '꾸준히 잘하는 점', text: '맡은 역할을 성실하게 수행해요.' },
      { head: '최근 달라진 점', text: '발언 순서를 스스로 챙기기 시작했어요.' },
      { head: '앞으로 더 해볼 점', text: '자기 생각을 조금 더 길게 말해보면 좋겠어요.' },
    ],
    summary: '이제 막 토론에 익숙해지는 단계예요.',
  },
];

const STAR_LEVELS = ['⭐', '⭐⭐', '⭐⭐⭐'];
const EXTRA_NAMES = [
  '오세훈',
  '배수민',
  '조은채',
  '노하린',
  '서준혁',
  '윤서아',
  '문가은',
  '신도현',
  '임하늘',
  '권나윤',
  '장시우',
  '고은우',
  '백서진',
  '유하람',
  '전소율',
  '민준서',
  '구예린',
  '송지안',
  '황시온',
];
const EXTRA_DEBATES = [
  { icon: '♻️', title: '일회용품 금지 토론', meta: '6/12' },
  { icon: '📱', title: '스마트폰 사용 토론', meta: '5/28' },
  { icon: '🍔', title: '급식 잔반 토론', meta: '5/20' },
  { icon: '🏫', title: '교복 자율화 토론', meta: '5/14' },
];

const GENERATED_STUDENTS: Student[] = EXTRA_NAMES.map((name, index) => {
  const avatarId = AVATARS[index % AVATARS.length].id;
  const group = index % 3 === 0 ? '5학년 1반 토론반' : '4학년 2반 토론반';
  const count = 1 + (index % 8);
  const star = (offset: number) => STAR_LEVELS[(index + offset) % STAR_LEVELS.length];
  const debate = EXTRA_DEBATES[index % EXTRA_DEBATES.length];
  const team = index % 2 === 0 ? '찬성팀' : '반대팀';

  return {
    id: `s-extra-${index}`,
    avatarId,
    name,
    count,
    group,
    criteria: { claim: star(0), oppose: star(1), role: star(2), clarity: star(3) },
    debates: [{ icon: debate.icon, title: debate.title, meta: `${team} · ${debate.meta}` }],
    feedback: [
      { head: '꾸준히 잘하는 점', text: '맡은 역할을 성실히 수행하며 토론에 꾸준히 참여해요.' },
      { head: '최근 달라진 점', text: '근거를 사례와 함께 제시하는 빈도가 점점 늘고 있어요.' },
      { head: '앞으로 더 해볼 점', text: '상대 주장에 대한 반박을 조금 더 구체적으로 해봐요.' },
    ],
    summary: `지금까지 토론 ${count}회에 참여하며 꾸준히 성장하고 있어요.`,
  };
});

/** 레이아웃 개발용 샘플. 실제 학생 관리 화면 데이터는 그룹 API 응답을 사용한다. */
const ALL_STUDENTS: Student[] = [...STUDENTS, ...GENERATED_STUDENTS];
void ALL_STUDENTS;
const STUDENTS_PAGE_SIZE = 10;

function scoreToStars(score: number | undefined) {
  return score && score > 0 ? '⭐'.repeat(score) : '-';
}

function toDashboardStudent(student: GroupStudent, group: GroupSummary): Student {
  const scores = Object.fromEntries(
    (student.recentEvaluation?.criterionScores ?? []).map((criterion) => [
      criterion.criterionCode,
      criterion.score,
    ]),
  );
  const avatar = findAvatarByProfileImageId(student.profileImageId);

  return {
    id: `${group.groupId}:${student.studentId}`,
    studentId: student.studentId,
    groupId: group.groupId,
    avatarId: avatar.id,
    name: student.realName,
    count: student.participationCount,
    group: group.groupName,
    criteria: {
      claim: scoreToStars(scores.P1),
      oppose: scoreToStars(scores.P2),
      role: scoreToStars(scores.P3),
      clarity: scoreToStars(scores.P4),
    },
    debates: [],
    feedback: [],
    summary: student.recentEvaluation?.summary ?? '아직 등록된 평가가 없어요.',
  };
}

function toTeamLabel(teamSide: string) {
  return ['AFF', 'PRO', 'aff', 'pro', '찬성'].includes(teamSide) ? '찬성' : '반대';
}

function withStudentProfile(student: Student, profile: StudentProfileResponse): Student {
  const feedback = [
    profile.overallEvaluation?.consistentStrengthsSummary,
    profile.overallEvaluation?.notableGrowthSummary,
    profile.overallEvaluation?.priorityNextAction,
  ]
    .map((text, index) => ({ head: FEEDBACK_HEADS[index], text }))
    .filter((point): point is StudentFeedbackPoint => Boolean(point.text));

  return {
    ...student,
    avatarId: findAvatarByProfileImageId(profile.profileImageId).id,
    name: profile.realName,
    count: profile.debates.length,
    debates: profile.debates.map((debate) => ({
      debateRoomId: debate.debateRoomId,
      groupId: debate.groupId,
      icon: '💬',
      title: debate.roomName,
      meta: `${debate.debateTopic} | ${toTeamLabel(debate.teamSide)}`,
    })),
    feedback,
    summary: profile.overallEvaluation?.content ?? '아직 등록된 누적 평가가 없어요.',
  };
}

const CALL_LOG: CallLogEntry[] = [
  {
    id: 'c1',
    avatarId: 'panda',
    sender: '최유나',
    reason: '친구와 다툼이 생겼어요',
    room: '일회용품 금지 토론',
    rel: '25분 전',
    daysAgo: 0.02,
  },
  {
    id: 'c2',
    avatarId: 'rabbit',
    sender: '박지호',
    reason: '화면·소리가 이상해요',
    room: '일회용품 금지 토론',
    rel: '2시간 전',
    daysAgo: 0.08,
  },
  {
    id: 'c3',
    avatarId: 'cat',
    sender: '이서연',
    reason: '친구와 다툼이 생겼어요',
    room: '스마트폰 사용 토론',
    rel: '어제',
    daysAgo: 1,
  },
  {
    id: 'c4',
    avatarId: 'tiger',
    sender: '강태오',
    reason: '발표 자료가 안 열려요',
    room: '급식 잔반 토론',
    rel: '9일 전',
    daysAgo: 9,
  },
  {
    id: 'c5',
    avatarId: 'panda',
    sender: '정하윤',
    reason: '친구와 다툼이 생겼어요',
    room: '교복 자율화 토론',
    rel: '20일 전',
    daysAgo: 20,
  },
  {
    id: 'c6',
    avatarId: 'fox',
    sender: '김민준',
    reason: '마이크가 안 켜져요',
    room: '스마트폰 사용 토론',
    rel: '46일 전',
    daysAgo: 46,
  },
  {
    id: 'c7',
    avatarId: 'wolf',
    sender: '한지우',
    reason: '토론 순서를 모르겠어요',
    room: '급식 잔반 토론',
    rel: '2일 전',
    daysAgo: 2,
  },
  {
    id: 'c8',
    avatarId: 'panda',
    sender: '정하윤',
    reason: '화면이 멈췄어요',
    room: '교복 자율화 토론',
    rel: '4일 전',
    daysAgo: 4,
  },
  {
    id: 'c9',
    avatarId: 'rabbit',
    sender: '박지호',
    reason: '상대가 말을 끊어요',
    room: '스마트폰 사용 토론',
    rel: '6일 전',
    daysAgo: 6,
  },
  {
    id: 'c10',
    avatarId: 'cat',
    sender: '이서연',
    reason: '발표 자료가 안 열려요',
    room: '일회용품 금지 토론',
    rel: '11일 전',
    daysAgo: 11,
  },
  {
    id: 'c11',
    avatarId: 'tiger',
    sender: '강태오',
    reason: '마이크가 안 켜져요',
    room: '급식 잔반 토론',
    rel: '15일 전',
    daysAgo: 15,
  },
  {
    id: 'c12',
    avatarId: 'fox',
    sender: '김민준',
    reason: '친구와 다툼이 생겼어요',
    room: '교복 자율화 토론',
    rel: '18일 전',
    daysAgo: 18,
  },
  {
    id: 'c13',
    avatarId: 'wolf',
    sender: '한지우',
    reason: '화면·소리가 이상해요',
    room: '일회용품 금지 토론',
    rel: '27일 전',
    daysAgo: 27,
  },
  {
    id: 'c14',
    avatarId: 'panda',
    sender: '정하윤',
    reason: '토론 순서를 모르겠어요',
    room: '스마트폰 사용 토론',
    rel: '33일 전',
    daysAgo: 33,
  },
  {
    id: 'c15',
    avatarId: 'cat',
    sender: '이서연',
    reason: '마이크가 안 켜져요',
    room: '급식 잔반 토론',
    rel: '38일 전',
    daysAgo: 38,
  },
  {
    id: 'c16',
    avatarId: 'rabbit',
    sender: '박지호',
    reason: '친구와 다툼이 생겼어요',
    room: '교복 자율화 토론',
    rel: '41일 전',
    daysAgo: 41,
  },
];

/** 최신순(daysAgo 오름차순) 정렬 */
const SORTED_CALL_LOG = [...CALL_LOG].sort((a, b) => a.daysAgo - b.daysAgo);

/** 14일 이내 호출만 (벨 팝업용) */
const RECENT_CALL_LOG = SORTED_CALL_LOG.filter((e) => e.daysAgo <= 14);
void RECENT_CALL_LOG;

const CALL_LOG_PAGE_SIZE = 6;

function toRelativeTime(createdAt: string) {
  const elapsedMs = Math.max(0, Date.now() - new Date(createdAt).getTime());
  const minutes = Math.floor(elapsedMs / 60000);
  if (minutes < 1) return '방금 전';
  if (minutes < 60) return `${minutes}분 전`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}시간 전`;
  return `${Math.floor(hours / 24)}일 전`;
}

function toCallLogEntry(log: HelpRequestLog): CallLogEntry {
  const elapsedDays = Math.max(0, Date.now() - new Date(log.createdAt).getTime()) / 86_400_000;
  return {
    id: String(log.requestId),
    avatarId: findAvatarByProfileImageId(log.requesterProfileImageId).id,
    sender: log.requesterName,
    reason: log.etcText ? `${log.reason} · ${log.etcText}` : log.reason,
    room: log.roomName,
    rel: toRelativeTime(log.createdAt),
    daysAgo: elapsedDays,
  };
}

type MainTab = 'mypage' | 'students';
type SortKey = 'name' | 'count';

const Content = styled.div`
  padding: ${({ theme }) => theme.spacing['2xl']} 28px;
  min-height: 60svh;
`;

const TabBar = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing.lg};
`;

const TabButton = styled.button<{ $active: boolean }>`
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.xl};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  white-space: nowrap;
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  ${({ $active, theme }) =>
    $active
      ? css`
          border: 1px solid transparent;
          background: ${theme.colors.primary};
          color: ${theme.colors.white};
        `
      : css`
          border: 1px solid ${theme.colors.border};
          background: ${theme.colors.backwhite};
          color: ${theme.colors.textMuted};

          &:hover {
            background: ${theme.colors.surface};
          }
        `}
`;

const ProfileCard = styled(Card)`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xl};
  margin-bottom: ${({ theme }) => theme.spacing['2xl']};
`;

const AvatarWrapper = styled.div`
  position: relative;
  flex-shrink: 0;
  width: 70px;
  height: 70px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
  cursor: pointer;
`;

const AvatarImg = styled.img`
  width: 100%;
  height: 100%;
  object-fit: cover;
`;

const EditBadge = styled.div`
  position: absolute;
  right: -2px;
  bottom: -2px;
  width: 26px;
  height: 26px;
  border-radius: ${({ theme }) => theme.radii.full};
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  border: 2px solid ${({ theme }) => theme.colors.backwhite};
  background: ${({ theme }) => theme.colors.accentLight};
`;

const NameBlock = styled.div`
  flex: 1;
  min-width: 0;
`;

const ProfileName = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const ProfileLine = styled.div`
  margin-top: ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const GearWrapper = styled.div`
  position: relative;
  flex-shrink: 0;
`;

const GearButton = styled.button`
  display: flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  border-radius: ${({ theme }) => theme.radii.md};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.surface};
  color: ${({ theme }) => theme.colors.textMuted};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ theme }) => theme.colors.accentLight};
  }
`;

function GearIcon() {
  return (
    <svg width="19" height="19" viewBox="0 0 24 24" fill="none" aria-hidden="true">
      <circle cx="12" cy="12" r="3" stroke="currentColor" strokeWidth="2" />
      <path
        d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 1 1-2.83 2.83l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-4 0v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 1 1-2.83-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1 0-4h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 1 1 2.83-2.83l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 4 0v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 1 1 2.83 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 0 4h-.09a1.65 1.65 0 0 0-1.51 1z"
        stroke="currentColor"
        strokeWidth="2"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

const GearMenu = styled.div`
  position: absolute;
  top: calc(100% + ${({ theme }) => theme.spacing.sm});
  right: 0;
  width: 210px;
  padding: ${({ theme }) => theme.spacing.xs};
  border-radius: ${({ theme }) => theme.radii.lg};
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.lg};
  z-index: ${({ theme }) => theme.zIndex.dropdown};
`;

const GearMenuItem = styled.button<{ $danger?: boolean }>`
  width: 100%;
  padding: ${({ theme }) => theme.spacing.md};
  border-radius: ${({ theme }) => theme.radii.md};
  text-align: left;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ $danger, theme }) => ($danger ? theme.colors.dangerHover : theme.colors.text)};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ $danger, theme }) => ($danger ? theme.colors.dangerLight : theme.colors.surface)};
  }
`;

const GearDivider = styled.div`
  height: 1px;
  margin: ${({ theme }) => theme.spacing['2xs']} ${({ theme }) => theme.spacing.md};
  background: ${({ theme }) => theme.colors.borderMuted};
`;

const SectionHeaderRow = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const SectionTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
`;

const BackButton = styled.button`
  display: flex;
  align-items: center;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing['2xs']};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.xl};
  border: 1px solid ${({ theme }) => theme.colors.border};
  background: ${({ theme }) => theme.colors.backwhite};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-family: ${({ theme }) => theme.fonts.heading};
  line-height: 1;
  color: ${({ theme }) => theme.colors.textMuted};
  cursor: pointer;
  transition:
    background ${({ theme }) => theme.transitions.fast},
    color ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ theme }) => theme.colors.surface};
    color: ${({ theme }) => theme.colors.text};
  }
`;

const CallLogDescription = styled.div`
  margin-bottom: ${({ theme }) => theme.spacing.md};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.text};
`;

const CallListCard = styled(Card)`
  padding: 0;
  overflow: hidden;
`;

const CALL_ROW_HEIGHT = 69;

const CallListBody = styled.div`
  min-height: ${CALL_ROW_HEIGHT * CALL_LOG_PAGE_SIZE}px;
`;

const CallRow = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};

  & + & {
    border-top: 1px solid ${({ theme }) => theme.colors.borderMuted};
  }
`;

const CallAvatar = styled.div`
  flex-shrink: 0;
  width: 38px;
  height: 38px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
`;

const CallBody = styled.div`
  flex: 1;
  min-width: 0;
`;

const CallSender = styled.span`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const CallReason = styled.span`
  color: ${({ theme }) => theme.colors.textSubtle};
  font-weight: ${({ theme }) => theme.fontWeights.regular};
`;

const CallRoom = styled.div`
  margin-top: 2px;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const CallTime = styled.div`
  flex-shrink: 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const PagerRow = styled.div`
  display: flex;
  align-items: center;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing['2xs']};
  margin-top: ${({ theme }) => theme.spacing.lg};
`;

const PAGER_VISIBLE_COUNT = 5;

/** 현재 페이지가 속한 5개짜리 구간만 번호로 보여준다. */
function getPagerWindow(currentPage: number, totalPages: number): number[] {
  const chunkStart = Math.floor(currentPage / PAGER_VISIBLE_COUNT) * PAGER_VISIBLE_COUNT;
  const chunkEnd = Math.min(totalPages - 1, chunkStart + PAGER_VISIBLE_COUNT - 1);

  const pages: number[] = [];
  for (let page = chunkStart; page <= chunkEnd; page += 1) {
    pages.push(page);
  }

  return pages;
}

const PagerButton = styled.button<{ $active?: boolean; $disabled?: boolean }>`
  min-width: 32px;
  height: 32px;
  padding: 0 ${({ theme }) => theme.spacing.sm};
  border-radius: ${({ theme }) => theme.radii.sm};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  cursor: ${({ $disabled }) => ($disabled ? 'not-allowed' : 'pointer')};
  border: 1px solid ${({ $active, theme }) => ($active ? 'transparent' : theme.colors.border)};
  background: ${({ $active, theme }) => ($active ? theme.colors.primary : theme.colors.backwhite)};
  color: ${({ $active, $disabled, theme }) =>
    $active ? theme.colors.white : $disabled ? theme.colors.textDisabled : theme.colors.textMuted};
`;

const StudentsToolbar = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.lg};
`;

const Select = styled.select`
  font-family: inherit;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.text};
  background: ${({ theme }) => theme.colors.backwhite};
  border: 1px solid ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  cursor: pointer;
`;

const SearchInput = styled.input`
  margin-left: auto;
  font-family: inherit;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.text};
  background: ${({ theme }) => theme.colors.backwhite};
  border: 1px solid ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  width: 200px;
  outline: none;

  &:focus {
    border-color: ${({ theme }) => theme.colors.primary};
  }

  &:focus-visible {
    outline: none;
  }
`;

const TableCard = styled(Card)`
  padding: 0;
  overflow: hidden;
`;

const TABLE_ROW_HEIGHT = 57;

const TableBody = styled.div<{ $rows: number }>`
  min-height: ${({ $rows }) => TABLE_ROW_HEIGHT * $rows}px;
`;

const TableHeaderRow = styled.div`
  display: grid;
  grid-template-columns: 1.7fr 1fr 1fr 1fr 1fr 1fr 80px;
  gap: 0;
  background: ${({ theme }) => theme.colors.surface};
  padding: ${({ theme }) => theme.spacing.md} 70px ${({ theme }) => theme.spacing.md}
    ${({ theme }) => theme.spacing['2xl']};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const SortableHeader = styled.span`
  cursor: pointer;
  user-select: none;
`;

const TableRow = styled.div`
  display: grid;
  grid-template-columns: 1.7fr 1fr 1fr 1fr 1fr 1fr 80px;
  gap: 0;
  align-items: center;
  padding: ${({ theme }) => theme.spacing.md} 70px ${({ theme }) => theme.spacing.md}
    ${({ theme }) => theme.spacing['2xl']};
  border-top: 1px solid ${({ theme }) => theme.colors.borderMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const TableStudentName = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const TableAvatar = styled.div`
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
`;

const DetailLink = styled.span`
  text-align: right;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ theme }) => theme.colors.primaryHover};
  cursor: pointer;
`;

const EmptyRow = styled.div`
  padding: ${({ theme }) => theme.spacing.xl};
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const DetailCard = styled(Card)`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xl};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const DetailAvatar = styled.div`
  flex-shrink: 0;
  width: 70px;
  height: 70px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
`;

const DetailNameBlock = styled.div`
  flex-shrink: 0;
`;

const DetailName = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const DetailMeta = styled.div`
  margin-top: ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const DetailCriteriaGrid = styled.div`
  margin-left: auto;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.xl};
`;

const DetailCriteriaItem = styled.div`
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.lg};
`;

const DetailCriteriaLabel = styled.span`
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
  white-space: nowrap;
`;

const DetailCriteriaStars = styled.span`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  white-space: nowrap;
`;

const MainGrid = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.xl};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    flex-direction: column;
  }
`;

const FeedbackCard = styled(Card)`
  flex: 1.4;
`;

const FeedbackHeader = styled.div`
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: ${({ theme }) => theme.spacing.lg};
`;

const FeedbackTitle = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
`;

const FeedbackSubtitle = styled.span`
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const FeedbackList = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
`;

const feedbackLabelColor: Record<number, ReturnType<typeof css>> = {
  0: css`
    color: ${({ theme }) => theme.colors.secondaryPressed};
  `,
  1: css`
    color: ${({ theme }) => theme.colors.primaryHover};
  `,
  2: css`
    color: ${({ theme }) => theme.colors.accentHover};
  `,
};

const FeedbackLabel = styled.div<{ $index: number }>`
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  ${({ $index }) => feedbackLabelColor[$index]}
`;

const FeedbackDescription = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  line-height: ${({ theme }) => theme.lineHeights.loose};
  padding: ${({ theme }) => theme.spacing.md};
`;

const SummaryBox = styled.div`
  margin-top: ${({ theme }) => theme.spacing.md};
  padding: ${({ theme }) => theme.spacing.md};
  border-radius: ${({ theme }) => theme.radii.md};
  background: ${({ theme }) => theme.colors.secondaryLight};
  color: ${({ theme }) => theme.colors.secondaryPressed};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.loose};
`;

const DebateSidebar = styled.div`
  width: 320px;

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    width: 100%;
  }
`;

const SidebarLabel = styled.div`
  margin-bottom: ${({ theme }) => theme.spacing.sm};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const DebateItem = styled(Card)`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const DebateItemFiller = styled(DebateItem)`
  visibility: hidden;
  pointer-events: none;
`;

const DebateInfo = styled.div`
  flex: 1;
  min-width: 0;
`;

const DebateTitle = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const DebateMeta = styled.div`
  margin-top: 2px;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const DebateLink = styled.span`
  flex-shrink: 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.primaryHover};
`;

const ModalTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
`;

const ModalDescription = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const FieldLabel = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ theme }) => theme.colors.textMuted};
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const NicknameInput = styled.input`
  width: 100%;
  box-sizing: border-box;
  border: 2px solid ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-family: inherit;
  outline: none;
  margin-bottom: ${({ theme }) => theme.spacing.xl};

  &:focus {
    border-color: ${({ theme }) => theme.colors.primary};
  }

  &:focus-visible {
    outline: none;
  }
`;

const AvatarGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const AvatarOption = styled.button<{ $selected: boolean }>`
  aspect-ratio: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 0;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surface};
  overflow: hidden;
  cursor: pointer;
  outline: 3px solid ${({ $selected, theme }) => ($selected ? theme.colors.primary : 'transparent')};
  outline-offset: 1px;
  transform: ${({ $selected }) => ($selected ? 'scale(1.05)' : 'none')};
  opacity: ${({ $selected }) => ($selected ? 1 : 0.85)};
  transition: transform ${({ theme }) => theme.transitions.fast};
`;

const AvatarOptionImg = styled.img`
  width: 135%;
  height: 135%;
  max-width: none;
  object-fit: cover;
`;

const ModalActions = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const DeleteModalBody = styled.div`
  text-align: center;
`;

const DeleteEmoji = styled.div`
  font-size: 44px;
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const DeleteDescription = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  line-height: ${({ theme }) => theme.lineHeights.loose};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const DeleteError = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.md};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.danger};
`;

const BellHeader = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border-bottom: 1px solid ${({ theme }) => theme.colors.borderMuted};
`;

const BellTitle = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const BellPeriod = styled.span`
  margin-left: auto;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const BellList = styled.div`
  display: flex;
  flex-direction: column;
  max-height: 300px;
  overflow-y: auto;
`;

const BellRow = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
  align-items: flex-start;
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border-top: 1px solid ${({ theme }) => theme.colors.borderMuted};
`;

const BellAvatar = styled.div`
  flex-shrink: 0;
  width: 32px;
  height: 32px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
`;

const BellBody = styled.div`
  flex: 1;
  min-width: 0;
`;

const BellSender = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ theme }) => theme.colors.text};
`;

const BellReason = styled.span`
  font-weight: ${({ theme }) => theme.fontWeights.regular};
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const BellMeta = styled.div`
  margin-top: 2px;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const BellFooter = styled.button`
  width: 100%;
  padding: ${({ theme }) => theme.spacing.md};
  border-top: 1px solid ${({ theme }) => theme.colors.borderMuted};
  background: ${({ theme }) => theme.colors.backwhite};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.primaryHover};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};

  &:hover {
    background: ${({ theme }) => theme.colors.surface};
  }
`;

function findAvatar(avatarId: string) {
  return AVATARS.find((avatar) => avatar.id === avatarId) ?? AVATARS[0];
}

export function TeacherDashboardPage() {
  const navigate = useNavigate();
  const { user, setName, setProfileImageId, logout } = useCurrentUser();
  const [activeTab, setActiveTab] = useState<MainTab>('mypage');
  const [callPage, setCallPage] = useState(0);
  const [bellSeen, setBellSeen] = useState(false);
  const [callLogs, setCallLogs] = useState<CallLogEntry[]>([]);
  const [callLogsError, setCallLogsError] = useState('');
  const [isCallLogsLoading, setIsCallLogsLoading] = useState(true);

  const [managedGroups, setManagedGroups] = useState<GroupSummary[]>([]);
  const [students, setStudents] = useState<Student[]>([]);
  const [studentsError, setStudentsError] = useState('');
  const [isStudentsLoading, setIsStudentsLoading] = useState(false);
  const [groupFilter, setGroupFilter] = useState('all');
  const [search, setSearch] = useState('');
  const [sortKey, setSortKey] = useState<SortKey>('name');
  const [sortDir, setSortDir] = useState<'asc' | 'desc'>('asc');
  const [selectedStudentId, setSelectedStudentId] = useState<string | null>(null);
  const [studentPage, setStudentPage] = useState(0);
  const [debatePage, setDebatePage] = useState(0);

  const [isGearOpen, setIsGearOpen] = useState(false);
  const [isEditOpen, setIsEditOpen] = useState(false);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);
  const [isWithdrawing, setIsWithdrawing] = useState(false);
  const [withdrawError, setWithdrawError] = useState<string | null>(null);
  const [pendingName, setPendingName] = useState(user.name);
  const [pendingProfileImageId, setPendingProfileImageId] = useState(user.profileImageId);
  const [isSavingProfile, setIsSavingProfile] = useState(false);
  const [saveProfileError, setSaveProfileError] = useState<string | null>(null);
  const gearRef = useRef<HTMLDivElement>(null);

  const teacherAvatar = findAvatarByProfileImageId(user.profileImageId);

  const managedGroupNamesLabel = useMemo(
    () =>
      managedGroups
        .slice()
        .sort((left, right) => left.groupId - right.groupId)
        .map((group) => group.groupName)
        .join(' | '),
    [managedGroups],
  );

  useEffect(() => {
    if (!isGearOpen) return;

    const handleClickOutside = (event: MouseEvent) => {
      if (gearRef.current && !gearRef.current.contains(event.target as Node)) {
        setIsGearOpen(false);
      }
    };

    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, [isGearOpen]);

  useEffect(() => {
    let cancelled = false;
    const loadCallLogs = async () => {
      setIsCallLogsLoading(true);
      setCallLogsError('');
      try {
        const groups = await fetchManagedGroups();
        if (!cancelled) setManagedGroups(groups);
        const logsByGroup = await Promise.all(
          groups.map(async (group) => {
            const firstPage = await fetchGroupHelpRequests(group.groupId, 0, 100);
            const pages = [firstPage];
            for (let page = 1; page < firstPage.totalPages; page += 1) {
              pages.push(await fetchGroupHelpRequests(group.groupId, page, 100));
            }
            return pages.flatMap((result) => result.content);
          }),
        );
        if (!cancelled) {
          setCallLogs(
            logsByGroup
              .flat()
              .sort(
                (left, right) =>
                  new Date(right.createdAt).getTime() - new Date(left.createdAt).getTime(),
              )
              .map(toCallLogEntry),
          );
        }
      } catch (error) {
        if (!cancelled) {
          setCallLogsError(
            error instanceof Error ? error.message : '호출 기록을 불러오지 못했어요.',
          );
        }
      } finally {
        if (!cancelled) setIsCallLogsLoading(false);
      }
    };

    void loadCallLogs();
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    if (activeTab !== 'students') return;

    let cancelled = false;
    const loadStudents = async () => {
      setIsStudentsLoading(true);
      setStudentsError('');
      try {
        const groups = await fetchManagedGroups();
        const groupStudents = await Promise.all(
          groups.map(async (group) => {
            const firstPage = await fetchGroupStudents(group.groupId, { size: 100 });
            const pages = [firstPage];
            for (let page = 1; page < firstPage.totalPages; page += 1) {
              pages.push(await fetchGroupStudents(group.groupId, { page, size: 100 }));
            }
            return pages
              .flatMap((result) => result.content)
              .map((student) => toDashboardStudent(student, group));
          }),
        );
        if (!cancelled) {
          setManagedGroups(groups);
          setStudents(groupStudents.flat());
        }
      } catch (error) {
        if (!cancelled) {
          setStudentsError(
            error instanceof Error ? error.message : '학생 목록을 불러오지 못했어요.',
          );
        }
      } finally {
        if (!cancelled) setIsStudentsLoading(false);
      }
    };

    void loadStudents();
    return () => {
      cancelled = true;
    };
  }, [activeTab]);

  const openEditModal = () => {
    setPendingName(user.name);
    setPendingProfileImageId(user.profileImageId);
    setSaveProfileError(null);
    setIsGearOpen(false);
    setIsEditOpen(true);
  };

  const saveEdit = async () => {
    if (isSavingProfile) return;

    setIsSavingProfile(true);
    setSaveProfileError(null);
    try {
      await updateProfileImage(pendingProfileImageId);
      setName(pendingName.trim() || user.name);
      setProfileImageId(pendingProfileImageId);
      setIsEditOpen(false);
    } catch (error) {
      setSaveProfileError(
        error instanceof ApiError ? error.message : '프로필을 저장하지 못했어요.',
      );
    } finally {
      setIsSavingProfile(false);
    }
  };

  const handleLogout = async () => {
    setIsGearOpen(false);
    await logout();
    navigate('/login');
  };

  const handleWithdraw = async () => {
    if (isWithdrawing) return;
    setIsWithdrawing(true);
    setWithdrawError(null);
    try {
      await withdrawAccount();
      await logout();
      navigate('/login');
    } catch {
      setWithdrawError('탈퇴에 실패했어요. 잠시 후 다시 시도해 주세요.');
    } finally {
      setIsWithdrawing(false);
    }
  };

  const filteredStudents = useMemo(() => {
    const filtered = students.filter((student) => {
      const matchesGroup = groupFilter === 'all' || student.groupId === Number(groupFilter);
      const matchesSearch = student.name.includes(search.trim());
      return matchesGroup && matchesSearch;
    });

    const sorted = [...filtered].sort((a, b) => {
      const diff = sortKey === 'name' ? a.name.localeCompare(b.name) : a.count - b.count;
      return sortDir === 'asc' ? diff : -diff;
    });

    return sorted;
  }, [students, groupFilter, search, sortKey, sortDir]);

  const totalStudentPages = Math.max(1, Math.ceil(filteredStudents.length / STUDENTS_PAGE_SIZE));
  const studentPageIndex = Math.min(studentPage, totalStudentPages - 1);
  const visibleStudents = filteredStudents.slice(
    studentPageIndex * STUDENTS_PAGE_SIZE,
    studentPageIndex * STUDENTS_PAGE_SIZE + STUDENTS_PAGE_SIZE,
  );

  const toggleSort = (key: SortKey) => {
    if (sortKey === key) {
      setSortDir((dir) => (dir === 'asc' ? 'desc' : 'asc'));
    } else {
      setSortKey(key);
      setSortDir('asc');
    }
    setStudentPage(0);
  };

  const selectedStudent = students.find((student) => student.id === selectedStudentId) ?? null;
  const DEBATES_PER_PAGE = 3;
  const totalDebatePages = Math.max(
    1,
    Math.ceil((selectedStudent?.debates.length ?? 0) / DEBATES_PER_PAGE),
  );
  const pagedDebates =
    selectedStudent?.debates.slice(
      debatePage * DEBATES_PER_PAGE,
      debatePage * DEBATES_PER_PAGE + DEBATES_PER_PAGE,
    ) ?? [];

  const selectStudent = async (student: Student) => {
    if (!student.groupId || !student.studentId) return;
    setStudentsError('');
    try {
      const profile = await fetchStudentProfile(student.groupId, student.studentId);
      const nextStudent = withStudentProfile(student, profile);
      setStudents((current) =>
        current.map((item) =>
          item.id === nextStudent.id && item.groupId === nextStudent.groupId ? nextStudent : item,
        ),
      );
      setSelectedStudentId(nextStudent.id);
      setDebatePage(0);
    } catch (error) {
      setStudentsError(error instanceof Error ? error.message : '학생 정보를 불러오지 못했어요.');
    }
  };

  const sortedCallLogs = callLogs;
  const recentCallLogs = sortedCallLogs.filter((entry) => entry.daysAgo <= 14);
  const unreadRecentCount = bellSeen ? 0 : recentCallLogs.length;

  const totalCallPages = Math.max(1, Math.ceil(sortedCallLogs.length / CALL_LOG_PAGE_SIZE));
  const visibleCallLog = sortedCallLogs.slice(
    callPage * CALL_LOG_PAGE_SIZE,
    callPage * CALL_LOG_PAGE_SIZE + CALL_LOG_PAGE_SIZE,
  );

  const goMypage = () => {
    setActiveTab('mypage');
  };
  const goStudents = () => {
    setActiveTab('students');
    setSelectedStudentId(null);
  };

  return (
    <>
      <AppHeader
        title="마이페이지"
        role="teacher"
        avatarSrc={teacherAvatar.icon}
        avatarAlt={teacherAvatar.label}
        notificationCount={unreadRecentCount}
        onNotificationClick={() => setBellSeen(true)}
        notificationPanel={(close) => (
          <>
            <BellHeader>
              <BellTitle>🔔 호출 알림</BellTitle>
              <BellPeriod>최근 14일</BellPeriod>
            </BellHeader>
            {recentCallLogs.length === 0 ? (
              <EmptyRow>최근 14일간 호출이 없어요.</EmptyRow>
            ) : (
              <BellList>
                {recentCallLogs.slice(0, 6).map((entry) => {
                  const avatar = findAvatar(entry.avatarId);
                  return (
                    <BellRow key={entry.id}>
                      <BellAvatar>
                        <AvatarImg src={avatar.icon} alt={avatar.label} />
                      </BellAvatar>
                      <BellBody>
                        <BellSender>
                          {entry.sender} <BellReason>· {entry.reason}</BellReason>
                        </BellSender>
                        <BellMeta>
                          {entry.room} · {entry.rel}
                        </BellMeta>
                      </BellBody>
                    </BellRow>
                  );
                })}
              </BellList>
            )}
            <BellFooter
              type="button"
              onClick={() => {
                close();
                goMypage();
              }}
            >
              전체 호출 기록 보기 →
            </BellFooter>
          </>
        )}
      />
      <Content>
        <TabBar>
          <TabButton type="button" $active={activeTab === 'mypage'} onClick={goMypage}>
            마이페이지
          </TabButton>
          <TabButton type="button" $active={activeTab === 'students'} onClick={goStudents}>
            학생 관리
          </TabButton>
        </TabBar>

        {activeTab === 'mypage' && (
          <>
            <ProfileCard size="lg">
              <AvatarWrapper onClick={openEditModal} title="프로필 이미지 수정">
                <AvatarImg src={teacherAvatar.icon} alt={teacherAvatar.label} />
                <EditBadge>✏️</EditBadge>
              </AvatarWrapper>
              <NameBlock>
                <ProfileName>{user.name}</ProfileName>
                <ProfileLine>{managedGroupNamesLabel || '아직 만든 그룹이 없어요.'}</ProfileLine>
              </NameBlock>
              <GearWrapper ref={gearRef}>
                <GearButton
                  type="button"
                  onClick={() => setIsGearOpen((open) => !open)}
                  title="설정"
                  aria-label="설정"
                  aria-expanded={isGearOpen}
                >
                  <GearIcon />
                </GearButton>
                {isGearOpen && (
                  <GearMenu>
                    <GearMenuItem type="button" onClick={openEditModal}>
                      프로필 수정
                    </GearMenuItem>
                    <GearDivider />
                    <GearMenuItem type="button" onClick={handleLogout}>
                      로그아웃
                    </GearMenuItem>
                    <GearDivider />
                    <GearMenuItem
                      type="button"
                      $danger
                      onClick={() => {
                        setIsGearOpen(false);
                        setIsDeleteOpen(true);
                      }}
                    >
                      회원 탈퇴
                    </GearMenuItem>
                  </GearMenu>
                )}
              </GearWrapper>
            </ProfileCard>

            <SectionHeaderRow>
              <SectionTitle>호출 기록</SectionTitle>
            </SectionHeaderRow>
            <CallLogDescription>
              <div>지금까지 총 {sortedCallLogs.length}건</div>
            </CallLogDescription>
            {isCallLogsLoading && <EmptyRow>호출 기록을 불러오는 중이에요.</EmptyRow>}
            {callLogsError && <EmptyRow>{callLogsError}</EmptyRow>}
            <CallListCard size="sm">
              <CallListBody>
                {visibleCallLog.length === 0 ? (
                  <EmptyRow>아직 호출 기록이 없어요.</EmptyRow>
                ) : (
                  <>
                    {visibleCallLog.map((entry) => {
                      const avatar = findAvatar(entry.avatarId);
                      return (
                        <CallRow key={entry.id}>
                          <CallAvatar>
                            <AvatarImg src={avatar.icon} alt={avatar.label} />
                          </CallAvatar>
                          <CallBody>
                            <CallSender>
                              {entry.sender} <CallReason>· {entry.reason}</CallReason>
                            </CallSender>
                            <CallRoom>{entry.room}</CallRoom>
                          </CallBody>
                          <CallTime>{entry.rel}</CallTime>
                        </CallRow>
                      );
                    })}
                    {Array.from({ length: CALL_LOG_PAGE_SIZE - visibleCallLog.length }).map(
                      (_, i) => (
                        <CallRow key={`empty-${i}`}>
                          <div style={{ height: '38px' }} />
                        </CallRow>
                      ),
                    )}
                  </>
                )}
              </CallListBody>
            </CallListCard>

            {totalCallPages > 1 && (
              <PagerRow>
                <PagerButton
                  type="button"
                  $disabled={callPage === 0}
                  disabled={callPage === 0}
                  onClick={() => setCallPage((page) => Math.max(0, page - 1))}
                >
                  ‹
                </PagerButton>
                {getPagerWindow(callPage, totalCallPages).map((page) => (
                  <PagerButton
                    key={page}
                    type="button"
                    $active={callPage === page}
                    onClick={() => setCallPage(page)}
                  >
                    {page + 1}
                  </PagerButton>
                ))}
                <PagerButton
                  type="button"
                  $disabled={callPage === totalCallPages - 1}
                  disabled={callPage === totalCallPages - 1}
                  onClick={() => setCallPage((page) => Math.min(totalCallPages - 1, page + 1))}
                >
                  ›
                </PagerButton>
              </PagerRow>
            )}
          </>
        )}

        {activeTab === 'students' && !selectedStudent && (
          <>
            <StudentsToolbar>
              <Select
                value={groupFilter}
                onChange={(e) => {
                  setGroupFilter(e.target.value);
                  setStudentPage(0);
                }}
              >
                <option value="all">전체</option>
                {managedGroups.map((group) => (
                  <option key={group.groupId} value={group.groupId}>
                    {group.groupName}
                  </option>
                ))}
              </Select>
              <SectionTitle>학생 관리</SectionTitle>
              <SearchInput
                value={search}
                onChange={(e) => {
                  setSearch(e.target.value);
                  setStudentPage(0);
                }}
                placeholder="학생 이름 검색"
              />
            </StudentsToolbar>

            {isStudentsLoading && <EmptyRow>학생 목록을 불러오는 중이에요.</EmptyRow>}
            {studentsError && <EmptyRow>{studentsError}</EmptyRow>}

            <TableCard size="sm">
              <TableHeaderRow>
                <SortableHeader onClick={() => toggleSort('name')}>
                  이름 {sortKey === 'name' ? (sortDir === 'asc' ? '▲' : '▼') : ''}
                </SortableHeader>
                <SortableHeader onClick={() => toggleSort('count')}>
                  참여 {sortKey === 'count' ? (sortDir === 'asc' ? '▲' : '▼') : ''}
                </SortableHeader>
                <span>주장·근거</span>
                <span>상대 이해·대응</span>
                <span>역할·팀 기여</span>
                <span>명료·존중</span>
                <span />
              </TableHeaderRow>
              <TableBody $rows={STUDENTS_PAGE_SIZE}>
                {visibleStudents.length === 0 ? (
                  <EmptyRow>검색 결과가 없어요.</EmptyRow>
                ) : (
                  <>
                    {visibleStudents.map((student) => {
                      const avatar = findAvatar(student.avatarId);
                      return (
                        <TableRow key={student.id}>
                          <TableStudentName>
                            <TableAvatar>
                              <AvatarImg src={avatar.icon} alt={avatar.label} />
                            </TableAvatar>
                            <span>{student.name}</span>
                          </TableStudentName>
                          <span>{student.count}회</span>
                          <span>{student.criteria.claim}</span>
                          <span>{student.criteria.oppose}</span>
                          <span>{student.criteria.role}</span>
                          <span>{student.criteria.clarity}</span>
                          <DetailLink onClick={() => void selectStudent(student)}>
                            상세 ›
                          </DetailLink>
                        </TableRow>
                      );
                    })}
                    {Array.from({ length: STUDENTS_PAGE_SIZE - visibleStudents.length }).map(
                      (_, i) => (
                        <TableRow key={`empty-${i}`}>
                          <div style={{ height: '32px' }} />
                        </TableRow>
                      ),
                    )}
                  </>
                )}
              </TableBody>
            </TableCard>

            {totalStudentPages > 1 && (
              <PagerRow>
                <PagerButton
                  type="button"
                  $disabled={studentPageIndex === 0}
                  disabled={studentPageIndex === 0}
                  onClick={() => setStudentPage((page) => Math.max(0, page - 1))}
                >
                  ‹
                </PagerButton>
                {getPagerWindow(studentPageIndex, totalStudentPages).map((page) => (
                  <PagerButton
                    key={page}
                    type="button"
                    $active={studentPageIndex === page}
                    onClick={() => setStudentPage(page)}
                  >
                    {page + 1}
                  </PagerButton>
                ))}
                <PagerButton
                  type="button"
                  $disabled={studentPageIndex === totalStudentPages - 1}
                  disabled={studentPageIndex === totalStudentPages - 1}
                  onClick={() =>
                    setStudentPage((page) => Math.min(totalStudentPages - 1, page + 1))
                  }
                >
                  ›
                </PagerButton>
              </PagerRow>
            )}
          </>
        )}

        {activeTab === 'students' && selectedStudent && (
          <>
            <SectionHeaderRow>
              <BackButton type="button" onClick={() => setSelectedStudentId(null)}>
                ‹ 목록
              </BackButton>
            </SectionHeaderRow>

            <DetailCard size="lg">
              <DetailAvatar>
                <AvatarImg
                  src={findAvatar(selectedStudent.avatarId).icon}
                  alt={findAvatar(selectedStudent.avatarId).label}
                />
              </DetailAvatar>
              <DetailNameBlock>
                <DetailName>{selectedStudent.name}</DetailName>
                <DetailMeta>
                  토론 {selectedStudent.count}회 참여 · {selectedStudent.group}
                </DetailMeta>
              </DetailNameBlock>
              <DetailCriteriaGrid>
                <DetailCriteriaItem>
                  <DetailCriteriaLabel>주장·근거</DetailCriteriaLabel>
                  <DetailCriteriaStars>{selectedStudent.criteria.claim}</DetailCriteriaStars>
                </DetailCriteriaItem>
                <DetailCriteriaItem>
                  <DetailCriteriaLabel>상대 이해·대응</DetailCriteriaLabel>
                  <DetailCriteriaStars>{selectedStudent.criteria.oppose}</DetailCriteriaStars>
                </DetailCriteriaItem>
                <DetailCriteriaItem>
                  <DetailCriteriaLabel>역할·팀 기여</DetailCriteriaLabel>
                  <DetailCriteriaStars>{selectedStudent.criteria.role}</DetailCriteriaStars>
                </DetailCriteriaItem>
                <DetailCriteriaItem>
                  <DetailCriteriaLabel>명료·존중</DetailCriteriaLabel>
                  <DetailCriteriaStars>{selectedStudent.criteria.clarity}</DetailCriteriaStars>
                </DetailCriteriaItem>
              </DetailCriteriaGrid>
            </DetailCard>

            <MainGrid>
              <FeedbackCard size="lg">
                <FeedbackHeader>
                  <FeedbackTitle>누적 종합 피드백</FeedbackTitle>
                  <FeedbackSubtitle>지금까지 토론 {selectedStudent.count}회</FeedbackSubtitle>
                </FeedbackHeader>
                {selectedStudent.feedback.length > 0 && (
                  <FeedbackList>
                    {selectedStudent.feedback.map((point, index) => (
                      <div key={point.head}>
                        <FeedbackLabel $index={index}>{point.head}</FeedbackLabel>
                        <FeedbackDescription>{point.text}</FeedbackDescription>
                      </div>
                    ))}
                  </FeedbackList>
                )}
                <SummaryBox>
                  <b>종합 총평</b> — {selectedStudent.summary}
                </SummaryBox>
              </FeedbackCard>

              <DebateSidebar>
                <SidebarLabel>참여한 토론</SidebarLabel>
                {selectedStudent.debates.length === 0 && (
                  <DebateItem size="sm">
                    <DebateInfo>
                      <FeedbackDescription>아직 참여한 토론 이력이 없어요.</FeedbackDescription>
                    </DebateInfo>
                  </DebateItem>
                )}
                {pagedDebates.map((debate, index) => {
                  const handleDebateClick =
                    debate.debateRoomId && debate.groupId
                      ? () =>
                          navigate(
                            `/teacher/mypage/result/${debate.debateRoomId}?groupId=${debate.groupId}&studentId=${selectedStudent.studentId}&studentName=${encodeURIComponent(selectedStudent.name)}&studentAvatarId=${selectedStudent.avatarId}&teacherProfileImageId=${user.profileImageId}`,
                          )
                      : undefined;
                  return (
                    <DebateItem
                      key={debate.debateRoomId ?? `${debatePage}-${index}`}
                      size="sm"
                      onClick={handleDebateClick}
                      style={{ cursor: handleDebateClick ? 'pointer' : 'default' }}
                    >
                      <DebateInfo>
                        <DebateTitle>{debate.title}</DebateTitle>
                        <DebateMeta>{debate.meta}</DebateMeta>
                      </DebateInfo>
                      <DebateLink>{handleDebateClick ? '결과 ›' : '준비중'}</DebateLink>
                    </DebateItem>
                  );
                })}
                {selectedStudent.debates.length > 0 &&
                  Array.from({ length: DEBATES_PER_PAGE - pagedDebates.length }, (_, index) => (
                    <DebateItemFiller key={`filler-${index}`} size="sm" aria-hidden="true">
                      <DebateInfo>
                        <DebateTitle>-</DebateTitle>
                        <DebateMeta>-</DebateMeta>
                      </DebateInfo>
                      <DebateLink>-</DebateLink>
                    </DebateItemFiller>
                  ))}
                {totalDebatePages > 1 && (
                  <PagerRow>
                    <PagerButton
                      type="button"
                      $disabled={debatePage === 0}
                      disabled={debatePage === 0}
                      onClick={() => setDebatePage((page) => Math.max(0, page - 1))}
                    >
                      ‹
                    </PagerButton>
                    {getPagerWindow(debatePage, totalDebatePages).map((page) => (
                      <PagerButton
                        key={page}
                        type="button"
                        $active={debatePage === page}
                        onClick={() => setDebatePage(page)}
                      >
                        {page + 1}
                      </PagerButton>
                    ))}
                    <PagerButton
                      type="button"
                      $disabled={debatePage === totalDebatePages - 1}
                      disabled={debatePage === totalDebatePages - 1}
                      onClick={() =>
                        setDebatePage((page) => Math.min(totalDebatePages - 1, page + 1))
                      }
                    >
                      ›
                    </PagerButton>
                  </PagerRow>
                )}
              </DebateSidebar>
            </MainGrid>
          </>
        )}
      </Content>

      <Modal
        isOpen={isEditOpen}
        onClose={() => {
          if (isSavingProfile) return;
          setIsEditOpen(false);
        }}
        maxWidth="460px"
      >
        <ModalTitle>프로필 수정</ModalTitle>
        <ModalDescription>닉네임과 프로필 이미지를 바꿀 수 있어요</ModalDescription>
        <FieldLabel>닉네임</FieldLabel>
        <NicknameInput
          value={pendingName}
          onChange={(e) => setPendingName(e.target.value)}
          placeholder="닉네임을 입력해 주세요"
        />
        <FieldLabel>
          프로필 이미지 <span>· 8개 중 하나</span>
        </FieldLabel>
        <AvatarGrid>
          {AVATARS.map((avatar) => (
            <AvatarOption
              key={avatar.id}
              type="button"
              $selected={pendingProfileImageId === avatar.profileImageId}
              onClick={() => setPendingProfileImageId(avatar.profileImageId)}
              title={avatar.label}
            >
              <AvatarOptionImg src={avatar.icon} alt={avatar.label} />
            </AvatarOption>
          ))}
        </AvatarGrid>
        {saveProfileError && <DeleteError>{saveProfileError}</DeleteError>}
        <ModalActions>
          <Button
            variant="outline"
            fullWidth
            disabled={isSavingProfile}
            onClick={() => setIsEditOpen(false)}
          >
            취소
          </Button>
          <Button
            variant="primary"
            fullWidth
            onClick={saveEdit}
            disabled={!pendingName.trim() || isSavingProfile}
          >
            {isSavingProfile ? '저장하는 중…' : '저장하기'}
          </Button>
        </ModalActions>
      </Modal>

      <Modal
        isOpen={isDeleteOpen}
        onClose={() => {
          if (isWithdrawing) return;
          setIsDeleteOpen(false);
          setWithdrawError(null);
        }}
        maxWidth="400px"
      >
        <DeleteModalBody>
          <DeleteEmoji>🥲</DeleteEmoji>
          <ModalTitle>정말 탈퇴하시겠어요?</ModalTitle>
          <DeleteDescription>
            계정과 그동안의 토론 기록·통계가
            <br />
            모두 영구히 삭제되며 되돌릴 수 없어요.
          </DeleteDescription>
          {withdrawError && <DeleteError>{withdrawError}</DeleteError>}
          <ModalActions>
            <Button
              variant="outline"
              fullWidth
              disabled={isWithdrawing}
              onClick={() => {
                setIsDeleteOpen(false);
                setWithdrawError(null);
              }}
            >
              돌아가기
            </Button>
            <Button variant="danger" fullWidth disabled={isWithdrawing} onClick={handleWithdraw}>
              {isWithdrawing ? '탈퇴하는 중…' : '탈퇴하기'}
            </Button>
          </ModalActions>
        </DeleteModalBody>
      </Modal>
    </>
  );
}
