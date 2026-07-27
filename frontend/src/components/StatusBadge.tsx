import styled, { css } from 'styled-components';

export type StatusBadgeStatus = 'waiting' | 'inProgress' | 'completed';
export type StatusBadgeTone = 'subtle' | 'solid';

export interface StatusBadgeProps {
  status: StatusBadgeStatus;
  /** subtle: 연한 배경+테두리(기본), solid: 꽉 찬 배경 (예: 토론방 목록 카드) */
  tone?: StatusBadgeTone;
}

const STATUS_LABEL: Record<StatusBadgeStatus, string> = {
  waiting: '대기중',
  inProgress: '진행중',
  completed: '완료',
};

const subtleStyles = {
  waiting: css`
    background: ${({ theme }) => theme.colors.surface};
    border: 1px solid ${({ theme }) => theme.colors.surfaceMuted};
    color: ${({ theme }) => theme.colors.borderStrong};
  `,
  inProgress: css`
    background: ${({ theme }) => theme.colors.secondaryLight};
    border: 1px solid ${({ theme }) => theme.colors.secondary};
    color: ${({ theme }) => theme.colors.secondaryPressed};
  `,
  completed: css`
    background: ${({ theme }) => theme.colors.surfaceMuted};
    border: 1px solid ${({ theme }) => theme.colors.border};
    color: ${({ theme }) => theme.colors.textSubtle};
  `,
} satisfies Record<StatusBadgeStatus, ReturnType<typeof css>>;

// 프로토타입 토론방 목록 카드의 뱃지 (대기 중/진행 중은 실측값, completed는 톤만 맞춰 유추)
const solidStyles = {
  waiting: css`
    background: ${({ theme }) => theme.colors.secondary};
    color: ${({ theme }) => theme.colors.white};
  `,
  inProgress: css`
    background: ${({ theme }) => theme.colors.accent};
    color: ${({ theme }) => theme.colors.accentHover};
  `,
  completed: css`
    background: ${({ theme }) => theme.colors.textSubtle};
    color: ${({ theme }) => theme.colors.white};
  `,
} satisfies Record<StatusBadgeStatus, ReturnType<typeof css>>;

const Badge = styled.span<{ $status: StatusBadgeStatus; $tone: StatusBadgeTone }>`
  display: inline-flex;
  align-items: center;
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.md};
  border-radius: ${({ theme }) => theme.radii.sm};
  font-family: ${({ theme }) => theme.fonts.body};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  font-weight: ${({ theme }) => theme.fontWeights.regular};
  line-height: 1;
  white-space: nowrap;

  ${({ $status, $tone }) => ($tone === 'solid' ? solidStyles[$status] : subtleStyles[$status])}
`;

export function StatusBadge({ status, tone = 'subtle' }: StatusBadgeProps) {
  return (
    <Badge $status={status} $tone={tone}>
      {STATUS_LABEL[status]}
    </Badge>
  );
}
