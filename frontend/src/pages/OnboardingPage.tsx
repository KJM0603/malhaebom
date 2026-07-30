import { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import styled from 'styled-components';
import { ApiError } from '../api/client';
import { Button } from '../components/Button';
import { Input } from '../components/Input';
import { AVATARS } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import type { UserRole } from '../types/user';

/** 백엔드 TeacherInviteCode 형식: 학교별로 발급되는 5자리 코드. */
const TEACHER_CODE_LENGTH = 5;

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

const SubmitError = styled.p`
  margin: ${({ theme }) => theme.spacing.sm} 0 0;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.danger};
  text-align: center;
`;

export function OnboardingPage() {
  const navigate = useNavigate();
  const { user, submitOnboarding } = useCurrentUser();

  /** 카카오 로그인 응답의 suggestedName(닉네임)을 초기값으로 채워 준다. */
  const [name, setName] = useState(user.name);
  const [avatarId, setAvatarId] = useState<string | null>(null);
  const [role, setRole] = useState<UserRole>('student');
  const [teacherCode, setTeacherCode] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [submitError, setSubmitError] = useState<string | null>(null);

  const isTeacher = role === 'teacher';
  const trimmedName = name.trim();
  const isTeacherCodeValid = teacherCode.length === 0 || teacherCode.length === TEACHER_CODE_LENGTH;
  const showTeacherCodeError = isTeacher && teacherCode.length > 0 && !isTeacherCodeValid;

  const canSubmit = useMemo(() => {
    if (trimmedName.length === 0 || !avatarId) return false;
    if (isTeacher && teacherCode.length !== TEACHER_CODE_LENGTH) return false;
    return true;
  }, [trimmedName, avatarId, isTeacher, teacherCode]);

  const handleSubmit = async () => {
    const avatar = AVATARS.find((candidate) => candidate.id === avatarId);
    if (!canSubmit || !avatar || isSubmitting) return;

    setIsSubmitting(true);
    setSubmitError(null);
    try {
      await submitOnboarding({
        realName: trimmedName,
        profileImageId: avatar.profileImageId,
        role: isTeacher ? 'TEACHER' : 'STUDENT',
        teacherInviteCode: isTeacher ? teacherCode : undefined,
      });
      navigate('/');
    } catch (error) {
      setSubmitError(error instanceof ApiError ? error.message : '가입을 완료하지 못했어요.');
    } finally {
      setIsSubmitting(false);
    }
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
                호스트가 공문으로 전달한 <b>5자리 교사 인증 코드</b>를 입력해 주세요
              </TeacherCodeHint>
              <TeacherCodeInput
                placeholder="교사 인증 코드"
                value={teacherCode}
                maxLength={TEACHER_CODE_LENGTH}
                onChange={(event) => setTeacherCode(event.target.value.toUpperCase())}
                $error={showTeacherCodeError}
              />
              {showTeacherCodeError && (
                <TeacherCodeStatus $tone="error">
                  {TEACHER_CODE_LENGTH}자리 코드를 입력해 주세요
                </TeacherCodeStatus>
              )}
            </TeacherCodeBox>
          )}
        </Field>

        <Button
          variant="primary"
          fullWidth
          disabled={!canSubmit || isSubmitting}
          onClick={handleSubmit}
        >
          {isSubmitting ? '가입하는 중…' : '가입 완료 →'}
        </Button>
        {submitError && <SubmitError>{submitError}</SubmitError>}
        {!submitError && !canSubmit && <SubmitHint>모든 항목을 입력해 주세요</SubmitHint>}
      </Card>
    </Page>
  );
}
