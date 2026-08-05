import styled from 'styled-components';
import type { HelpRequestToast } from '../hooks/useNotifications';

const ToastStack = styled.div`
  position: fixed;
  right: ${({ theme }) => theme.spacing.lg};
  bottom: ${({ theme }) => theme.spacing.lg};
  z-index: ${({ theme }) => theme.zIndex.toast};
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
  width: min(340px, calc(100vw - ${({ theme }) => theme.spacing.lg} * 2));
`;

const ToastCard = styled.div`
  position: relative;
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
  border: none;
  border-radius: ${({ theme }) => theme.radii.lg};
  padding: ${({ theme }) => theme.spacing.lg};
  padding-right: ${({ theme }) => theme.spacing['3xl']};
  background: ${({ theme }) => theme.colors.backwhite};
  box-shadow: ${({ theme }) => theme.shadows.lg};
  cursor: pointer;
  animation: toast-in ${({ theme }) => theme.transitions.slow};

  &:hover {
    transform: translateY(-1px);
  }

  @keyframes toast-in {
    from {
      opacity: 0;
      transform: translateY(8px);
    }
    to {
      opacity: 1;
      transform: translateY(0);
    }
  }
`;

const ToastBody = styled.div`
  flex: 1;
  min-width: 0;
`;

const ToastTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.text};
`;

const ToastMeta = styled.div`
  margin-top: ${({ theme }) => theme.spacing['2xs']};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const ToastCloseButton = styled.button`
  position: absolute;
  top: ${({ theme }) => theme.spacing.xs};
  right: ${({ theme }) => theme.spacing.xs};
  display: flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: ${({ theme }) => theme.radii.full};
  background: transparent;
  color: ${({ theme }) => theme.colors.textSubtle};
  font-size: 14px;
  line-height: 1;
  cursor: pointer;

  &:hover {
    background: ${({ theme }) => theme.colors.surfaceMuted};
  }
`;

export interface HelpRequestToastStackProps {
  toasts: HelpRequestToast[];
  onSelect: (toast: HelpRequestToast) => void;
  onDismiss: (toastId: string) => void;
}

/** 학생 호출 토스트 알림 목록. 선생님이 어느 화면에 있든(다른 토론방/토론방 밖) 동일하게 노출한다. */
export function HelpRequestToastStack({ toasts, onSelect, onDismiss }: HelpRequestToastStackProps) {
  if (toasts.length === 0) return null;

  return (
    <ToastStack>
      {toasts.map((toast) => (
        <ToastCard
          key={toast.id}
          role="button"
          tabIndex={0}
          onClick={() => onSelect(toast)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' || event.key === ' ') {
              event.preventDefault();
              onSelect(toast);
            }
          }}
        >
          <ToastBody>
            <ToastTitle>🔔 {toast.requesterName} 학생이 선생님을 호출했어요</ToastTitle>
            <ToastMeta>
              {toast.roomName} · {toast.reason}
            </ToastMeta>
          </ToastBody>
          <ToastCloseButton
            type="button"
            aria-label="알림 닫기"
            onClick={(event) => {
              event.stopPropagation();
              onDismiss(toast.id);
            }}
          >
            ✕
          </ToastCloseButton>
        </ToastCard>
      ))}
    </ToastStack>
  );
}
