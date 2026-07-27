import styled, { css } from 'styled-components';

export type StatusBadgeStatus = 'waiting' | 'inProgress' | 'completed';

export interface StatusBadgeProps {
  status: StatusBadgeStatus;
}

const STATUS_LABEL: Record<StatusBadgeStatus, string> = {
  waiting: '대기중',
  inProgress: '진행중',
  completed: '완료',
};

const statusStyles = {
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

const Badge = styled.span<{ $status: StatusBadgeStatus }>`
  display: inline-flex;
  align-items: center;
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.md};
  border-radius: ${({ theme }) => theme.radii.sm};
  font-family: ${({ theme }) => theme.fonts.body};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  font-weight: ${({ theme }) => theme.fontWeights.regular};
  line-height: 1;
  white-space: nowrap;

  ${({ $status }) => statusStyles[$status]}
`;

export function StatusBadge({ status }: StatusBadgeProps) {
  return <Badge $status={status}>{STATUS_LABEL[status]}</Badge>;
}
