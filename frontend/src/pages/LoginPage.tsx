import { useState } from 'react';
import { Navigate } from 'react-router-dom';
import styled, { keyframes } from 'styled-components';
import { buildKakaoAuthorizeUrl } from '../api/auth';
import { useCurrentUser } from '../hooks/useCurrentUser';

const floaty = keyframes`
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-10px);
  }
`;

const Page = styled.div`
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100svh;
  overflow: hidden;
  background: ${({ theme }) => theme.colors.background};
`;

const SproutDecoration = styled.div`
  position: absolute;
  left: -30px;
  bottom: -40px;
  font-size: 180px;
  opacity: 0.15;
`;

const MicDecoration = styled.div`
  position: absolute;
  right: 70px;
  top: 70px;
  font-size: 60px;
  animation: ${floaty} 3s ease-in-out infinite;
`;

const Content = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing['5xl']};
  z-index: 2;

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    flex-direction: column;
    gap: ${({ theme }) => theme.spacing['2xl']};
    padding: 0 ${({ theme }) => theme.spacing.lg};
  }
`;

const Hero = styled.div`
  max-width: 380px;

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    max-width: none;
    text-align: center;
  }
`;

const HeroTitle = styled.h1`
  margin: 0;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes['5xl']};
  line-height: ${({ theme }) => theme.lineHeights.tight};
  color: ${({ theme }) => theme.colors.text};
`;

const HeroDesc = styled.p`
  margin: ${({ theme }) => theme.spacing.lg} 0 0;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  line-height: ${({ theme }) => theme.lineHeights.loose};
`;

const LoginCard = styled.div`
  width: 400px;
  border-radius: ${({ theme }) => theme.radii['2xl']};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.xl};
  padding: ${({ theme }) => theme.spacing['3xl']} ${({ theme }) => theme.spacing['3xl']}
    ${({ theme }) => theme.spacing['4xl']};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    width: 100%;
    max-width: 380px;
  }
`;

const CardTitle = styled.h2`
  margin-bottom: ${({ theme }) => theme.spacing.lg};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
  text-align: center;
  color: ${({ theme }) => theme.colors.text};
`;

// const CardSubtitle = styled.p`
//   margin: ${({ theme }) => theme.spacing.sm} 0 ${({ theme }) => theme.spacing.xl};
//   font-size: ${({ theme }) => theme.fontSizes.xs};
//   color: ${({ theme }) => theme.colors.textMuted};
//   text-align: center;
// `;

const CardDesc = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.lg};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  line-height: ${({ theme }) => theme.lineHeights.loose};
  text-align: center;
`;

const KakaoButton = styled.button`
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  width: 100%;
  border: none;
  border-radius: ${({ theme }) => theme.radii.lg};
  background: #fee500;
  padding: ${({ theme }) => theme.spacing.lg};
  cursor: pointer;
  transition: filter ${({ theme }) => theme.transitions.fast};

  &:hover {
    filter: brightness(0.97);
  }

  &:active {
    filter: brightness(0.94);
  }
`;

const KakaoSymbol = styled.svg`
  flex-shrink: 0;
  width: 18px;
  height: 18px;
  fill: #000000;
`;

const KakaoLabel = styled.span`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
  color: rgba(0, 0, 0, 0.85);
`;

const Terms = styled.p`
  margin: ${({ theme }) => theme.spacing.md} 0 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textSubtle};
  text-align: center;
`;

const ErrorText = styled.p`
  margin: ${({ theme }) => theme.spacing.md} 0 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.danger};
  text-align: center;
`;

export function LoginPage() {
  const { status } = useCurrentUser();
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  if (status === 'ready') return <Navigate to="/" replace />;
  if (status === 'needsOnboarding') return <Navigate to="/onboarding" replace />;

  const handleKakaoLogin = () => {
    try {
      window.location.href = buildKakaoAuthorizeUrl();
    } catch (error) {
      setErrorMessage(error instanceof Error ? error.message : '카카오 로그인을 시작할 수 없어요.');
    }
  };

  return (
    <Page>
      <SproutDecoration>🌱</SproutDecoration>
      <MicDecoration>🎤</MicDecoration>
      <Content>
        <Hero>
          <HeroTitle>
            여기도
            <br />
            나중에 변경예정
          </HeroTitle>
          <HeroDesc>여기내용나중에고쳐야할거같아여아니면빼도괜찮을듯???</HeroDesc>
        </Hero>
        <LoginCard>
          <CardTitle>말해봄에 로그인</CardTitle>
          <CardDesc>
            카카오 계정으로 간편하게
            <br />
            말해봄을 시작해요
          </CardDesc>
          <KakaoButton type="button" onClick={handleKakaoLogin}>
            <KakaoSymbol viewBox="0 0 24 24" aria-hidden="true">
              <path d="M12 3C6.48 3 2 6.48 2 10.8c0 2.76 1.85 5.19 4.65 6.57-.2.75-.73 2.73-.84 3.15-.13.52.19.51.4.37.17-.11 2.65-1.8 3.73-2.53.68.1 1.38.15 2.06.15 5.52 0 10-3.48 10-7.71C22 6.48 17.52 3 12 3z" />
            </KakaoSymbol>
            <KakaoLabel>카카오 로그인</KakaoLabel>
          </KakaoButton>
          {errorMessage && <ErrorText>{errorMessage}</ErrorText>}
          <Terms>로그인 시 이용약관 및 개인정보처리방침에 동의하게 됩니다</Terms>
        </LoginCard>
      </Content>
    </Page>
  );
}
