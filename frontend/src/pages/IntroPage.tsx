import { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { Button } from '../components/Button';
import { useScrollReveal } from '../hooks/useScrollReveal';

const float = css`
  @keyframes float {
    0%,
    100% {
      transform: translateY(0);
    }
    50% {
      transform: translateY(-14px);
    }
  }
`;

const Page = styled.div`
  position: relative;
  overflow: hidden;
  background: ${({ theme }) => theme.colors.background};
`;

const Nav = styled.nav`
  position: sticky;
  top: 0;
  z-index: ${({ theme }) => theme.zIndex.sticky};
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: ${({ theme }) => theme.spacing.lg} ${({ theme }) => theme.spacing['3xl']};
  background: ${({ theme }) => theme.colors.backwhite};
  border-bottom: 1px solid ${({ theme }) => theme.colors.borderMuted};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  }
`;

const NavLogo = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  color: ${({ theme }) => theme.colors.primary};
`;

const NavLinks = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing['2xl']};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    gap: ${({ theme }) => theme.spacing.md};
  }
`;

const NavLink = styled.button`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ theme }) => theme.colors.textMuted};

  &:hover {
    color: ${({ theme }) => theme.colors.text};
  }

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    display: none;
  }
`;

const Hero = styled.section`
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing.xl};
  min-height: 90svh;
  padding: ${({ theme }) => theme.spacing['4xl']} ${({ theme }) => theme.spacing.lg};
  text-align: center;
  overflow: hidden;
`;

const HeroBlob = styled.div<{ $bg: string; $top: string; $left: string; $size: string }>`
  ${float}
  position: absolute;
  top: ${({ $top }) => $top};
  left: ${({ $left }) => $left};
  width: ${({ $size }) => $size};
  height: ${({ $size }) => $size};
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ $bg }) => $bg};
  filter: blur(2px);
  opacity: 0.5;
  animation: float 6s ease-in-out infinite;
  pointer-events: none;
`;

const HeroMascot = styled.img`
  ${float}
  position: relative;
  width: 140px;
  height: 140px;
  object-fit: cover;
  animation: float 3.6s ease-in-out infinite;
`;

const Eyebrow = styled.span`
  position: relative;
  border-radius: ${({ theme }) => theme.radii.full};
  padding: ${({ theme }) => theme.spacing['2xs']} ${({ theme }) => theme.spacing.lg};
  background: ${({ theme }) => theme.colors.accentLight};
  color: ${({ theme }) => theme.colors.accentHover};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const HeroTitle = styled.h1`
  position: relative;
  font-size: ${({ theme }) => theme.fontSizes['5xl']};
  color: ${({ theme }) => theme.colors.text};
  max-width: 720px;

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    font-size: ${({ theme }) => theme.fontSizes['3xl']};
  }
`;

const HeroSubtitle = styled.p`
  position: relative;
  max-width: 560px;
  font-size: ${({ theme }) => theme.fontSizes.lg};
  line-height: ${({ theme }) => theme.lineHeights.loose};
  color: ${({ theme }) => theme.colors.textMuted};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    font-size: ${({ theme }) => theme.fontSizes.md};
  }
`;

const ScrollHint = styled.span`
  ${float}
  position: absolute;
  bottom: ${({ theme }) => theme.spacing['3xl']};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textSubtle};
  animation: float 2.4s ease-in-out infinite;
`;

const Section = styled.section`
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: ${({ theme }) => theme.spacing['3xl']};
  max-width: ${({ theme }) => theme.layout.maxWidth};
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing['5xl']} ${({ theme }) => theme.spacing.lg};
`;

const FullSection = styled(Section)`
  position: relative;
  min-height: 100svh;
  justify-content: center;
  overflow: hidden;
`;

const Reveal = styled.div<{ $visible: boolean }>`
  opacity: ${({ $visible }) => ($visible ? 1 : 0)};
  transform: translateY(${({ $visible }) => ($visible ? '0' : '24px')});
  transition:
    opacity 0.6s ease,
    transform 0.6s ease;
  width: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: ${({ theme }) => theme.spacing['3xl']};
`;

const SectionTitle = styled.h2`
  font-size: ${({ theme }) => theme.fontSizes['3xl']};
  color: ${({ theme }) => theme.colors.text};
  text-align: center;

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    font-size: ${({ theme }) => theme.fontSizes['2xl']};
  }
`;

const SectionDesc = styled.p`
  max-width: 560px;
  font-size: ${({ theme }) => theme.fontSizes.md};
  line-height: ${({ theme }) => theme.lineHeights.loose};
  color: ${({ theme }) => theme.colors.textMuted};
  text-align: center;
`;

const phaseFade = css`
  @keyframes phaseFade {
    0% {
      opacity: 0;
      transform: translateY(28px) scale(0.96);
      filter: blur(6px);
    }
    60% {
      filter: blur(0);
    }
    100% {
      opacity: 1;
      transform: translateY(0) scale(1);
      filter: blur(0);
    }
  }
`;

const phaseTitleFade = css`
  @keyframes phaseTitleFade {
    from {
      opacity: 0;
      transform: translateX(-16px);
    }
    to {
      opacity: 1;
      transform: translateX(0);
    }
  }
`;

const PhaseTabs = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const PhaseTab = styled.button<{ $active: boolean }>`
  border-radius: ${({ theme }) => theme.radii.full};
  padding: ${({ theme }) => theme.spacing.sm} ${({ theme }) => theme.spacing['2xl']};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  border: 1.5px solid
    ${({ $active, theme }) => ($active ? theme.colors.primary : theme.colors.border)};
  background: ${({ $active, theme }) => ($active ? theme.colors.primary : theme.colors.backwhite)};
  color: ${({ $active, theme }) => ($active ? theme.colors.white : theme.colors.textMuted)};
  transition: ${({ theme }) => theme.transitions.fast};
`;

const PhaseHeading = styled.div`
  ${phaseTitleFade}
  display: flex;
  flex-direction: column;
  align-items: center;
  animation: phaseTitleFade 0.5s cubic-bezier(0.16, 1, 0.3, 1);
`;

const PhaseStage = styled.div<{ $mode: 'problem' | 'solved' }>`
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: ${({ theme }) => theme.spacing['3xl']};
  width: 100%;
  padding: ${({ theme }) => theme.spacing['2xl']};
  border-radius: ${({ theme }) => theme.radii['2xl']};
  background: ${({ $mode }) => ($mode === 'problem' ? '#FDEEE6' : '#F4FBE9')};
  transition: background 0.5s ease;
`;

const PhaseGrid = styled.div`
  ${phaseFade}
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: ${({ theme }) => theme.spacing.lg};
  width: 100%;
  animation: phaseFade 0.6s cubic-bezier(0.16, 1, 0.3, 1);

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    grid-template-columns: 1fr;
  }
`;

const PhaseCard = styled.div<{ $tone: string; $mode: 'problem' | 'solved' }>`
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  border-radius: ${({ theme }) => theme.radii['2xl']};
  border-top: 4px solid
    ${({ $mode, theme }) => ($mode === 'problem' ? theme.colors.danger : theme.colors.secondary)};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.md};
  padding: ${({ theme }) => theme.spacing['2xl']};
  text-align: center;
`;

const PhaseCardTitle = styled.h3`
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
  color: ${({ theme }) => theme.colors.text};
`;

const PhaseCardCaption = styled.p`
  font-size: ${({ theme }) => theme.fontSizes.md};
  line-height: ${({ theme }) => theme.lineHeights.base};
  color: ${({ theme }) => theme.colors.textMuted};
`;

// 이용 방법 타임라인
const Timeline = styled.div`
  position: relative;
  display: flex;
  justify-content: space-between;
  gap: ${({ theme }) => theme.spacing.md};
  width: 100%;

  &::before {
    content: '';
    position: absolute;
    top: 20px;
    left: 32px;
    right: 32px;
    height: 2px;
    background: ${({ theme }) => theme.colors.border};
  }

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    flex-direction: column;

    &::before {
      display: none;
    }
  }
`;

const TimelineStep = styled.div`
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: ${({ theme }) => theme.spacing['2xs']};
  flex: 1;
  text-align: center;
`;

const TimelineDot = styled.span`
  position: relative;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 40px;
  height: 40px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.primary};
  color: ${({ theme }) => theme.colors.white};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
`;

const TimelineTitle = styled.h3`
  font-size: ${({ theme }) => theme.fontSizes.lg};
  color: ${({ theme }) => theme.colors.text};
`;

const TimelineDesc = styled.p`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const TimelineMedia = styled.img`
  width: 100%;
  max-width: 160px;
  margin-top: ${({ theme }) => theme.spacing['2xs']};
  border-radius: ${({ theme }) => theme.radii.md};
  border: 1px solid ${({ theme }) => theme.colors.borderMuted};
`;

const problems = [
  {
    tone: '#FFF3E1',
    title: '발언 기회의 불균형',
    caption: '목소리 큰 몇 명만 계속 말하고, 나머지는 듣기만 하다 끝나요.',
    desc: '목소리 큰 몇 명만 계속 말하고, 나머지는 듣기만 하다 끝나요. 조용한 학생일수록 준비한 만큼 말할 기회를 놓치기 쉬워요.',
  },
  {
    tone: '#F4FBE9',
    title: '토론 기록 관리의 어려움',
    caption: '선생님 혼자 모든 조의 발언을 기억하고 정리하기 어려워요.',
    desc: '선생님 혼자 모든 조의 발언을 기억하고 정리하기엔 시간이 부족해요. 여러 조가 동시에 토론하면 더더욱 그래요.',
  },
  {
    tone: '#FFF9E3',
    title: '피드백의 부재',
    caption: '무엇을 더 준비해야 하는지 알려줄 사람이 부족해요.',
    desc: '무엇을 잘했고 무엇을 더 준비해야 하는지 알려줄 사람이 부족해요. 토론이 끝나면 그 순간의 기억도 함께 흐려져요.',
  },
];

const features = [
  {
    tone: '#FFE1A6',
    title: '시스템이 순서·발언 제어',
    caption: '단계·남은 시간을 자동 진행',
    desc: '입론·반론·최종 발언 같은 단계와 남은 시간을 자동으로 진행해요. 발언 순서가 명확해서 특정 학생에게 기회가 몰리지 않아요.',
  },
  {
    tone: '#DCF0B8',
    title: 'STT로 발언 저장',
    caption: '학생들의 발언 내역 자동 기록',
    desc: '학생들의 발언 내역이 실시간으로 텍스트로 기록돼요. 토론이 끝난 뒤에도 누가 어떤 근거로 말했는지 다시 확인할 수 있어요.',
  },
  {
    tone: '#B9DCF0',
    title: 'AI 피드백',
    caption: '발언 기록을 근거로 평가',
    desc: '기록된 발언을 근거로 학생별 참여도와 논리 전개를 짚어줘요. 선생님은 평가 자료로, 학생은 성장 기록으로 활용할 수 있어요.',
  },
];

const steps = [
  {
    title: '그룹 만들기',
    desc: '반과 조를 만들고 학생을 초대해요. 인증 코드 하나로 학생 계정을 연결할 수 있어요.',
  },
  {
    title: '토론방 열기',
    desc: '주제와 토론 방식을 정해 토론방을 개설해요. 인원과 진행 단계는 방을 만들 때 정할 수 있어요.',
    media: '/room-create-demo.gif',
  },
  {
    title: '토론 참여하기',
    desc: '학생들은 화상으로 접속해 순서대로 발언해요. 발언은 자동으로 기록되며 관전도 가능해요.',
  },
  {
    title: '결과 확인하기',
    desc: '토론이 끝나면 팀·개인 리포트를 바로 받아요. AI 피드백으로 다음 토론을 준비할 수 있어요.',
  },
];

export function IntroPage() {
  const navigate = useNavigate();
  const problemReveal = useScrollReveal<HTMLDivElement>();
  const solutionReveal = useScrollReveal<HTMLDivElement>();
  const [problemPhase, setProblemPhase] = useState<'problem' | 'solved'>('problem');

  useEffect(() => {
    const timer = setInterval(() => {
      setProblemPhase((prev) => (prev === 'problem' ? 'solved' : 'problem'));
    }, 4500);
    return () => clearInterval(timer);
  }, []);

  const goToLogin = () => navigate('/login');

  const scrollTo = (id: string) => {
    document.getElementById(id)?.scrollIntoView({ behavior: 'smooth' });
  };

  return (
    <Page>
      <Nav>
        <NavLogo>말해봄</NavLogo>
        <NavLinks>
          <NavLink type="button" onClick={() => scrollTo('problem')}>
            왜 말해봄일까요
          </NavLink>
          <NavLink type="button" onClick={() => scrollTo('solution')}>
            기능 소개
          </NavLink>
          <Button size="sm" onClick={goToLogin}>
            로그인
          </Button>
        </NavLinks>
      </Nav>

      <Hero>
        <HeroBlob $bg="#FFD3A6" $top="8%" $left="10%" $size="220px" />
        <HeroBlob $bg="#DCF0B8" $top="55%" $left="78%" $size="180px" />
        <HeroBlob $bg="#FFF3E1" $top="72%" $left="12%" $size="140px" />
        <HeroMascot
          src="/login-mascot.gif"
          alt="말해봄 마스코트"
          onError={(e) => {
            e.currentTarget.style.display = 'none';
          }}
        />
        <Eyebrow>초중등 온라인 토론 수업</Eyebrow>
        <HeroTitle>말로 배우는 토론 수업, 말해봄</HeroTitle>
        <HeroSubtitle>
          선생님은 그룹과 토론방을 열고, 학생은 화상으로 토론에 참여해요.
          <br />
          발언은 자동으로 기록되고, AI가 성장 포인트를 짚어드려요.
        </HeroSubtitle>
        <ScrollHint>↓ 스크롤해서 더 알아보기</ScrollHint>
      </Hero>

      <FullSection id="problem" ref={problemReveal.ref}>
        <HeroBlob $bg="#FFD3A6" $top="10%" $left="6%" $size="160px" />
        <HeroBlob $bg="#DCF0B8" $top="70%" $left="88%" $size="200px" />
        <HeroBlob $bg="#FFF3E1" $top="80%" $left="8%" $size="120px" />
        <Reveal $visible={problemReveal.isVisible}>
          <PhaseTabs>
            <PhaseTab
              type="button"
              $active={problemPhase === 'problem'}
              onClick={() => setProblemPhase('problem')}
            >
              이런 게 아쉬웠어요
            </PhaseTab>
            <PhaseTab
              type="button"
              $active={problemPhase === 'solved'}
              onClick={() => setProblemPhase('solved')}
            >
              말해봄은 이렇게 풀었어요
            </PhaseTab>
          </PhaseTabs>
          <PhaseStage $mode={problemPhase}>
            {problemPhase === 'problem' ? (
              <>
                <PhaseHeading key="problem-heading">
                  <SectionTitle>기존 토론 수업, 이런 게 아쉬웠어요</SectionTitle>
                  <SectionDesc>발언은 몰리고, 기록은 흩어지고, 피드백은 늘 부족했어요.</SectionDesc>
                </PhaseHeading>
                <PhaseGrid key="problem">
                  {problems.map((item) => (
                    <PhaseCard key={item.title} $tone={item.tone} $mode="problem">
                      <PhaseCardTitle>{item.title}</PhaseCardTitle>
                      <PhaseCardCaption>{item.caption}</PhaseCardCaption>
                    </PhaseCard>
                  ))}
                </PhaseGrid>
              </>
            ) : (
              <>
                <PhaseHeading key="solved-heading">
                  <SectionTitle>말해봄은 이렇게 풀었습니다</SectionTitle>
                  <SectionDesc>
                    화상 토론부터 발언 기록, 성장 피드백까지 한 번에 이어져요.
                  </SectionDesc>
                </PhaseHeading>
                <PhaseGrid key="solved">
                  {features.map((item) => (
                    <PhaseCard key={item.title} $tone={item.tone} $mode="solved">
                      <PhaseCardTitle>{item.title}</PhaseCardTitle>
                      <PhaseCardCaption>{item.desc}</PhaseCardCaption>
                    </PhaseCard>
                  ))}
                </PhaseGrid>
              </>
            )}
          </PhaseStage>
        </Reveal>
      </FullSection>

      <FullSection id="solution" ref={solutionReveal.ref}>
        <HeroBlob $bg="#B9DCF0" $top="10%" $left="85%" $size="180px" />
        <HeroBlob $bg="#FFE1A6" $top="75%" $left="10%" $size="160px" />
        <Reveal $visible={solutionReveal.isVisible}>
          <SectionTitle>이렇게 시작해요</SectionTitle>
          <SectionDesc>네 단계로 그룹 생성부터 결과 확인까지 이어져요.</SectionDesc>
          <Timeline>
            {steps.map((step, index) => (
              <TimelineStep key={step.title}>
                <TimelineDot>{index + 1}</TimelineDot>
                <TimelineTitle>{step.title}</TimelineTitle>
                <TimelineDesc>{step.desc}</TimelineDesc>
                {step.media && (
                  <TimelineMedia
                    src={step.media}
                    alt={`${step.title} 화면`}
                    onError={(e) => {
                      e.currentTarget.style.display = 'none';
                    }}
                  />
                )}
              </TimelineStep>
            ))}
          </Timeline>
        </Reveal>
      </FullSection>
    </Page>
  );
}
