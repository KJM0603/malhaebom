import { useEffect, useState } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import {
  fetchDebateRoomTeamEvaluations,
  fetchMyDebate,
  type DebateRoomTeamEvaluationResponse,
  type StudentDebateDetailResponse,
} from '../api/student';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';

type PageRole = 'student' | 'teacher';

type Level = '개선 필요' | '부분 수행' | '잘함';

type TeamSide = '찬성' | '반대';

const SIDE_ORDER: Record<TeamSide, number> = {
  찬성: 0,
  반대: 1,
};

interface TeamCriterion {
  name: string;
  level: Level;
  behavior: string;
  improve: string;
}

interface TeamResult {
  side: TeamSide;
  accent: string;
  soft: string;
  headBg: string;
  members: string;
  strategy: string;
  criteria: TeamCriterion[];
}

interface TeamResultData {
  roomTitle: string;
  roomTopic: string;
  evaluationStatus: DebateRoomTeamEvaluationResponse['evaluationStatus'];
  teams: TeamResult[];
}

const LEVEL_FILL: Record<Level, number> = {
  '개선 필요': 1,
  '부분 수행': 2,
  잘함: 3,
};

const TEAM_CRITERION_NAMES: Record<string, string> = {
  T1: '입장과 논증 구성',
  T2: '근거의 적절한 사용',
  T3: '질문·답변·반론',
  T4: '쟁점 종합과 팀 발전',
};

function toLevel(speechScore: string): Level {
  if (['잘함', '매우 잘함', '우수', 'strong', 'STRONG'].includes(speechScore)) return '잘함';
  if (['부분수행', '부분 수행', '보통', 'partial', 'PARTIAL'].includes(speechScore)) {
    return '부분 수행';
  }
  return '개선 필요';
}

function toTeamSide(side: string): TeamSide {
  return ['AFF', 'PRO', 'aff', 'pro', '찬성'].includes(side) ? '찬성' : '반대';
}

function getEvaluationStatusMessage(status: DebateRoomTeamEvaluationResponse['evaluationStatus']) {
  if (status === 'NOT_STARTED') return '토론이 종료되면 AI 팀 평가가 시작돼요.';
  if (status === 'IN_PROGRESS')
    return 'AI가 팀별 토론 내용을 분석하고 있어요. 잠시 후 다시 확인해 주세요.';
  if (status === 'FAILED') return 'AI 팀 평가 생성에 실패했어요. 선생님에게 확인을 요청해 주세요.';
  return '';
}

function toTeamResultData(
  detail: StudentDebateDetailResponse | DebateRoomTeamEvaluationResponse,
): TeamResultData {
  return {
    roomTitle: detail.roomName,
    roomTopic: detail.debateTopic,
    evaluationStatus: detail.evaluationStatus,
    teams: detail.teamEvaluations.map((team) => {
      const side = toTeamSide(team.side);
      const accent = side === '찬성' ? '#8FC63D' : '#F4611E';
      const soft = side === '찬성' ? '#F1FAE4' : '#FFF2EA';
      const headBg = side === '찬성' ? '#A9D468' : '#EE8F52';
      return {
        side,
        accent,
        soft,
        headBg,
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
  };
}

const TEAM_RESULT_DATA: Record<string, TeamResultData> = {
  r1: {
    roomTitle: '일회용품 금지 토론',
    roomTopic: '일회용품 사용을 규제해야 한다',
    evaluationStatus: 'COMPLETED',
    teams: [
      {
        side: '찬성',
        accent: '#8FC63D',
        soft: '#F1FAE4',
        headBg: '#A9D468',
        members: '최유나 · 이서연 · 박도현',
        strategy:
          '"버리는 음식만큼 다시 만드는 사회적 비용"을 핵심 논지로 잡고, 벌점이 습관을 바꾸는 효과를 사례로 앞세웠어요. 반대측 반박에는 "교육 먼저, 벌점은 보조"라는 단계론으로 맞받았어요.',
        criteria: [
          {
            name: '입장과 논증 구성',
            level: '잘함',
            behavior: '상대의 핵심 주장을 정확히 짚어 대응했어요.',
            improve: '주장과 근거의 연결을 한 문장 더 보완해봐요.',
          },
          {
            name: '근거의 활용',
            level: '부분 수행',
            behavior: '근거를 사례와 함께 구체적으로 제시했어요.',
            improve: '수치·출처를 덧붙이면 설득력이 커져요.',
          },
          {
            name: '질문·답변·반론',
            level: '잘함',
            behavior: '질문 의도를 파악해 침착하게 답변했어요.',
            improve: '반박 뒤 우리 근거를 다시 강조해봐요.',
          },
          {
            name: '쟁점 종합과 팀 발전',
            level: '부분 수행',
            behavior: '토론 흐름을 정리하며 쟁점을 종합했어요.',
            improve: '남은 쟁점을 끝까지 짚어주면 좋아요.',
          },
        ],
      },
      {
        side: '반대',
        accent: '#F4611E',
        soft: '#FFF2EA',
        headBg: '#EE8F52',
        members: '김민준 · 문하람 · 정하늘',
        strategy:
          '"벌점은 수치가 아니라 배움"이라며 처벌보다 식생활 교육이 먼저라는 대안을 제시했어요. 찬성측의 "비용" 논리를 "벌점 운영 자체의 부담"으로 되넘겨 역으로 반박했고, 실패 사례로 설득력을 높였어요.',
        criteria: [
          {
            name: '입장과 논증 구성',
            level: '부분 수행',
            behavior: '상대의 핵심 주장을 정확히 짚어 대응했어요.',
            improve: '주장과 근거의 연결을 한 문장 더 보완해봐요.',
          },
          {
            name: '근거의 활용',
            level: '잘함',
            behavior: '근거를 사례와 함께 구체적으로 제시했어요.',
            improve: '수치·출처를 덧붙이면 설득력이 커져요.',
          },
          {
            name: '질문·답변·반론',
            level: '부분 수행',
            behavior: '질문 의도를 파악해 침착하게 답변했어요.',
            improve: '반박 뒤 우리 근거를 다시 강조해봐요.',
          },
          {
            name: '쟁점 종합과 팀 발전',
            level: '잘함',
            behavior: '토론 흐름을 정리하며 쟁점을 종합했어요.',
            improve: '남은 쟁점을 끝까지 짚어주면 좋아요.',
          },
        ],
      },
    ],
  },
};

void TEAM_RESULT_DATA;

const Content = styled.div`
  padding: ${({ theme }) => theme.spacing['2xl']} 28px;
`;

const RoomInfo = styled.div`
  margin-bottom: ${({ theme }) => theme.spacing.xl};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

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

const NextButtonRow = styled.div`
  display: flex;
  justify-content: center;
  margin-top: ${({ theme }) => theme.spacing['2xl']};
`;

const NextButton = styled(Button)`
  min-width: 280px;
`;

const EmptyState = styled.div`
  padding: ${({ theme }) => theme.spacing.xl};
  border-radius: ${({ theme }) => theme.radii.md};
  border: 1px dashed ${({ theme }) => theme.colors.border};
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const LoadingPage = styled.div`
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 60vh;
  background: ${({ theme }) => theme.colors.background};
`;

const LoadingWrap = styled(Card)`
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.xl};
  width: 100%;
  max-width: 560px;
  padding: ${({ theme }) => theme.spacing['4xl']} ${({ theme }) => theme.spacing['3xl']};
  text-align: center;
`;

const LoadingTitle = styled.h2`
  margin: 0;
  color: ${({ theme }) => theme.colors.text};
  font-size: 24px;
`;

const LoadingSubtitle = styled.p`
  margin: 0;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: 18px;
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const ProgressTrack = styled.div`
  width: 100%;
  height: 10px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  overflow: hidden;
`;

const ProgressFill = styled.div<{ $percent: number }>`
  width: ${({ $percent }) => $percent}%;
  height: 100%;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.primary};
  transition: width 0.4s ease;
`;

const ProgressLabel = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: 16px;
  color: ${({ theme }) => theme.colors.primary};
`;

const AlmostDoneText = styled.div<{ $visible: boolean }>`
  margin-top: 4px;
  font-size: 14px;
  color: ${({ theme }) => theme.colors.textMuted};
  visibility: ${({ $visible }) => ($visible ? 'visible' : 'hidden')};
`;

function TeamResultLoadingScreen() {
  const [percent, setPercent] = useState(0);
  const [dots, setDots] = useState(1);

  useEffect(() => {
    const interval = setInterval(() => {
      // 실제 진행률을 알 수 없어서 99%까지는 점점 느려지며 채우고, 응답이 오면 화면이 바로 결과로 전환된다.
      setPercent((current) => {
        if (current >= 99) return current;
        const step = Math.max(0.15, (99 - current) / 40);
        return Math.min(99, current + step);
      });
    }, 300);
    return () => clearInterval(interval);
  }, []);

  useEffect(() => {
    const interval = setInterval(() => {
      setDots((current) => (current >= 3 ? 1 : current + 1));
    }, 500);
    return () => clearInterval(interval);
  }, []);

  const isAlmostDone = percent >= 99;
  const dotText = '.'.repeat(dots);

  return (
    <LoadingPage>
      <LoadingWrap size="lg">
        <LoadingTitle>AI가 토론 결과를 분석하고 있어요</LoadingTitle>
        <LoadingSubtitle>
          발언 내용을 살펴보고 팀 평가를 정리하는 중이에요.
          <br />
          잠시만 기다려 주세요.
        </LoadingSubtitle>
        <ProgressTrack>
          <ProgressFill $percent={percent} />
        </ProgressTrack>
        <ProgressLabel>{Math.round(percent)}%</ProgressLabel>
        <AlmostDoneText $visible={isAlmostDone}>조금만 더 기다려 주세요{dotText}</AlmostDoneText>
      </LoadingWrap>
    </LoadingPage>
  );
}

type LoadStatus = 'loading' | 'notFound' | 'ready';

interface TeamResultPageProps {
  role?: PageRole;
}

export function TeamResultPage({ role = 'student' }: TeamResultPageProps) {
  const { roomId } = useParams<{ roomId: string }>();
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { user } = useCurrentUser();
  const [openCriteria, setOpenCriteria] = useState<Record<string, boolean>>({});
  const [status, setStatus] = useState<LoadStatus>('loading');
  const [data, setData] = useState<TeamResultData | undefined>(undefined);

  // 선생님과 관전자는 토론에 직접 참여하지 않으므로 "다음 페이지"(개인 평가) 대신
  // 바로 토론방 목록으로 나가도록 한다.
  const isSpectator = searchParams.get('spectator') === '1';
  const isParticipant = role === 'student' && !isSpectator;

  const studentAvatar = findAvatarByProfileImageId(user.profileImageId);

  useEffect(() => {
    const debateRoomId = Number(roomId);
    if (!Number.isSafeInteger(debateRoomId) || debateRoomId <= 0) {
      setData(undefined);
      setStatus('notFound');
      return;
    }

    let cancelled = false;
    let timeoutId: ReturnType<typeof setTimeout> | undefined;
    setStatus('loading');
    setData(undefined);

    const load = () => {
      const request =
        role === 'teacher' || isSpectator
          ? fetchDebateRoomTeamEvaluations(debateRoomId)
          : fetchMyDebate(debateRoomId);

      request
        .then((detail) => {
          if (cancelled) return;
          const result = toTeamResultData(detail);
          setData(result);
          setStatus('ready');
          if (
            result.evaluationStatus === 'NOT_STARTED' ||
            result.evaluationStatus === 'IN_PROGRESS'
          ) {
            timeoutId = setTimeout(load, 3000);
          }
        })
        .catch(() => {
          if (!cancelled) {
            setData(undefined);
            setStatus('notFound');
          }
        });
    };

    load();

    return () => {
      cancelled = true;
      if (timeoutId) clearTimeout(timeoutId);
    };
  }, [roomId, role, isSpectator]);

  const toggleCriterion = (key: string) => {
    setOpenCriteria((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  const handleNext = () => {
    if (!isParticipant) {
      navigate('/');
      return;
    }
    navigate(`/rooms/${roomId}/result/me`);
  };

  if (status === 'loading') {
    return (
      <>
        <AppHeader
          title="토론 끝! 팀 평가 결과"
          role={role}
          avatarSrc={studentAvatar.icon}
          avatarAlt={studentAvatar.label}
        />
        <Content>
          <TeamResultLoadingScreen />
        </Content>
      </>
    );
  }

  if (status === 'notFound' || !data) {
    return (
      <>
        <AppHeader
          title="토론 끝! 팀 평가 결과"
          role={role}
          avatarSrc={studentAvatar.icon}
          avatarAlt={studentAvatar.label}
        />
        <Content>
          <EmptyState>이 토론의 결과는 아직 준비되지 않았어요.</EmptyState>
        </Content>
      </>
    );
  }

  const { roomTitle, roomTopic, teams } = data;
  const evaluationStatusMessage = getEvaluationStatusMessage(data.evaluationStatus);
  const orderedTeams = [...teams].sort((a, b) => SIDE_ORDER[a.side] - SIDE_ORDER[b.side]);
  const isEvaluationPending =
    data.evaluationStatus === 'NOT_STARTED' ||
    data.evaluationStatus === 'IN_PROGRESS' ||
    data.evaluationStatus === 'FAILED';

  return (
    <>
      <AppHeader
        title="토론 끝! 팀 평가 결과"
        role={role}
        avatarSrc={studentAvatar.icon}
        avatarAlt={studentAvatar.label}
      />
      <Content>
        <RoomInfo>
          {roomTitle} · {roomTopic}
        </RoomInfo>

        {isEvaluationPending ? (
          <TeamResultLoadingScreen />
        ) : evaluationStatusMessage ? (
          <EmptyState>{evaluationStatusMessage}</EmptyState>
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

        {!isEvaluationPending && (
          <NextButtonRow>
            <NextButton size="lg" onClick={handleNext}>
              {isParticipant ? '다음 페이지' : '토론방 목록으로'}
            </NextButton>
          </NextButtonRow>
        )}
      </Content>
    </>
  );
}
