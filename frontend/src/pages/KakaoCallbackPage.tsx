import { useEffect, useRef, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import styled from 'styled-components';
import { kakaoLogin } from '../api/auth';
import { ApiError } from '../api/client';
import { Button } from '../components/Button';
import { useCurrentUser } from '../hooks/useCurrentUser';

const requestedCodes = new Set<string>();

const Page = styled.div`
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100svh;
  padding: ${({ theme }) => theme.spacing['2xl']};
  background: ${({ theme }) => theme.colors.background};
`;

const Card = styled.div`
  width: 360px;
  max-width: 100%;
  text-align: center;
  border-radius: ${({ theme }) => theme.radii['2xl']};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.xl};
  padding: ${({ theme }) => theme.spacing['3xl']};
`;

const Message = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.lg};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

export function KakaoCallbackPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { loginWithTokens } = useCurrentUser();
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const requestedRef = useRef(false);

  useEffect(() => {
    if (requestedRef.current) return;
    requestedRef.current = true;

    const kakaoError = searchParams.get('error');
    if (kakaoError) {
      setErrorMessage('카카오 로그인이 취소됐어요.');
      return;
    }

    const code = searchParams.get('code');
    if (!code) {
      setErrorMessage('카카오 인가 코드를 찾을 수 없어요.');
      return;
    }
    if (requestedCodes.has(code)) return;
    requestedCodes.add(code);

    kakaoLogin(code)
      .then(async (tokens) => {
        await loginWithTokens(tokens);
        navigate(tokens.onboardingCompleted ? '/' : '/onboarding', { replace: true });
      })
      .catch((error) => {
        setErrorMessage(error instanceof ApiError ? error.message : '로그인에 실패했어요.');
      });
  }, [searchParams, loginWithTokens, navigate]);

  return (
    <Page>
      <Card>
        {errorMessage ? (
          <>
            <Message>{errorMessage}</Message>
            <Button
              variant="primary"
              fullWidth
              onClick={() => navigate('/login', { replace: true })}
            >
              로그인 화면으로
            </Button>
          </>
        ) : (
          <Message>카카오 로그인 처리 중이에요…</Message>
        )}
      </Card>
    </Page>
  );
}
