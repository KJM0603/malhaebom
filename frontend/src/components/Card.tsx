import type { HTMLAttributes, ReactNode } from 'react';
import styled, { css } from 'styled-components';

export type CardSize = 'sm' | 'md' | 'lg';

export interface CardProps extends HTMLAttributes<HTMLDivElement> {
  size?: CardSize;
  /** 지정하면 기본 1px 회색 테두리 대신 2px 색상 테두리로 강조 표시 (예: 토론방 목록의 입장 가능/정원 참 카드) */
  borderColor?: string;
  children: ReactNode;
}

const sizeStyles = {
  // 목록 아이템 카드 (프로토타입: radius 13px, padding 13px 15px)
  sm: css`
    border-radius: ${({ theme }) => theme.radii.md};
    padding: ${({ theme }) => theme.spacing.md};
  `,
  // 통계 카드 (프로토타입: radius 16px, padding 17px)
  md: css`
    border-radius: ${({ theme }) => theme.radii.lg};
    padding: ${({ theme }) => theme.spacing.lg};
  `,
  // 프로필 카드 (프로토타입: radius 20px, padding 20px 24px)
  lg: css`
    border-radius: ${({ theme }) => theme.radii.xl};
    padding: ${({ theme }) => theme.spacing.xl} ${({ theme }) => theme.spacing['2xl']};
  `,
} satisfies Record<CardSize, ReturnType<typeof css>>;

const StyledCard = styled.div<{ $size: CardSize; $clickable: boolean; $borderColor?: string }>`
  background: ${({ theme }) => theme.colors.backwhite};
  border: ${({ $borderColor, theme }) =>
    $borderColor ? `2px solid ${$borderColor}` : `1px solid ${theme.colors.surfaceMuted}`};

  ${({ $size }) => sizeStyles[$size]}

  ${({ $clickable, theme }) =>
    $clickable &&
    css`
      cursor: pointer;
      transition: box-shadow ${theme.transitions.fast};

      &:hover {
        box-shadow: ${theme.shadows.sm};
      }
    `}
`;

export function Card({ size = 'md', borderColor, onClick, ...props }: CardProps) {
  return (
    <StyledCard
      $size={size}
      $borderColor={borderColor}
      $clickable={!!onClick}
      onClick={onClick}
      {...props}
    />
  );
}
