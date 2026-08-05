import { useState } from 'react';
import { Navigate } from 'react-router-dom';
import styled from 'styled-components';
import { buildKakaoAuthorizeUrl } from '../api/auth';
import { useCurrentUser } from '../hooks/useCurrentUser';

const Page = styled.div`
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100svh;
  overflow: hidden;
  background: ${({ theme }) => theme.colors.background};
`;

const LoginCard = styled.div`
  width: 600px;
  border-radius: ${({ theme }) => theme.radii['2xl']};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.xl};
  padding: ${({ theme }) => theme.spacing['3xl']} ${({ theme }) => theme.spacing['3xl']}
    ${({ theme }) => theme.spacing['4xl']};
  z-index: 2;

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    width: 100%;
    max-width: 380px;
  }
`;

const GifSlot = styled.div`
  width: 140px;
  height: 140px;
  margin: 0 auto ${({ theme }) => theme.spacing.xl};
  border-radius: ${({ theme }) => theme.radii.full};
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;

  img {
    width: 100%;
    height: 100%;
    object-fit: cover;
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
      <LoginCard>
        <GifSlot>
          <img
            src="/login-mascot.gif"
            alt="말해봄 마스코트"
            onError={(e) => {
              e.currentTarget.style.display = 'none';
            }}
          />
        </GifSlot>
        <CardTitle>안녕하세요! 말해봄이에요</CardTitle>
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
    </Page>
  );
}
