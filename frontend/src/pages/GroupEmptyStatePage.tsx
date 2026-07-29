import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import styled from 'styled-components';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { Input } from '../components/Input';
import { Modal } from '../components/Modal';
import { AVATARS } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import type { CreateGroupResult, JoinGroupResult } from '../types/group';

const Page = styled.div`
  position: relative;
  min-height: 100vh;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: ${({ theme }) => theme.spacing['3xl']} ${({ theme }) => theme.spacing.lg};
  background: ${({ theme }) => theme.colors.background};
`;

const SproutDecoration = styled.div`
  position: absolute;
  left: -34px;
  bottom: -46px;
  font-size: 180px;
  opacity: 0.12;
  pointer-events: none;
`;

const floaty = `
  @keyframes floaty {
    0%, 100% { transform: translateY(0); }
    50% { transform: translateY(-10px); }
  }
`;

const BubbleDecoration = styled.div`
  ${floaty}
  position: absolute;
  right: 64px;
  top: 64px;
  font-size: 52px;
  animation: floaty 3s ease-in-out infinite;
  pointer-events: none;
`;

const Content = styled.div`
  position: relative;
  width: 560px;
  max-width: 100%;
`;

const GreetingRow = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

const GreetingAvatar = styled.div`
  flex-shrink: 0;
  width: 60px;
  height: 60px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.surfaceMuted};
  box-shadow: ${({ theme }) => theme.shadows.sm};
  overflow: hidden;
`;

const GreetingAvatarImg = styled.img`
  width: 100%;
  height: 100%;
  object-fit: cover;
`;

const GreetingName = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const GreetingRole = styled.div`
  margin-top: 3px;
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const StateCard = styled(Card)`
  text-align: center;
  padding: 50px;
`;

const Title = styled.h1`
  margin-top: 0;
  margin-bottom: ${({ theme }) => theme.spacing.sm};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const Desc = styled.p`
  margin: 0 auto ${({ theme }) => theme.spacing['2xl']};
  max-width: 340px;
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.loose};
  white-space: pre-line;
`;

const ModalTitle = styled.h2`
  margin-bottom: ${({ theme }) => theme.spacing.xs};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.lg};
`;

const ModalDesc = styled.p`
  margin: 0 0 ${({ theme }) => theme.spacing.lg};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  line-height: ${({ theme }) => theme.lineHeights.loose};

  b {
    color: ${({ theme }) => theme.colors.text};
  }
`;

const CloseLink = styled.button`
  display: block;
  width: 100%;
  margin-top: ${({ theme }) => theme.spacing.sm};
  padding: ${({ theme }) => theme.spacing.xs} 0;
  background: transparent;
  border: none;
  color: ${({ theme }) => theme.colors.textMuted};
  font-family: inherit;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  cursor: pointer;

  &:disabled {
    cursor: not-allowed;
    opacity: ${({ theme }) => theme.opacity.disabled};
  }
`;

const CodeInput = styled.input<{ $error: boolean }>`
  box-sizing: border-box;
  width: 100%;
  border: 1.5px solid ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.border)};
  border-radius: ${({ theme }) => theme.radii.md};
  padding: ${({ theme }) => theme.spacing.lg};
  text-align: center;
  letter-spacing: 8px;
  background: ${({ theme }) => theme.colors.surface};
  color: ${({ theme }) => theme.colors.primaryHover};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
  text-transform: uppercase;
  outline: none;
  transition: border-color ${({ theme }) => theme.transitions.fast};

  &::placeholder {
    color: ${({ theme }) => theme.colors.textSubtle};
  }

  &:focus {
    border-color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.primary)};
  }

  &:focus-visible {
    outline: none;
  }
`;

const HelperText = styled.p<{ $error: boolean }>`
  margin: ${({ theme }) => theme.spacing['2xs']} 0 0;
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.textSubtle)};
`;

const CodeBox = styled.div`
  margin: ${({ theme }) => theme.spacing.md} 0 ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.lg};
  background: ${({ theme }) => theme.colors.accentLight};
  padding: ${({ theme }) => theme.spacing.lg} 0;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes['3xl']};
  letter-spacing: 8px;
  color: ${({ theme }) => theme.colors.primaryHover};
  text-align: center;
`;

const INVITE_CODE_LENGTH = 4;
const CODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
/** Backend CreateGroupRequest.groupName의 @Size(max = 100)과 맞춘다. */
const MAX_GROUP_NAME_LENGTH = 100;
/** Invite code는 영문 대문자·숫자만 사용하므로(SecureInviteCodeGenerator), 그 외 문자는 입력 단계에서 걸러 불필요한 서버 왕복을 막는다. */
const INVITE_CODE_ALLOWED_CHARS = /[^A-Z0-9]/g;

const GENERIC_ERROR_MESSAGE = '잠시 후 다시 시도해 주세요.';

/** 실제 코드는 Backend가 SecureRandom으로 발급하지만, API 연동 전이라 화면 확인용으로만 생성한다. */
function generateMockInviteCode() {
  let code = '';
  for (let i = 0; i < INVITE_CODE_LENGTH; i += 1) {
    code += CODE_CHARS[Math.floor(Math.random() * CODE_CHARS.length)];
  }
  return code;
}

function findAvatar(avatarId: string) {
  return AVATARS.find((avatar) => avatar.id === avatarId) ?? AVATARS[0];
}

export function GroupEmptyStatePage() {
  const navigate = useNavigate();
  const { user } = useCurrentUser();
  const isTeacher = user.role === 'teacher';
  const avatar = findAvatar(user.avatarId);

  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [isJoinOpen, setIsJoinOpen] = useState(false);

  const [groupName, setGroupName] = useState('');
  const [createFieldError, setCreateFieldError] = useState('');
  const [createServerError, setCreateServerError] = useState('');
  const [isCreateSubmitting, setIsCreateSubmitting] = useState(false);
  const [createResult, setCreateResult] = useState<CreateGroupResult | null>(null);

  const [inviteCode, setInviteCode] = useState('');
  const [joinFieldError, setJoinFieldError] = useState('');
  const [joinServerError, setJoinServerError] = useState('');
  const [isJoinSubmitting, setIsJoinSubmitting] = useState(false);
  const [joinResult, setJoinResult] = useState<JoinGroupResult | null>(null);

  const closeCreateModal = () => {
    if (isCreateSubmitting) return;
    setIsCreateOpen(false);
    setGroupName('');
    setCreateFieldError('');
    setCreateServerError('');
    setCreateResult(null);
  };

  const closeJoinModal = () => {
    if (isJoinSubmitting) return;
    setIsJoinOpen(false);
    setInviteCode('');
    setJoinFieldError('');
    setJoinServerError('');
    setJoinResult(null);
  };

  const submitCreate = async () => {
    const trimmedName = groupName.trim();
    if (trimmedName.length === 0) {
      setCreateFieldError('그룹 이름을 입력해 주세요.');
      return;
    }

    setCreateFieldError('');
    setCreateServerError('');
    setIsCreateSubmitting(true);

    try {
      const payload = { groupName: trimmedName };
      console.log('create group payload', payload);
      // TODO: API 연동 계층이 생기면 아래 목업 대신 POST /api/groups 응답으로 교체한다.
      setCreateResult({
        groupId: 1,
        groupName: payload.groupName,
        inviteCode: generateMockInviteCode(),
      });
    } catch {
      setCreateServerError(GENERIC_ERROR_MESSAGE);
    } finally {
      setIsCreateSubmitting(false);
    }
  };

  const submitJoin = async () => {
    if (inviteCode.length !== INVITE_CODE_LENGTH) {
      setJoinFieldError('4자리 그룹 코드를 입력해 주세요.');
      return;
    }

    setJoinFieldError('');
    setJoinServerError('');
    setIsJoinSubmitting(true);

    try {
      const payload = { inviteCode };
      console.log('join group payload', payload);
      // TODO: API 연동 계층이 생기면 아래 목업 대신 POST /api/groups/join 응답으로 교체한다.
      // 코드가 없거나(404) 이미 속한 그룹이면(409) catch에서 joinServerError로 안내 문구를 띄운다.
      setJoinResult({
        groupId: 1,
        groupName: '4학년 2반 토론반',
        memberCount: 12,
      });
    } catch {
      setJoinServerError('그룹 코드를 다시 확인해 주세요.');
    } finally {
      setIsJoinSubmitting(false);
    }
  };

  return (
    <Page>
      <SproutDecoration>🌱</SproutDecoration>
      <BubbleDecoration>💬</BubbleDecoration>
      <Content>
        <GreetingRow>
          <GreetingAvatar>
            <GreetingAvatarImg src={avatar.icon} alt={avatar.label} />
          </GreetingAvatar>
          <div>
            <GreetingName>{user.name}님, 환영해요!</GreetingName>
            <GreetingRole>{isTeacher ? '선생님 계정' : '학생 계정'}</GreetingRole>
          </div>
        </GreetingRow>

        <StateCard size="lg">
          <Title>{isTeacher ? '아직 만든 그룹이 없어요' : '아직 참여한 그룹이 없어요'}</Title>
          <Desc>
            {isTeacher
              ? '그룹을 만들어 학생들과 토론을 시작해 보세요. 그룹을 만들면 학생들이 참여할 수 있는 코드가 발급돼요.'
              : '선생님이 알려준 참여 코드를 입력하면\n우리 반 토론 그룹에 들어갈 수 있어요.'}
          </Desc>
          {isTeacher ? (
            <Button variant="primary" size="lg" fullWidth onClick={() => setIsCreateOpen(true)}>
              새 그룹 만들기
            </Button>
          ) : (
            <Button variant="secondary" size="lg" fullWidth onClick={() => setIsJoinOpen(true)}>
              코드로 그룹 참여하기
            </Button>
          )}
        </StateCard>
      </Content>

      <Modal isOpen={isCreateOpen} onClose={closeCreateModal} maxWidth="360px">
        {!createResult ? (
          <>
            <ModalTitle>그룹 만들기</ModalTitle>
            <ModalDesc>
              반·동아리 같은 그룹을 만들면 <b>참여 코드</b>가 발급돼요
            </ModalDesc>
            <Input
              label="그룹 이름"
              placeholder="예: 4학년 2반 토론반"
              value={groupName}
              maxLength={MAX_GROUP_NAME_LENGTH}
              disabled={isCreateSubmitting}
              onChange={(e) => {
                setGroupName(e.target.value);
                setCreateFieldError('');
              }}
              error={!!createFieldError}
              helperText={createFieldError || undefined}
            />
            {createServerError && <HelperText $error>{createServerError}</HelperText>}
            <Button
              variant="secondary"
              fullWidth
              style={{ marginTop: 16 }}
              onClick={submitCreate}
              disabled={isCreateSubmitting}
            >
              {isCreateSubmitting ? '만드는 중…' : '그룹 만들기'}
            </Button>
            <CloseLink type="button" onClick={closeCreateModal} disabled={isCreateSubmitting}>
              닫기
            </CloseLink>
          </>
        ) : (
          <div style={{ textAlign: 'center' }}>
            <ModalTitle>그룹이 만들어졌어요!</ModalTitle>
            <ModalDesc>
              아래 코드를 학생들에게 공유하면
              <br />
              그룹에 참여할 수 있어요
            </ModalDesc>
            <CodeBox>{createResult.inviteCode}</CodeBox>
            <Button
              variant="primary"
              fullWidth
              onClick={() => {
                closeCreateModal();
                navigate('/');
              }}
            >
              메인페이지로 이동
            </Button>
          </div>
        )}
      </Modal>

      <Modal isOpen={isJoinOpen} onClose={closeJoinModal} maxWidth="360px">
        {!joinResult ? (
          <>
            <ModalTitle>그룹 참여하기</ModalTitle>
            <ModalDesc>
              선생님이 알려준 <b>그룹 코드</b>를 입력하면 그룹에 들어가요
            </ModalDesc>
            <CodeInput
              value={inviteCode}
              disabled={isJoinSubmitting}
              onChange={(e) => {
                const sanitized = e.target.value
                  .toUpperCase()
                  .replace(INVITE_CODE_ALLOWED_CHARS, '')
                  .slice(0, INVITE_CODE_LENGTH);
                setInviteCode(sanitized);
                setJoinFieldError('');
              }}
              placeholder="예: AB39"
              maxLength={INVITE_CODE_LENGTH}
              $error={!!joinFieldError || !!joinServerError}
            />
            {joinFieldError && <HelperText $error>{joinFieldError}</HelperText>}
            {joinServerError && <HelperText $error>{joinServerError}</HelperText>}
            <Button
              variant="secondary"
              fullWidth
              style={{ marginTop: 16 }}
              onClick={submitJoin}
              disabled={isJoinSubmitting}
            >
              {isJoinSubmitting ? '참여하는 중…' : '그룹 참여하기'}
            </Button>
            <CloseLink type="button" onClick={closeJoinModal} disabled={isJoinSubmitting}>
              닫기
            </CloseLink>
          </>
        ) : (
          <div style={{ textAlign: 'center' }}>
            <ModalTitle>그룹에 참여했어요!</ModalTitle>
            <ModalDesc>
              {joinResult.groupName} · 구성원 {joinResult.memberCount}명
            </ModalDesc>
            <Button
              variant="primary"
              fullWidth
              onClick={() => {
                closeJoinModal();
                navigate('/');
              }}
            >
              메인페이지로 이동
            </Button>
          </div>
        )}
      </Modal>
    </Page>
  );
}
