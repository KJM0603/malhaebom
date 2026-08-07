import { useEffect, useState } from 'react';
import { useParams, useSearchParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import {
  fetchMyDebate,
  fetchStudentDebate,
  type StudentDebateDetailResponse,
} from '../api/student';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { Modal } from '../components/Modal';
import { AVATARS, findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import { toLevel, type Level } from '../utils/evaluationLevel';

type PageRole = 'student' | 'teacher';

interface PersonalEvalItem {
  name: string;
  level: Level;
  overall: string;
  improve: string;
}

type TeamSide = '찬성' | '반대';

interface TeamCriterion {
  name: string;
  level: Level;
  behavior: string;
  improve: string;
}

interface TeamGroup {
  side: TeamSide;
  accent: string;
  soft: string;
  headBg: string;
  members: string;
  strategy: string;
  criteria: TeamCriterion[];
}

const SIDE_ORDER: Record<TeamSide, number> = {
  찬성: 0,
  반대: 1,
};

interface TranscriptLine {
  userId?: number;
  speaker: string;
  team: '찬성' | '반대';
  avatarId: string;
  phase: string;
  time: string;
  text: string;
  fb?: { type: 'good' | 'tip'; text: string };
}

interface DiscussionResult {
  roomTitle: string;
  roomDate: string;
  evaluationStatus: StudentDebateDetailResponse['evaluationStatus'];
  personalEval: PersonalEvalItem[];
  teams: TeamGroup[];
  transcript: TranscriptLine[];
}

const LEVEL_FILL: Record<Level, number> = {
  '개선 필요': 1,
  '부분 수행': 2,
  잘함: 3,
  '판단 불가': 0,
};

const PERSONAL_EVAL: PersonalEvalItem[] = [
  {
    name: '주장·근거',
    level: '개선 필요',
    overall: '주장을 분명히 세우고 학교생활 사례로 뒷받침해 흐름이 잘 잡혔어요.',
    improve: '근거가 왜 주장을 지지하는지 한 문장 더 설명하면 좋겠어요.',
  },
  {
    name: '상대 이해·대응',
    level: '잘함',
    overall: '상대 주장을 정확히 요약한 뒤 사례로 되받아친 순발력이 돋보였어요.',
    improve: '반박 뒤 우리 팀 근거를 한 번 더 강조하면 완성도가 높아져요.',
  },
  {
    name: '역할·팀 기여',
    level: '부분 수행',
    overall: '맡은 발언 순서를 성실히 수행하며 팀 흐름을 지켰어요.',
    improve: '팀원 발언을 이어받아 연결하면 기여도가 더 커질 거예요.',
  },
  {
    name: '명료·존중',
    level: '잘함',
    overall: '또렷한 목소리로 예의를 지키며 끝까지 상대를 존중했어요.',
    improve: '핵심 단어를 조금 더 천천히 강조하면 전달력이 좋아져요.',
  },
];

const TRANSCRIPT: TranscriptLine[] = [
  {
    speaker: '이서연',
    team: '찬성',
    avatarId: 'cat',
    phase: '입론',
    time: '00:08',
    text: '저희 찬성 측은 교실에서 일회용품 사용을 금지해야 한다고 주장합니다. 매일 버려지는 일회용 컵과 비닐이 교실 쓰레기의 절반을 차지합니다.',
    fb: {
      type: 'good',
      text: '주장을 첫 문장에 명확히 세우고 곧바로 근거(쓰레기 절반)로 연결한 점이 좋아요. 숫자 출처를 덧붙이면 더 탄탄해집니다.',
    },
  },
  {
    speaker: '박지호',
    team: '반대',
    avatarId: 'rabbit',
    phase: '입론',
    time: '01:20',
    text: '저희 반대 측은 전면 금지가 현실적이지 않다고 봅니다. 급식이나 청소처럼 위생을 위해 일회용품이 꼭 필요한 상황도 있습니다.',
  },
  {
    speaker: '최유나',
    team: '반대',
    avatarId: 'panda',
    phase: '반론',
    time: '02:45',
    text: '상대측 주장처럼 쓰레기가 많은 건 사실이지만, 문제는 일회용품 자체가 아니라 분리배출이 안 되는 습관이라고 생각합니다.',
    fb: {
      type: 'good',
      text: "상대 근거를 일부 인정한 뒤 원인을 '습관'으로 재정의한 반박 전략이 훌륭해요. 습관을 뒷받침할 사례가 있으면 완벽했겠습니다.",
    },
  },
  {
    speaker: '김민준',
    team: '찬성',
    avatarId: 'fox',
    phase: '반론',
    time: '03:52',
    text: '분리배출을 잘하자는 말은 매년 나오지만 실천이 안 됩니다. 그래서 아예 쓰지 않도록 규칙으로 정하는 것이 더 효과적입니다.',
  },
  {
    speaker: '이서연',
    team: '찬성',
    avatarId: 'cat',
    phase: '교차질의',
    time: '05:10',
    text: '반대측에 묻겠습니다. 위생이 걱정된다면 개인 컵과 수저를 쓰면 되지 않나요?',
    fb: {
      type: 'good',
      text: '상대 논리의 빈틈(대체재)을 정확히 겨냥한 좋은 질문이에요. 예/아니오로 답하기 어렵게 구성해 상대를 압박한 점이 인상적입니다.',
    },
  },
  {
    speaker: '박지호',
    team: '반대',
    avatarId: 'rabbit',
    phase: '교차질의',
    time: '06:02',
    text: '개인 컵을 깜빡하는 학생도 많고, 관리가 어렵습니다. 강제보다는 단계적으로 줄여가는 방향이 맞습니다.',
  },
  {
    speaker: '최유나',
    team: '반대',
    avatarId: 'panda',
    phase: '최종발언',
    time: '07:30',
    text: '저희는 무조건 금지가 아니라 필요한 곳만 남기는 절충안을 제안합니다. 실천 가능한 규칙이 진짜 변화를 만듭니다.',
  },
  {
    speaker: '김민준',
    team: '찬성',
    avatarId: 'fox',
    phase: '최종발언',
    time: '08:15',
    text: '작은 불편을 감수할 때 환경은 지켜집니다. 우리 교실부터 일회용품 없는 하루를 시작하면 좋겠습니다.',
  },
];

/**
 * 실제로 결과 데이터가 준비된 토론은 프로토타입에 있는 "일회용품 금지 토론" 하나뿐이라
 * discussionId 기준으로 조회하도록 맵으로 감싸뒀다. 백엔드 연동 시 이 맵 대신
 * discussionId로 결과를 조회하는 API 호출로 교체한다.
 */
const RESULT_DATA: Record<string, DiscussionResult> = {
  r1: {
    roomTitle: '일회용품 금지 토론',
    roomDate: '6월 12일',
    evaluationStatus: 'COMPLETED',
    personalEval: PERSONAL_EVAL,
    teams: [],
    transcript: TRANSCRIPT,
  },
};

void RESULT_DATA;

const CRITERION_NAMES: Record<string, string> = {
  P1: '주장·근거',
  P2: '상대 이해·대응',
  P3: '역할·팀 기여',
  P4: '명료·존중',
};

const TEAM_CRITERION_NAMES: Record<string, string> = {
  T1: '입장과 논증 구성',
  T2: '근거의 적절한 사용',
  T3: '질문·답변·반론',
  T4: '쟁점 종합과 팀 발전',
};

function toTeam(teamSide: string): TranscriptLine['team'] {
  return ['AFF', 'PRO', 'aff', 'pro', '찬성'].includes(teamSide) ? '찬성' : '반대';
}

const TEAM_SIDE_COLORS: Record<TeamSide, { accent: string; soft: string; headBg: string }> = {
  찬성: { accent: '#8FC63D', soft: '#F1FAE4', headBg: '#A9D468' },
  반대: { accent: '#F4611E', soft: '#FFF2EA', headBg: '#EE8F52' },
};

function getEvaluationStatusMessage(status: StudentDebateDetailResponse['evaluationStatus']) {
  if (status === 'NOT_STARTED') return '토론이 종료되면 AI 평가가 시작돼요.';
  if (status === 'IN_PROGRESS')
    return 'AI가 토론 내용을 분석하고 있어요. 잠시 후 다시 확인해 주세요.';
  if (status === 'FAILED') return 'AI 평가 생성에 실패했어요. 선생님에게 확인을 요청해 주세요.';
  return '';
}

function formatTime(value: string) {
  return new Date(value).toLocaleTimeString('ko-KR', { hour: '2-digit', minute: '2-digit' });
}

function toDiscussionResult(
  detail: StudentDebateDetailResponse,
  studentName: string,
  viewedUserId?: number,
): DiscussionResult {
  return {
    roomTitle: `${detail.roomName} · ${detail.debateTopic}`,
    roomDate: new Date(detail.createdAt).toLocaleDateString('ko-KR'),
    evaluationStatus: detail.evaluationStatus,
    personalEval: (detail.personalEvaluation?.criteria ?? []).map((criterion) => ({
      name: CRITERION_NAMES[criterion.criterionCode] ?? criterion.criterionCode,
      level: toLevel(criterion.speechScore),
      overall: criterion.observation,
      improve: criterion.improvement,
    })),
    teams: detail.teamEvaluations.map((team) => {
      const side = toTeam(team.side);
      const colors = TEAM_SIDE_COLORS[side];
      return {
        side,
        ...colors,
        members: team.teamName,
        strategy: team.strategySummary || team.priorityImprovement,
        criteria: team.criteria.map((criterion) => ({
          name: TEAM_CRITERION_NAMES[criterion.criterionCode] ?? criterion.criterionCode,
          level: toLevel(criterion.speechScore),
          behavior: criterion.observation,
          improve: criterion.improvement,
        })),
      };
    }),
    transcript: detail.transcripts.map((transcript) => {
      const report = transcript.aiReports[0];
      const isViewedStudent = viewedUserId !== undefined && transcript.userId === viewedUserId;
      return {
        userId: transcript.userId,
        speaker: transcript.name ?? (isViewedStudent ? studentName : '참가자'),
        team: toTeam(transcript.teamSide),
        avatarId: findAvatarByProfileImageId(transcript.profileImageId).id,
        phase: transcript.roleName,
        time: formatTime(transcript.spokenAt),
        text: transcript.content,
        fb: report
          ? {
              type: report.improvement ? ('tip' as const) : ('good' as const),
              text: [report.observation, report.improvement, report.suggestedPhrase]
                .filter(Boolean)
                .join(' '),
            }
          : undefined,
      };
    }),
  };
}

const Content = styled.div`
  padding: ${({ theme }) => theme.spacing['2xl']} 28px;
`;

const RoomInfo = styled.div`
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const RoomTopicLine = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.text};
`;

const Column = styled.div`
  flex: 1;
  min-width: 0;
`;

const EvalTabRow = styled.div`
  flex-shrink: 0;
  display: flex;
  gap: ${({ theme }) => theme.spacing['2xs']};
`;

const EvalTabButton = styled(Button)`
  white-space: nowrap;

  &:hover:not(:disabled) {
    background: ${({ theme }) => theme.colors.primaryHover};
    color: ${({ theme }) => theme.colors.white};
  }
`;

const SectionHeaderRow = styled.div`
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const PersonalAvatar = styled.div`
  flex-shrink: 0;
  width: 46px;
  height: 46px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
`;

const PersonalAvatarImg = styled.img`
  width: 100%;
  height: 100%;
  object-fit: cover;
`;

const SectionHeaderText = styled.div`
  flex: 1;
  min-width: 0;
`;

const SectionTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
`;

const SectionSubtitle = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const EvalGrid = styled.div`
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: ${({ theme }) => theme.spacing.sm};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    grid-template-columns: 1fr;
  }
`;

const EvalCard = styled(Card)``;

const TeamGrid = styled.div`
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: ${({ theme }) => theme.spacing.xl};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    grid-template-columns: 1fr;
  }
`;

const TeamCard = styled.div`
  display: flex;
  flex-direction: column;
  border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
  border-radius: ${({ theme }) => theme.radii.xl};
  overflow: hidden;
  background: ${({ theme }) => theme.colors.backwhite};
`;

const TeamCardHead = styled.div<{ $bg: string }>`
  padding: ${({ theme }) => theme.spacing.lg} ${({ theme }) => theme.spacing.xl};
  background: ${({ $bg }) => $bg};
`;

const TeamCardHeadTitle = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  color: ${({ theme }) => theme.colors.white};
`;

const TeamCardBody = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
  padding: ${({ theme }) => theme.spacing.lg} ${({ theme }) => theme.spacing.xl}
    ${({ theme }) => theme.spacing.xl};
`;

const TeamMembers = styled.div<{ $bg: string }>`
  font-size: ${({ theme }) => theme.fontSizes.md};
  color: ${({ theme }) => theme.colors.text};
  background: ${({ $bg }) => $bg};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
`;

const StrategyBox = styled.div<{ $bg: string }>`
  border: 1px solid ${({ $bg }) => $bg};
  background: ${({ $bg }) => $bg};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: 11px 13px;
`;

const StrategyLabel = styled.div<{ $color: string }>`
  font-size: ${({ theme }) => theme.fontSizes.md};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ $color }) => $color};
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
`;

const StrategyText = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: 1.6;
  color: ${({ theme }) => theme.colors.text};
`;

const CriteriaList = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
`;

const CriterionRow = styled.div``;

const CriterionHeadRow = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing.xs};
`;

const CriterionName = styled.span`
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ theme }) => theme.colors.text};
  font-size: 16px;
`;

const CriterionLevel = styled.span`
  margin-left: auto;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const ToggleButton = styled.button<{ $open: boolean; $accent: string; $soft: string }>`
  flex-shrink: 0;
  width: 26px;
  height: 26px;
  border-radius: ${({ theme }) => theme.radii.sm};
  font-size: 10px;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px solid ${({ $open, $accent, theme }) => ($open ? $accent : theme.colors.border)};
  background: ${({ $open, $soft, theme }) => ($open ? $soft : theme.colors.backwhite)};
  color: ${({ $open, $accent, theme }) => ($open ? $accent : theme.colors.textSubtle)};
`;

const Bars = styled.div`
  display: flex;
  gap: 5px;
`;

const Bar = styled.div<{ $filled: boolean; $color: string }>`
  flex: 1;
  height: 8px;
  border-radius: ${({ theme }) => theme.radii.sm};
  background: ${({ theme }) => theme.colors.borderMuted};
  ${({ $filled, $color }) =>
    $filled &&
    css`
      background: ${$color};
    `}
`;

const CriterionPanel = styled.div<{ $bg: string }>`
  background: ${({ $bg }) => $bg};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: 11px 13px;
  margin-top: ${({ theme }) => theme.spacing.sm};
  display: flex;
  flex-direction: column;
  gap: 7px;
`;

const PanelLabel = styled.div<{ $color: string }>`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ $color }) => $color};
  margin-bottom: 2px;
`;

const PanelText = styled.div`
  font-size: 14px;
  line-height: 1.55;
  color: ${({ theme }) => theme.colors.text};
`;

const EvalCardHeader = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const EvalCardName = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const levelBadgeStyles: Record<Level, ReturnType<typeof css>> = {
  '개선 필요': css`
    background: ${({ theme }) => theme.colors.dangerLight};
    color: ${({ theme }) => theme.colors.dangerHover};
  `,
  '부분 수행': css`
    background: #fbedcf;
    color: #9c6a12;
  `,
  잘함: css`
    background: ${({ theme }) => theme.colors.secondaryLight};
    color: ${({ theme }) => theme.colors.secondaryPressed};
  `,
  '판단 불가': css`
    background: ${({ theme }) => theme.colors.surfaceMuted};
    color: ${({ theme }) => theme.colors.textMuted};
  `,
};

const LevelBadge = styled.span<{ $level: Level }>`
  font-size: ${({ theme }) => theme.fontSizes.xs};
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: ${({ theme }) => theme.spacing['2xs']} ${({ theme }) => theme.spacing.sm};
  ${({ $level }) => levelBadgeStyles[$level]}
`;

const levelBarColor: Record<Level, ReturnType<typeof css>> = {
  '개선 필요': css`
    background: ${({ theme }) => theme.colors.danger};
  `,
  '부분 수행': css`
    background: #e8a33d;
  `,
  잘함: css`
    background: ${({ theme }) => theme.colors.secondary};
  `,
  '판단 불가': css`
    background: ${({ theme }) => theme.colors.borderMuted};
  `,
};

const EvalBars = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing['2xs']};
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const EvalBar = styled.div<{ $filled: boolean; $level: Level }>`
  flex: 1;
  height: 10px;
  border-radius: ${({ theme }) => theme.radii.sm};
  background: ${({ theme }) => theme.colors.borderMuted};
  ${({ $filled, $level }) => $filled && levelBarColor[$level]}
`;

const EvalNoteBox = styled.div<{ $tone: 'neutral' | 'positive' }>`
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.loose};
  color: ${({ theme }) => theme.colors.text};

  ${({ $tone, theme }) =>
    $tone === 'positive'
      ? css`
          background: ${theme.colors.secondaryLight};
        `
      : css`
          background: ${theme.colors.surface};
          border: 1px solid ${theme.colors.borderMuted};
        `}
`;

const EvalNoteLabel = styled.div<{ $tone: 'neutral' | 'positive' }>`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  margin-bottom: ${({ theme }) => theme.spacing['2xs']};
  color: ${({ $tone, theme }) => ($tone === 'positive' ? theme.colors.secondaryPressed : theme.colors.accentHover)};
`;

const EvalNoteStack = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const TranscriptButton = styled(Button)`
  flex-shrink: 0;
  white-space: nowrap;
`;

const TranscriptHeader = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.lg};
`;

const TranscriptTitleBlock = styled.div`
  flex: 1;
  min-width: 0;
`;

const TranscriptSubtitle = styled.div`
  margin-top: 2px;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const TranscriptCloseButton = styled.button`
  flex-shrink: 0;
  width: 34px;
  height: 34px;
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

const TranscriptList = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
  max-height: 55vh;
  overflow-y: auto;
  padding-right: ${({ theme }) => theme.spacing['2xs']};
`;

const teamRowStyle: Record<'찬성' | '반대', ReturnType<typeof css>> = {
  찬성: css`
    border: 1px solid #dcebc4;
    background: #f7fbef;
  `,
  반대: css`
    border: 1px solid #f3dec2;
    background: #fef6ec;
  `,
};

const TranscriptRow = styled.div<{ $team: '찬성' | '반대' }>`
  display: flex;
  gap: ${({ theme }) => theme.spacing.md};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.lg};
  ${({ $team }) => teamRowStyle[$team]}
`;

const TranscriptAvatar = styled.div<{ $isMe: boolean }>`
  flex-shrink: 0;
  width: 38px;
  height: 38px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
  ${({ $isMe, theme }) =>
    $isMe &&
    css`
      box-shadow: 0 0 0 3px ${theme.colors.primary};
    `}
`;

const TranscriptAvatarImg = styled.img`
  width: 135%;
  height: 135%;
  max-width: none;
  object-fit: cover;
`;

const TranscriptBody = styled.div`
  flex: 1;
  min-width: 0;
`;

const TranscriptMetaRow = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xs};
  flex-wrap: wrap;
  margin-bottom: ${({ theme }) => theme.spacing.xs};
`;

const TranscriptSpeaker = styled.span<{ $isMe: boolean }>`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: 13.5px;
  color: ${({ $isMe, theme }) => ($isMe ? theme.colors.primaryHover : theme.colors.text)};
`;

const teamTagStyle: Record<'찬성' | '반대', ReturnType<typeof css>> = {
  찬성: css`
    color: ${({ theme }) => theme.colors.secondaryPressed};
    background: #e3f2cc;
  `,
  반대: css`
    color: ${({ theme }) => theme.colors.accentHover};
    background: #fce7c6;
  `,
};

const TranscriptTeamTag = styled.span<{ $team: '찬성' | '반대' }>`
  font-size: 11px;
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 3px ${({ theme }) => theme.spacing.sm};
  ${({ $team }) => teamTagStyle[$team]}
`;

const TranscriptMeTag = styled.span`
  font-size: 10.5px;
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 3px ${({ theme }) => theme.spacing.sm};
  color: ${({ theme }) => theme.colors.white};
  background: ${({ theme }) => theme.colors.primary};
`;

const TranscriptPhaseTag = styled.span`
  font-size: 11px;
  color: ${({ theme }) => theme.colors.textSubtle};
  background: ${({ theme }) => theme.colors.borderMuted};
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 3px ${({ theme }) => theme.spacing.sm};
`;

const TranscriptTime = styled.span`
  margin-left: auto;
  font-size: 11px;
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const TranscriptText = styled.div<{ $isMe: boolean }>`
  font-size: 13px;
  line-height: 1.7;
  color: ${({ $isMe, theme }) => ($isMe ? '#4a3a28' : theme.colors.text)};
  font-weight: ${({ $isMe, theme }) => ($isMe ? theme.fontWeights.bold : theme.fontWeights.regular)};
`;

const TranscriptFeedback = styled.div<{ $type: 'good' | 'tip' }>`
  margin-top: ${({ theme }) => theme.spacing.sm};
  font-size: 12px;
  line-height: 1.6;
  border-radius: 0 ${({ theme }) => theme.radii.sm} ${({ theme }) => theme.radii.sm} 0;
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing.md};
  background: ${({ theme }) => theme.colors.backwhite};
  border-left: 3px solid
    ${({ $type, theme }) => ($type === 'good' ? theme.colors.secondary : theme.colors.accentHover)};
  box-shadow: ${({ theme }) => theme.shadows.sm};
  color: ${({ theme }) => theme.colors.text};
`;

const TranscriptFeedbackHead = styled.b<{ $type: 'good' | 'tip' }>`
  color: ${({ $type, theme }) => ($type === 'good' ? theme.colors.secondaryPressed : theme.colors.accentHover)};
`;

const EmptyState = styled.div`
  padding: ${({ theme }) => theme.spacing.xl};
  border-radius: ${({ theme }) => theme.radii.md};
  border: 1px dashed ${({ theme }) => theme.colors.border};
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

interface ResultPageProps {
  role?: PageRole;
}

export function ResultPage({ role = 'student' }: ResultPageProps) {
  const { discussionId } = useParams<{ discussionId: string }>();
  const [searchParams] = useSearchParams();
  const { user } = useCurrentUser();
  const [isTranscriptOpen, setIsTranscriptOpen] = useState(false);
  const [activeTab, setActiveTab] = useState<'personal' | 'team'>('personal');
  const [openCriteria, setOpenCriteria] = useState<Record<string, boolean>>({});
  const [studentResult, setStudentResult] = useState<DiscussionResult>();
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState('');

  // 선생님 모드: URL search params에서 학생 정보를 가져옴
  const studentName = role === 'teacher' ? (searchParams.get('studentName') ?? '') : user.name;
  const studentAvatarId = role === 'teacher' ? searchParams.get('studentAvatarId') : null;
  const studentAvatar = studentAvatarId
    ? (AVATARS.find((a) => a.id === studentAvatarId) ?? AVATARS[0])
    : findAvatarByProfileImageId(user.profileImageId);

  const teacherProfileImageIdParam =
    role === 'teacher' ? searchParams.get('teacherProfileImageId') : null;
  const teacherAvatar = teacherProfileImageIdParam
    ? findAvatarByProfileImageId(Number(teacherProfileImageIdParam))
    : (AVATARS.find((a) => a.id === 'tiger') ?? AVATARS[0]);
  const data = studentResult;

  useEffect(() => {
    const debateRoomId = Number(discussionId);
    if (!Number.isSafeInteger(debateRoomId) || debateRoomId <= 0) {
      setLoadError('올바른 토론방 번호가 아니에요.');
      setIsLoading(false);
      return;
    }

    let cancelled = false;
    setIsLoading(true);
    setLoadError('');
    const groupId = Number(searchParams.get('groupId'));
    const studentId = Number(searchParams.get('studentId'));
    const viewedUserId = role === 'teacher' ? studentId : Number(user.id);
    const request =
      role === 'teacher'
        ? Number.isSafeInteger(groupId) &&
          groupId > 0 &&
          Number.isSafeInteger(studentId) &&
          studentId > 0
          ? fetchStudentDebate(groupId, studentId, debateRoomId)
          : Promise.reject(new Error('학생 또는 그룹 정보가 올바르지 않아요.'))
        : fetchMyDebate(debateRoomId);

    request
      .then((detail) => {
        if (!cancelled) {
          setStudentResult(toDiscussionResult(detail, studentName, viewedUserId));
        }
      })
      .catch((error) => {
        if (!cancelled) {
          setLoadError(error instanceof Error ? error.message : '토론 결과를 불러오지 못했어요.');
        }
      })
      .finally(() => {
        if (!cancelled) setIsLoading(false);
      });

    return () => {
      cancelled = true;
    };
  }, [discussionId, role, searchParams, studentAvatar.id, studentName, user.id, user.name]);

  // 개인 평가는 토론 참여자 본인만 볼 수 있다. 관전자는 팀 결과 화면에서 이 페이지로
  // 오는 경로 자체가 없지만, URL을 직접 입력해 들어오는 경우까지 막는다.
  // TODO: 참여 여부를 서버에서 검증하기 전까지는 클라이언트 쿼리 파라미터에 의존하는
  // 임시 가드라 URL을 조작하면 우회 가능하다. 실제 인증이 붙으면 교체해야 한다.
  const isSpectator = role === 'student' && searchParams.get('spectator') === '1';

  if (isSpectator) {
    return (
      <>
        <AppHeader
          title="토론 결과"
          role={role}
          avatarSrc={studentAvatar.icon}
          avatarAlt={studentAvatar.label}
        />
        <Content>
          <EmptyState>이 결과는 토론에 참여한 학생만 볼 수 있어요.</EmptyState>
        </Content>
      </>
    );
  }

  if (isLoading) {
    return (
      <>
        <AppHeader
          title="토론 결과"
          role={role}
          avatarSrc={studentAvatar.icon}
          avatarAlt={studentAvatar.label}
        />
        <Content>
          <EmptyState>토론 결과를 불러오는 중이에요.</EmptyState>
        </Content>
      </>
    );
  }

  if (loadError) {
    return (
      <>
        <AppHeader
          title="토론 결과"
          role={role}
          avatarSrc={studentAvatar.icon}
          avatarAlt={studentAvatar.label}
        />
        <Content>
          <EmptyState>{loadError}</EmptyState>
        </Content>
      </>
    );
  }

  if (!data) {
    return (
      <>
        <AppHeader
          title="토론 결과"
          role={role}
          avatarSrc={role === 'teacher' ? teacherAvatar.icon : studentAvatar.icon}
          avatarAlt={role === 'teacher' ? teacherAvatar.label : studentAvatar.label}
        />
        <Content>
          <EmptyState>이 토론의 결과는 아직 준비되지 않았어요.</EmptyState>
        </Content>
      </>
    );
  }

  const { roomTitle, roomDate, evaluationStatus, personalEval, teams, transcript } = data;
  const evaluationStatusMessage = getEvaluationStatusMessage(evaluationStatus);
  const orderedTeams = [...teams].sort((a, b) => SIDE_ORDER[a.side] - SIDE_ORDER[b.side]);
  const toggleCriterion = (key: string) => {
    setOpenCriteria((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  return (
    <>
      <AppHeader
        title={role === 'teacher' ? `${studentName} 학생 토론 결과` : '토론 끝! AI 평가 결과'}
        role={role}
        avatarSrc={role === 'teacher' ? teacherAvatar.icon : studentAvatar.icon}
        avatarAlt={role === 'teacher' ? teacherAvatar.label : studentAvatar.label}
      />
      <Content>
        <RoomInfo>
          <RoomTopicLine>
            {roomTitle} · {roomDate}
          </RoomTopicLine>
          {!evaluationStatusMessage && (
            <EvalTabRow>
              <EvalTabButton
                type="button"
                variant={activeTab === 'personal' ? 'primary' : 'outline'}
                size="sm"
                onClick={() => setActiveTab('personal')}
              >
                개인 평가
              </EvalTabButton>
              <EvalTabButton
                type="button"
                variant={activeTab === 'team' ? 'primary' : 'outline'}
                size="sm"
                onClick={() => setActiveTab('team')}
              >
                팀별 평가
              </EvalTabButton>
            </EvalTabRow>
          )}
        </RoomInfo>

        {evaluationStatusMessage ? (
          <EmptyState>{evaluationStatusMessage}</EmptyState>
        ) : (
          <Column>
            {activeTab === 'personal' ? (
              <>
                <SectionHeaderRow>
                  <PersonalAvatar>
                    <PersonalAvatarImg src={studentAvatar.icon} alt={studentAvatar.label} />
                  </PersonalAvatar>
                  <SectionHeaderText>
                    <SectionTitle>{studentName}님의 개인 평가</SectionTitle>
                    <SectionSubtitle>이번 토론에서 관찰된 수행 수준</SectionSubtitle>
                  </SectionHeaderText>
                  <TranscriptButton
                    variant="secondary"
                    size="sm"
                    onClick={() => setIsTranscriptOpen(true)}
                  >
                    토론 내역 다시보기
                  </TranscriptButton>
                </SectionHeaderRow>

                {personalEval.length === 0 && (
                  <EmptyState>아직 개인 평가가 준비되지 않았어요.</EmptyState>
                )}
                <EvalGrid>
                  {personalEval.map((item) => (
                    <EvalCard key={item.name} size="sm">
                      <EvalCardHeader>
                        <EvalCardName>{item.name}</EvalCardName>
                        <LevelBadge $level={item.level}>{item.level}</LevelBadge>
                      </EvalCardHeader>
                      <EvalBars>
                        {[1, 2, 3].map((step) => (
                          <EvalBar
                            key={step}
                            $filled={step <= LEVEL_FILL[item.level]}
                            $level={item.level}
                          />
                        ))}
                      </EvalBars>
                      <EvalNoteStack>
                        <EvalNoteBox $tone="positive">
                          <EvalNoteLabel $tone="positive">총평</EvalNoteLabel>
                          {item.overall}
                        </EvalNoteBox>
                        <EvalNoteBox $tone="neutral">
                          <EvalNoteLabel $tone="neutral">개선점</EvalNoteLabel>
                          {item.improve}
                        </EvalNoteBox>
                      </EvalNoteStack>
                    </EvalCard>
                  ))}
                </EvalGrid>
              </>
            ) : (
              <>
                <SectionHeaderRow>
                  <SectionHeaderText>
                    <SectionTitle>팀별 평가</SectionTitle>
                    <SectionSubtitle>그룹 친구들 모두 공개</SectionSubtitle>
                  </SectionHeaderText>
                  <TranscriptButton
                    variant="secondary"
                    size="sm"
                    onClick={() => setIsTranscriptOpen(true)}
                  >
                    토론 내역 다시보기
                  </TranscriptButton>
                </SectionHeaderRow>

                {orderedTeams.length === 0 ? (
                  <EmptyState>팀 평가는 아직 준비되지 않았어요.</EmptyState>
                ) : (
                  <TeamGrid>
                    {orderedTeams.map((team) => (
                      <TeamCard key={team.side}>
                        <TeamCardHead $bg={team.headBg}>
                          <TeamCardHeadTitle>{team.side} 팀</TeamCardHeadTitle>
                        </TeamCardHead>
                        <TeamCardBody>
                          <TeamMembers $bg={team.soft}>{team.members}</TeamMembers>
                          <StrategyBox $bg={team.soft}>
                            <StrategyLabel $color={team.accent}>전략 요약</StrategyLabel>
                            <StrategyText>{team.strategy}</StrategyText>
                          </StrategyBox>

                          <CriteriaList>
                            {team.criteria.length === 0 && (
                              <EmptyState>팀 평가 기준이 아직 준비되지 않았어요.</EmptyState>
                            )}
                            {team.criteria.map((criterion, criterionIndex) => {
                              const key = `${team.side}-${criterionIndex}`;
                              const isOpen = !!openCriteria[key];
                              return (
                                <CriterionRow key={criterion.name}>
                                  <CriterionHeadRow>
                                    <CriterionName>{criterion.name}</CriterionName>
                                    <CriterionLevel>{criterion.level}</CriterionLevel>
                                    <ToggleButton
                                      type="button"
                                      $open={isOpen}
                                      $accent={team.accent}
                                      $soft={team.soft}
                                      onClick={() => toggleCriterion(key)}
                                      title="총평·개선점 보기"
                                      aria-label="총평·개선점 보기"
                                      aria-expanded={isOpen}
                                    >
                                      {isOpen ? '▲' : '▼'}
                                    </ToggleButton>
                                  </CriterionHeadRow>
                                  <Bars>
                                    {[1, 2, 3].map((step) => (
                                      <Bar
                                        key={step}
                                        $filled={step <= LEVEL_FILL[criterion.level]}
                                        $color={team.accent}
                                      />
                                    ))}
                                  </Bars>
                                  {isOpen && (
                                    <CriterionPanel $bg={team.soft}>
                                      <div>
                                        <PanelLabel $color={team.accent}>총평</PanelLabel>
                                        <PanelText>{criterion.behavior}</PanelText>
                                      </div>
                                      <div>
                                        <PanelLabel $color="#8A7B68">개선점</PanelLabel>
                                        <PanelText>{criterion.improve}</PanelText>
                                      </div>
                                    </CriterionPanel>
                                  )}
                                </CriterionRow>
                              );
                            })}
                          </CriteriaList>
                        </TeamCardBody>
                      </TeamCard>
                    ))}
                  </TeamGrid>
                )}
              </>
            )}
          </Column>
        )}
      </Content>

      <Modal isOpen={isTranscriptOpen} onClose={() => setIsTranscriptOpen(false)} maxWidth="600px">
        <TranscriptHeader>
          <TranscriptTitleBlock>
            <SectionTitle>토론 내역 다시보기</SectionTitle>
            <TranscriptSubtitle>
              {roomTitle} · 음성이 자동으로 텍스트로 기록됐어요
            </TranscriptSubtitle>
          </TranscriptTitleBlock>
          <TranscriptCloseButton
            type="button"
            onClick={() => setIsTranscriptOpen(false)}
            title="닫기"
            aria-label="닫기"
          >
            ✕
          </TranscriptCloseButton>
        </TranscriptHeader>
        <TranscriptList>
          {transcript.length === 0 && <EmptyState>저장된 발언 기록이 없어요.</EmptyState>}
          {transcript.map((line, index) => {
            const viewedUserId =
              role === 'teacher' ? Number(searchParams.get('studentId')) : Number(user.id);
            const isMe =
              Number.isSafeInteger(viewedUserId) && line.userId !== undefined
                ? line.userId === viewedUserId
                : line.speaker === studentName;
            const avatar = AVATARS.find((a) => a.id === line.avatarId) ?? AVATARS[0];
            return (
              <TranscriptRow key={index} $team={line.team}>
                <TranscriptAvatar $isMe={isMe}>
                  <TranscriptAvatarImg src={avatar.icon} alt={avatar.label} />
                </TranscriptAvatar>
                <TranscriptBody>
                  <TranscriptMetaRow>
                    <TranscriptSpeaker $isMe={isMe}>{line.speaker}</TranscriptSpeaker>
                    {isMe && <TranscriptMeTag>나</TranscriptMeTag>}
                    <TranscriptTeamTag $team={line.team}>
                      {line.team === '찬성' ? '찬성' : '반대'}
                    </TranscriptTeamTag>
                    <TranscriptPhaseTag>{line.phase}</TranscriptPhaseTag>
                    <TranscriptTime>⏱ {line.time}</TranscriptTime>
                  </TranscriptMetaRow>
                  <TranscriptText $isMe={isMe}>{line.text}</TranscriptText>
                  {line.fb && (
                    <TranscriptFeedback $type={line.fb.type}>
                      <TranscriptFeedbackHead $type={line.fb.type}>
                        {line.fb.type === 'good' ? '잘한 점 ·' : '이렇게 해봐요 ·'}
                      </TranscriptFeedbackHead>{' '}
                      {line.fb.text}
                    </TranscriptFeedback>
                  )}
                </TranscriptBody>
              </TranscriptRow>
            );
          })}
        </TranscriptList>
      </Modal>
    </>
  );
}
