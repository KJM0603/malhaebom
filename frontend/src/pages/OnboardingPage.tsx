import { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import styled from 'styled-components';
import { Button } from '../components/Button';
import { Input } from '../components/Input';
import { AVATARS } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import type { UserRole } from '../types/user';

/** 프로토타입 데모용 교사 인증 코드. 실제로는 백엔드가 검증한다. */
const DEMO_TEACHER_CODE = '1111';

const Page = styled.div`
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100svh;
  padding: ${({ theme }) => theme.spacing['2xl']};
  background: ${({ theme }) => theme.colors.background};
`;

const Card = styled.div`
  width: 560px;
  max-width: 100%;
  border-radius: ${({ theme }) => theme.radii['2xl']};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.xl};
  padding: ${({ theme }) => theme.spacing['3xl']} ${({ theme }) => theme.spacing['4xl']};
`;

const Title = styled.h1`
  margin: 0;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
  text-align: center;
  color: ${({ theme }) => theme.colors.text};
`;

const Subtitle = styled.p`
  margin: ${({ theme }) => theme.spacing.sm} 0 ${({ theme }) => theme.spacing['2xl']};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
  text-align: center;
`;

const Field = styled.div`
  margin-bottom: ${({ theme }) => theme.spacing['2xl']};
`;

const FieldLabel = styled.div`
  margin-bottom: ${({ theme }) => theme.spacing.sm};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  color: ${({ theme }) => theme.colors.text};
`;

const FieldLabelHint = styled.span`
  font-weight: ${({ theme }) => theme.fontWeights.regular};
  color: ${({ theme }) => theme.colors.textSubtle};
`;

const AvatarGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(8, 1fr);
  gap: ${({ theme }) => theme.spacing.sm};

  @media (max-width: ${({ theme }) => theme.breakpoints.tablet}) {
    grid-template-columns: repeat(4, 1fr);
  }
`;

const AvatarOption = styled.button<{ $selected: boolean }>`
  display: flex;
  align-items: center;
  justify-content: center;
  aspect-ratio: 1;
  border-radius: ${({ theme }) => theme.radii.full};
  border: 2px solid ${({ $selected, theme }) => ($selected ? theme.colors.primary : 'transparent')};
  background: ${({ $selected, theme }) => ($selected ? theme.colors.accentLight : theme.colors.surface)};
  padding: ${({ theme }) => theme.spacing['2xs']};
  overflow: hidden;
  cursor: pointer;
  transition: border-color ${({ theme }) => theme.transitions.fast};

  &:hover {
    border-color: ${({ $selected, theme }) => ($selected ? theme.colors.primary : theme.colors.border)};
  }
`;

const AvatarImg = styled.img`
  width: 100%;
  height: 100%;
  border-radius: ${({ theme }) => theme.radii.full};
  object-fit: cover;
`;

const RoleTabs = styled.div`
  display: flex;
  gap: 0;
  background: ${({ theme }) => theme.colors.surfaceMuted};
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing['2xs']};
`;

const RoleTab = styled.button<{ $active: boolean }>`
  flex: 1;
  padding: ${({ theme }) => theme.spacing.sm} 0;
  border: none;
  border-radius: ${({ theme }) => theme.radii.md};
  background: ${({ $active, theme }) => ($active ? theme.colors.backwhite : 'transparent')};
  box-shadow: ${({ $active, theme }) => ($active ? theme.shadows.sm : 'none')};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ $active, theme }) => ($active ? theme.colors.text : theme.colors.textSubtle)};
  cursor: pointer;
  transition: background ${({ theme }) => theme.transitions.fast};
`;

const TeacherCodeBox = styled.div`
  margin-top: ${({ theme }) => theme.spacing.md};
  border: 1.5px solid ${({ theme }) => theme.colors.borderMuted};
  border-radius: ${({ theme }) => theme.radii.lg};
  background: ${({ theme }) => theme.colors.surface};
  padding: ${({ theme }) => theme.spacing.lg};
`;

const TeacherCodeHint = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.sm};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};

  b {
    color: ${({ theme }) => theme.colors.borderStrong};
    font-weight: ${({ theme }) => theme.fontWeights.regular};
  }
`;

const TeacherCodeInput = styled.input<{ $error: boolean }>`
  box-sizing: border-box;
  width: 100%;
  -webkit-appearance: none;
  appearance: none;
  border: 2px solid ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.border)};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.text};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.md};
  letter-spacing: 2px;
  text-transform: uppercase;
  outline: none;
  transition: border-color ${({ theme }) => theme.transitions.fast};

  &::placeholder {
    color: ${({ theme }) => theme.colors.textSubtle};
    letter-spacing: normal;
    text-transform: none;
  }

  &:focus {
    border-color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.primary)};
  }
`;

const TeacherCodeStatus = styled.p<{ $tone: 'success' | 'error' | 'muted' }>`
  margin: ${({ theme }) => theme.spacing.xs} 0 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ $tone, theme }) =>
    $tone === 'success'
      ? theme.colors.secondaryPressed
      : $tone === 'error'
        ? theme.colors.danger
        : theme.colors.textSubtle};
`;

const SubmitHint = styled.p`
  margin: ${({ theme }) => theme.spacing.sm} 0 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textSubtle};
  text-align: center;
`;

export function OnboardingPage() {
  const navigate = useNavigate();
  const {
    setName: setUserName,
    setAvatarId: setUserAvatarId,
    setRole: setUserRole,
  } = useCurrentUser();

  const [name, setName] = useState('');
  const [avatarId, setAvatarId] = useState<string | null>(null);
  const [role, setRole] = useState<UserRole>('student');
  const [teacherCode, setTeacherCode] = useState('');

  const isTeacher = role === 'teacher';
  const trimmedName = name.trim();
  const isTeacherCodeValid = teacherCode.length === 0 || teacherCode === DEMO_TEACHER_CODE;
  const showTeacherCodeError =
    isTeacher && teacherCode.length > 0 && teacherCode !== DEMO_TEACHER_CODE;

  const canSubmit = useMemo(() => {
    if (trimmedName.length === 0 || !avatarId) return false;
    if (isTeacher && teacherCode !== DEMO_TEACHER_CODE) return false;
    return true;
  }, [trimmedName, avatarId, isTeacher, teacherCode]);

  const handleSubmit = () => {
    if (!canSubmit || !avatarId) return;

    // TODO: API 연동 계층이 생기면 아래 목업 대신 POST /api/onboarding 같은 요청으로 교체한다.
    setUserName(trimmedName);
    setUserAvatarId(avatarId);
    setUserRole(role);
    navigate('/');
  };

  return (
    <Page>
      <Card>
        <Title>말해봄 시작하기</Title>
        <Subtitle>서비스 이용을 위해 아래 정보를 완성해 주세요</Subtitle>

        <Field>
          <FieldLabel>실명</FieldLabel>
          <Input
            placeholder="이름을 입력해 주세요"
            value={name}
            onChange={(event) => setName(event.target.value)}
          />
        </Field>

        <Field>
          <FieldLabel>
            프로필 캐릭터 <FieldLabelHint>· 8개 중 하나를 골라요</FieldLabelHint>
          </FieldLabel>
          <AvatarGrid role="listbox" aria-label="프로필 캐릭터 선택">
            {AVATARS.map((avatar) => (
              <AvatarOption
                key={avatar.id}
                type="button"
                role="option"
                aria-selected={avatarId === avatar.id}
                title={avatar.label}
                $selected={avatarId === avatar.id}
                onClick={() => setAvatarId(avatar.id)}
              >
                <AvatarImg src={avatar.icon} alt={avatar.label} />
              </AvatarOption>
            ))}
          </AvatarGrid>
        </Field>

        <Field>
          <FieldLabel>역할 인증</FieldLabel>
          <RoleTabs role="tablist">
            <RoleTab
              type="button"
              role="tab"
              aria-selected={!isTeacher}
              $active={!isTeacher}
              onClick={() => setRole('student')}
            >
              학생
            </RoleTab>
            <RoleTab
              type="button"
              role="tab"
              aria-selected={isTeacher}
              $active={isTeacher}
              onClick={() => setRole('teacher')}
            >
              선생님
            </RoleTab>
          </RoleTabs>

          {isTeacher && (
            <TeacherCodeBox>
              <TeacherCodeHint>
                호스트가 공문으로 전달한 교사 인증 코드를 입력해 주세요{' '}
                <b>(데모: {DEMO_TEACHER_CODE})</b>
              </TeacherCodeHint>
              <TeacherCodeInput
                placeholder="교사 인증 코드"
                value={teacherCode}
                onChange={(event) => setTeacherCode(event.target.value.toUpperCase())}
                $error={showTeacherCodeError}
              />
              {showTeacherCodeError && (
                <TeacherCodeStatus $tone="error">코드를 다시 확인해 주세요</TeacherCodeStatus>
              )}
              {isTeacherCodeValid && teacherCode.length > 0 && (
                <TeacherCodeStatus $tone="success">인증되었어요</TeacherCodeStatus>
              )}
            </TeacherCodeBox>
          )}
        </Field>

        <Button variant="primary" fullWidth disabled={!canSubmit} onClick={handleSubmit}>
          가입 완료 →
        </Button>
        {!canSubmit && <SubmitHint>모든 항목을 입력해 주세요</SubmitHint>}
      </Card>
    </Page>
  );
}
