import { useMemo, useRef, useState, type DragEvent } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import styled, { css } from 'styled-components';
import { ApiError } from '../api/client';
import { createDebateRoom } from '../api/debateRoom';
import { AppHeader } from '../components/AppHeader';
import { Button } from '../components/Button';
import { Card } from '../components/Card';
import { Input } from '../components/Input';
import { Modal } from '../components/Modal';
import { findAvatarByProfileImageId } from '../constants/avatars';
import { useCurrentUser } from '../hooks/useCurrentUser';
import type {
  CreateDiscussionRoomPayload,
  CustomDebateStep,
  DebateFormat,
  DebateFormatId,
  DebateStepSide,
  DiscussionRoomBasicInfo,
  DiscussionRoomSettings,
} from '../types/discussionRoom';

const DEBATE_FORMATS: DebateFormat[] = [
  {
    id: 'minsa',
    name: '민사식 토론',
    ratio: '4:4',
    perSide: 4,
    feature: '입론 후 두 차례의 논박으로 쟁점을 끝까지 파고드는 정통 토론 형식이에요.',
    featurePoints: [
      '1차 논박에서 상대 주장의 허점을 짚어요',
      '2차 논박에서 전제·예외까지 검토해요',
      '발언 기회가 많아 팀원 모두 고르게 참여해요',
    ],
    steps: [
      { side: 'pro', label: '찬성 입론 (입장·주장·근거·연결 논리)', seconds: 120 },
      { side: 'con', label: '반대 입론 (입장·주장·근거·연결 논리)', seconds: 120 },
      { side: 'pro', label: '찬성 1차 논박 (반대 입론의 주장·근거 반박)', seconds: 90 },
      { side: 'con', label: '반대 1차 논박 (찬성 입론의 주장·근거 반박)', seconds: 90 },
      { side: 'pro', label: '찬성 2차 논박 (앞선 논박·전제·예외·남은 쟁점 검토)', seconds: 90 },
      { side: 'con', label: '반대 2차 논박 (앞선 논박·전제·예외·남은 쟁점 검토)', seconds: 90 },
      { side: 'con', label: '반대 최종 발언 (핵심 반론 답변·최종 결론)', seconds: 120 },
      { side: 'pro', label: '찬성 최종 발언 (핵심 반론 답변·최종 결론)', seconds: 120 },
    ],
  },
  {
    id: 'pf',
    name: '퍼블릭 포럼 토론',
    ratio: '2:2',
    perSide: 2,
    feature: '세 번의 교차 질문으로 서로의 근거를 실시간 검증하는 형식이에요.',
    featurePoints: [
      '입론·반론 사이마다 교차 질문이 끼어들어요',
      '마지막엔 오간 쟁점을 스스로 정리해 발표해요',
      '인원이 적어 발언 밀도와 즉흥 대응력이 높아져요',
    ],
    steps: [
      { side: 'pro', label: '찬성 입론 (입장·주장·근거·연결 논리)', seconds: 120 },
      { side: 'con', label: '반대 입론 (입장·주장·근거·연결 논리)', seconds: 120 },
      { side: 'both', label: '교차 질문 (찬성이 먼저 질문·번갈아 답변)', seconds: 90 },
      { side: 'pro', label: '찬성 반론 (상대 주장·근거에 대한 반박)', seconds: 120 },
      { side: 'con', label: '반대 반론 (상대 주장·근거에 대한 반박)', seconds: 120 },
      { side: 'both', label: '교차 질문 (반대가 먼저 질문·번갈아 답변)', seconds: 90 },
      { side: 'pro', label: '찬성 쟁점 정리 (핵심 쟁점·근거 검토 결과)', seconds: 60 },
      { side: 'con', label: '반대 쟁점 정리 (핵심 쟁점·근거 검토 결과)', seconds: 60 },
      { side: 'both', label: '교차 질문 (찬성이 먼저 질문·전원 번갈아 답변)', seconds: 120 },
      { side: 'con', label: '반대 최종 발언 (핵심 반론 답변·최종 결론)', seconds: 60 },
      { side: 'pro', label: '찬성 최종 발언 (핵심 반론 답변·최종 결론)', seconds: 60 },
    ],
  },
  {
    id: 'ld',
    name: '링컨-더글러스 토론',
    ratio: '1:1',
    perSide: 1,
    feature: '"무엇을 기준으로 판단할 것인가"를 놓고 겨루는 1대1 가치 토론이에요.',
    featurePoints: [
      '입론에서 각자의 판단 기준을 먼저 제시해요',
      '반론에서 상대 기준을 무너뜨리고 내 기준을 방어해요',
      '철학적·윤리적 주제를 깊이 파고들기 좋아요',
    ],
    steps: [
      { side: 'pro', label: '찬성 입론 (가치·판단 기준·주장·사례)', seconds: 120 },
      { side: 'both', label: '교차 질문 (반대가 먼저 질문·번갈아 답변)', seconds: 60 },
      { side: 'con', label: '반대 입론 (가치·판단 기준·주장·사례 및 선행 반론)', seconds: 180 },
      { side: 'both', label: '교차 질문 (찬성이 먼저 질문·번갈아 답변)', seconds: 60 },
      {
        side: 'pro',
        label: '찬성 반론 (상대 기준·주장·사례 반박 및 자기 기준 방어)',
        seconds: 120,
      },
      {
        side: 'con',
        label: '반대 반론 (상대 기준·주장·사례 반박 및 자기 기준 방어)',
        seconds: 120,
      },
      { side: 'con', label: '반대 최종 발언 (핵심 반론 답변·최종 결론)', seconds: 120 },
      { side: 'pro', label: '찬성 최종 발언 (핵심 반론 답변·최종 결론)', seconds: 120 },
    ],
  },
  {
    id: 'kp',
    name: '칼 포퍼 토론',
    ratio: '3:3',
    perSide: 3,
    feature: '입론·반론 사이마다 1분 교차 질문이 끼어드는 촘촘한 형식이에요.',
    featurePoints: [
      '네 번의 교차 질문에서 양측이 번갈아 질문권을 가져요',
      '공격과 방어를 골고루 경험할 수 있어요',
      '3인 팀 구성으로 협업과 순발력을 함께 길러요',
    ],
    steps: [
      { side: 'pro', label: '찬성 입론 (입장·주장·근거·연결 논리)', seconds: 120 },
      { side: 'both', label: '교차 질문 (반대가 먼저 질문·번갈아 답변)', seconds: 60 },
      { side: 'con', label: '반대 입론 (입장·주장·근거·연결 논리)', seconds: 120 },
      { side: 'both', label: '교차 질문 (찬성이 먼저 질문·번갈아 답변)', seconds: 60 },
      { side: 'pro', label: '찬성 반론 (반대 입론의 주장·근거 반박)', seconds: 120 },
      { side: 'both', label: '교차 질문 (반대가 먼저 질문·번갈아 답변)', seconds: 60 },
      { side: 'con', label: '반대 반론 (찬성 입론의 주장·근거 반박)', seconds: 120 },
      { side: 'both', label: '교차 질문 (찬성이 먼저 질문·번갈아 답변)', seconds: 60 },
      { side: 'con', label: '반대 최종 발언 (핵심 반론 답변·최종 결론)', seconds: 120 },
      { side: 'pro', label: '찬성 최종 발언 (핵심 반론 답변·최종 결론)', seconds: 120 },
    ],
  },
];

const SIDE_LABEL: Record<DebateStepSide, string> = {
  pro: '찬성',
  con: '반대',
  both: '공통',
};

const hasCrossExamStep = (format: DebateFormat) =>
  format.steps.some((step) => step.side === 'both');

const MIN_PARTICIPANTS = 2;
const MAX_PARTICIPANTS = 8;
const MIN_STEP_SECONDS = 20;
const MAX_STEP_SECONDS = 180;
const MIN_PREP_BETWEEN_SECONDS = 5;
const MAX_PREP_BETWEEN_SECONDS = 20;
const MIN_PREP_FINAL_SECONDS = 30;
const MAX_PREP_FINAL_SECONDS = 60;

const Page = styled.div`
  min-height: 100%;
  background: ${({ theme }) => theme.colors.background};
`;

const Main = styled.main`
  width: min(840px, calc(100% - 40px));
  margin: 0 auto;
  padding: ${({ theme }) => theme.spacing['3xl']} 0 ${({ theme }) => theme.spacing['5xl']};
`;

const NarrowMain = styled(Main)`
  width: min(640px, calc(100% - 40px));
`;

const IntroText = styled.p`
  margin-bottom: ${({ theme }) => theme.spacing.xl};
  color: ${({ theme }) => theme.colors.text};
  text-align: center;
  font-size: ${({ theme }) => theme.fontSizes.lg};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const FormStack = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.lg};
`;

const BasicInfoField = styled.div`
  label {
    font-size: ${({ theme }) => theme.fontSizes.md};
  }
`;

const Field = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.md};
`;

const Label = styled.label`
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.md};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
`;

const TypeGrid = styled.div`
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: ${({ theme }) => theme.spacing.sm};

  @media (max-width: 720px) {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
`;

const TypeButton = styled.button<{ $active: boolean }>`
  display: flex;
  min-height: 70px;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: ${({ theme }) => theme.spacing['2xs']};
  border-radius: ${({ theme }) => theme.radii.md};
  border: 1.5px solid ${({ theme }) => theme.colors.border};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.textMuted};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: 14px;
  transition:
    background ${({ theme }) => theme.transitions.fast},
    border-color ${({ theme }) => theme.transitions.fast};

  ${({ $active, theme }) =>
    $active &&
    css`
      border-width: 2px;
      border-color: ${theme.colors.primary};
      color: ${theme.colors.primary};
    `}
`;

const TypeRatio = styled.span`
  font-family: ${({ theme }) => theme.fonts.body};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  opacity: 0.75;
`;

const FormatSummary = styled(Card)`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
  background: ${({ theme }) => theme.colors.surface};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};
`;

const SummaryHeader = styled.div`
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const SummaryTitle = styled.h2`
  font-size: ${({ theme }) => theme.fontSizes.md};
  color: ${({ theme }) => theme.colors.textMuted};
`;

const Highlight = styled.span`
  color: ${({ theme }) => theme.colors.primaryHover};
`;

const Chip = styled.span`
  border: 1px solid ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.backwhite};
  padding: ${({ theme }) => theme.spacing['2xs']} ${({ theme }) => theme.spacing.md};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const MutedText = styled.p`
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const FeaturePointList = styled.ul`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing['2xs']};
  margin: ${({ theme }) => theme.spacing.sm} 0 0;
  padding: 0;
  list-style: none;
`;

const FeaturePointItem = styled.li`
  display: flex;
  align-items: flex-start;
  gap: ${({ theme }) => theme.spacing['2xs']};
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};

  &::before {
    content: '·';
    flex-shrink: 0;
    color: ${({ theme }) => theme.colors.primaryHover};
    font-weight: ${({ theme }) => theme.fontWeights.bold};
  }
`;

const HintText = styled.p<{ $error?: boolean }>`
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.textMuted)};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const ActionRow = styled.div`
  display: flex;
  gap: ${({ theme }) => theme.spacing.sm};
  margin-top: ${({ theme }) => theme.spacing.md};
`;

const CountRow = styled.div`
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-top: ${({ theme }) => theme.spacing['2xl']};
  margin-bottom: ${({ theme }) => theme.spacing['2xl']};
`;

const StepSectionHeader = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  margin-bottom: ${({ theme }) => theme.spacing.md};
`;

const StepSectionTitle = styled.h2`
  font-size: ${({ theme }) => theme.fontSizes.md};
  line-height: ${({ theme }) => theme.lineHeights.base};
  color: ${({ theme }) => theme.colors.text};
`;

const StepSectionNotice = styled.p<{ $error?: boolean }>`
  margin-left: auto;
  color: ${({ $error, theme }) => ($error ? theme.colors.danger : theme.colors.textMuted)};
  font-size: ${({ theme }) => theme.fontSizes.xs};
  line-height: ${({ theme }) => theme.lineHeights.base};
  text-align: right;
`;

const CountHintText = styled(HintText)`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  line-height: ${({ theme }) => theme.lineHeights.base};
`;

const StepCountNotice = styled(StepSectionNotice)`
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const Counter = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  border: 1.5px solid #eaddc4;
  border-radius: ${({ theme }) => theme.radii.md};
  background: ${({ theme }) => theme.colors.backwhite};
  padding: ${({ theme }) => theme.spacing.xs} ${({ theme }) => theme.spacing.sm};
`;

const IconButton = styled.button`
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: ${({ theme }) => theme.radii.sm};
  background: #f3e7d0;
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.lg};

  &:disabled {
    cursor: not-allowed;
    opacity: ${({ theme }) => theme.opacity.disabled};
  }
`;

const CountValue = styled.span`
  min-width: 50px;
  text-align: center;
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const StepList = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const StepRowWrap = styled.div<{ $dropTarget: boolean }>`
  position: relative;
  scroll-margin-top: ${({ theme }) => theme.spacing['3xl']};

  ${({ $dropTarget, theme }) =>
    $dropTarget &&
    css`
      &::before {
        content: '';
        position: absolute;
        top: -7px;
        right: 0;
        left: 0;
        height: 3px;
        border-radius: 2px;
        background: ${theme.colors.primary};
        z-index: 2;
      }
    `}
`;

const StepRow = styled.div<{ $dragging: boolean; $dropTarget: boolean; $invalid: boolean }>`
  display: grid;
  grid-template-columns: 30px 30px auto minmax(0, 1fr) 56px 18px 56px 18px 30px;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.sm};
  border: 1px solid ${({ theme }) => theme.colors.borderMuted};
  border-radius: ${({ theme }) => theme.radii.md};
  background: ${({ theme }) => theme.colors.backwhite};
  padding: ${({ theme }) => theme.spacing.sm};
  transition:
    border-color ${({ theme }) => theme.transitions.fast},
    box-shadow ${({ theme }) => theme.transitions.fast},
    opacity ${({ theme }) => theme.transitions.fast};

  ${({ $dragging, theme }) =>
    $dragging &&
    css`
      border: 2px solid ${theme.colors.primary};
      box-shadow: 0 14px 28px -18px rgba(244, 97, 30, 0.8);
      opacity: 0.78;
    `}

  ${({ $dropTarget, theme }) =>
    $dropTarget &&
    css`
      border-color: ${theme.colors.primary};
      box-shadow: 0 18px 36px -22px rgba(244, 97, 30, 0.65);
    `}

  ${({ $invalid, theme }) =>
    $invalid &&
    css`
      border: 2px solid ${theme.colors.danger};
      background: ${theme.colors.dangerLight};
      box-shadow: 0 12px 28px -20px rgba(224, 103, 74, 0.9);
    `}

  &:focus-visible {
    outline: none;
    border-color: ${({ theme }) => theme.colors.danger};
    box-shadow: 0 0 0 3px rgba(224, 103, 74, 0.18);
  }

  @media (max-width: 820px) {
    grid-template-columns: 18px 30px 1fr 30px;
  }
`;

const ROW_ITEM_HEIGHT = '40px';
const SIDE_CONTROL_HEIGHT = '30px';

const DragHandle = styled.span`
  display: inline-grid;
  grid-template-columns: repeat(2, 4px);
  grid-template-rows: repeat(3, 4px);
  align-content: center;
  justify-content: center;
  gap: 3px;
  width: 24px;
  height: ${SIDE_CONTROL_HEIGHT};
  padding: 0;
  color: #c9b48f;
  cursor: grab;

  &:active {
    cursor: grabbing;
  }
`;

const DragDot = styled.span`
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: currentColor;
`;

const StepNumber = styled.span`
  display: flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: ${SIDE_CONTROL_HEIGHT};
  border-radius: ${({ theme }) => theme.radii.sm};
  background: #fff1e1;
  color: ${({ theme }) => theme.colors.primaryHover};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const SideGroup = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing['2xs']};

  @media (max-width: 820px) {
    grid-column: 3 / 5;
  }
`;

const SideButton = styled.button<{ $active: boolean; $side: DebateStepSide }>`
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: ${SIDE_CONTROL_HEIGHT};
  border-radius: ${({ theme }) => theme.radii.sm};
  border: 1px solid
    ${({ $active, $side, theme }) => {
      if (!$active) return '#d9c8a8';
      if ($side === 'pro') return theme.colors.secondary;
      if ($side === 'both') return '#a9997f';
      return theme.colors.primaryHover;
    }};
  background: ${({ $active, $side, theme }) => {
    if (!$active) return '#fffdf7';
    if ($side === 'pro') return theme.colors.secondaryLight;
    if ($side === 'both') return '#f4ecd9';
    return theme.colors.surface;
  }};
  padding: 0 ${({ theme }) => theme.spacing.sm};
  color: ${({ $active, $side, theme }) => {
    if (!$active) return theme.colors.textMuted;
    if ($side === 'pro') return theme.colors.secondaryPressed;
    if ($side === 'both') return '#7d6d55';
    return theme.colors.primaryHover;
  }};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const StepInput = styled.input`
  width: 100%;
  min-width: 0;
  height: ${ROW_ITEM_HEIGHT};
  border: 1.5px solid #eedfc2;
  border-radius: ${({ theme }) => theme.radii.sm};
  padding: 0 ${({ theme }) => theme.spacing.md};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.text};
  font-family: ${({ theme }) => theme.fonts.body};
  font-size: ${({ theme }) => theme.fontSizes.sm};
  outline: none;

  &:focus {
    border-color: ${({ theme }) => theme.colors.primary};
  }

  &:focus-visible {
    outline: none;
  }

  @media (max-width: 820px) {
    grid-column: 1 / 5;
  }
`;

const TimeInput = styled(StepInput)`
  padding-right: ${({ theme }) => theme.spacing.sm};
  text-align: right;
  appearance: textfield;

  &::-webkit-outer-spin-button,
  &::-webkit-inner-spin-button {
    margin: 0;
  }

  @media (max-width: 820px) {
    grid-column: auto;
  }
`;

const UnitText = styled.span`
  color: ${({ theme }) => theme.colors.textMuted};
  font-size: ${({ theme }) => theme.fontSizes.xs};
`;

const DeleteStepButton = styled.button`
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: ${SIDE_CONTROL_HEIGHT};
  border: 1px solid #f0d8c0;
  border-radius: ${({ theme }) => theme.radii.sm};
  background: ${({ theme }) => theme.colors.backwhite};
  color: ${({ theme }) => theme.colors.primaryHover};

  &:disabled {
    cursor: not-allowed;
    opacity: ${({ theme }) => theme.opacity.disabled};
  }
`;

const AddStepButton = styled.button`
  width: 100%;
  margin-top: ${({ theme }) => theme.spacing.md};
  border: 2px dashed ${({ theme }) => theme.colors.border};
  border-radius: ${({ theme }) => theme.radii.md};
  background: #fffbf3;
  padding: ${({ theme }) => theme.spacing.md};
  color: ${({ theme }) => theme.colors.textMuted};
  font-family: ${({ theme }) => theme.fonts.heading};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const PrepTitle = styled.h2`
  margin: ${({ theme }) => theme.spacing['2xl']} 0 ${({ theme }) => theme.spacing.md};
  color: ${({ theme }) => theme.colors.text};
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const PrepStack = styled.div`
  display: flex;
  flex-direction: column;
  gap: ${({ theme }) => theme.spacing.sm};
`;

const PrepRow = styled.div`
  display: flex;
  align-items: center;
  gap: ${({ theme }) => theme.spacing.md};
  border: 1.5px solid #eaddc4;
  border-radius: ${({ theme }) => theme.radii.md};
  background: ${({ theme }) => theme.colors.backwhite};
  padding: ${({ theme }) => theme.spacing.md} ${({ theme }) => theme.spacing.lg};

  @media (max-width: 700px) {
    flex-wrap: wrap;
  }
`;

const PrepBody = styled.div`
  flex: 1;
  min-width: 0;
`;

const PrepName = styled.div`
  color: ${({ theme }) => theme.colors.text};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.sm};
`;

const Toggle = styled.button<{ $on: boolean }>`
  position: relative;
  width: 48px;
  height: 26px;
  flex: 0 0 48px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ $on, theme }) => ($on ? theme.colors.secondary : theme.colors.border)};
`;

const ToggleKnob = styled.span<{ $on: boolean }>`
  position: absolute;
  top: 3px;
  left: ${({ $on }) => ($on ? '25px' : '3px')};
  width: 20px;
  height: 20px;
  border-radius: ${({ theme }) => theme.radii.full};
  background: ${({ theme }) => theme.colors.backwhite};
  transition: left ${({ theme }) => theme.transitions.fast};
`;

const PrepCounter = styled(Counter)<{ $visible: boolean }>`
  visibility: ${({ $visible }) => ($visible ? 'visible' : 'hidden')};

  @media (max-width: 700px) {
    visibility: visible;
    opacity: ${({ $visible }) => ($visible ? 1 : 0.35)};
  }
`;

const CompleteCard = styled(Card)`
  max-width: 500px;
  margin: ${({ theme }) => theme.spacing.lg} auto 0;
  text-align: center;
`;

const CompleteTitle = styled.h1`
  margin-bottom: ${({ theme }) => theme.spacing.xs};
  font-size: ${({ theme }) => theme.fontSizes['2xl']};
`;

const CompleteSummary = styled.div`
  margin-top: ${({ theme }) => theme.spacing.lg};
  margin-bottom: ${({ theme }) => theme.spacing.lg};
  border-radius: ${({ theme }) => theme.radii.md};
  background: #fcf6ea;
  padding: ${({ theme }) => theme.spacing.lg};
  color: ${({ theme }) => theme.colors.text};
  text-align: left;
  line-height: ${({ theme }) => theme.lineHeights.loose};
`;

const SummaryTitleRow = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.xl};
`;

const SummaryTopicRow = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.lg};
`;

const SummaryMetaRow = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.md};
`;

const toCustomSteps = (format: DebateFormat): CustomDebateStep[] =>
  format.steps.map((step, index) => ({
    ...step,
    id: index + 1,
  }));

const formatSeconds = (seconds: number) => {
  const minutes = Math.floor(seconds / 60);
  const restSeconds = seconds % 60;

  if (minutes === 0) return `${restSeconds}초`;
  if (restSeconds === 0) return `${minutes}분`;
  return `${minutes}분 ${restSeconds}초`;
};

const clamp = (value: number, min: number, max: number) => Math.min(Math.max(value, min), max);

const toSafeNumber = (value: string) => {
  const numberValue = Number(value);
  if (Number.isNaN(numberValue)) return 0;
  return numberValue;
};

const getFormat = (formatId: DebateFormatId) =>
  DEBATE_FORMATS.find((format) => format.id === formatId) ?? DEBATE_FORMATS[0];

const getDefaultParticipantCount = (format: DebateFormat) => format.perSide * 2;

const buildPayload = (
  basicInfo: DiscussionRoomBasicInfo,
  settings: DiscussionRoomSettings,
): CreateDiscussionRoomPayload => {
  const format = getFormat(basicInfo.formatId);
  const totalSeconds = settings.steps.reduce((sum, step) => sum + step.seconds, 0);

  return {
    title: basicInfo.title.trim(),
    topic: basicInfo.topic.trim(),
    formatId: format.id,
    formatName: format.name,
    formatRatio: format.ratio,
    participantCount: settings.participantCount,
    totalSeconds,
    steps: settings.steps.map((step, index) => ({
      order: index + 1,
      side: step.side,
      label: step.label.trim(),
      seconds: step.seconds,
    })),
    preparation: {
      between: {
        enabled: settings.prepBetweenEnabled,
        seconds: settings.prepBetweenSeconds,
      },
      final: {
        enabled: settings.prepFinalEnabled,
        seconds: settings.prepFinalSeconds,
      },
    },
  };
};

const initialFormat = getFormat('minsa');

const WarningModalTitle = styled.div`
  font-family: ${({ theme }) => theme.fonts.heading};
  font-weight: ${({ theme }) => theme.fontWeights.bold};
  font-size: ${({ theme }) => theme.fontSizes.xl};
  margin-bottom: ${({ theme }) => theme.spacing.sm};
`;

const WarningModalDescription = styled.div`
  font-size: ${({ theme }) => theme.fontSizes.sm};
  color: ${({ theme }) => theme.colors.textMuted};
  margin-bottom: ${({ theme }) => theme.spacing.xl};
`;

export function DiscussionRoomCreatePage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { user } = useCurrentUser();
  const avatar = findAvatarByProfileImageId(user.profileImageId);
  const stepRowRefs = useRef<Record<number, HTMLDivElement | null>>({});
  const [view, setView] = useState<'basic' | 'settings' | 'complete'>('basic');
  const [basicInfo, setBasicInfo] = useState<DiscussionRoomBasicInfo>({
    title: '',
    topic: '',
    formatId: initialFormat.id,
  });
  const [settings, setSettings] = useState<DiscussionRoomSettings>({
    participantCount: getDefaultParticipantCount(initialFormat),
    steps: toCustomSteps(initialFormat),
    prepBetweenEnabled: true,
    prepBetweenSeconds: 10,
    prepFinalEnabled: true,
    prepFinalSeconds: 30,
  });
  const [showErrors, setShowErrors] = useState(false);
  const [createdPayload, setCreatedPayload] = useState<CreateDiscussionRoomPayload | null>(null);
  const [createdRoomId, setCreatedRoomId] = useState<number | null>(null);
  const [submitError, setSubmitError] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [draggingStepId, setDraggingStepId] = useState<number | null>(null);
  const [dropTargetStepId, setDropTargetStepId] = useState<number | null>(null);
  const [invalidShortStepIds, setInvalidShortStepIds] = useState<number[]>([]);
  const [isMaxStepModalOpen, setIsMaxStepModalOpen] = useState(false);

  const selectedFormat = getFormat(basicInfo.formatId);
  const totalSeconds = settings.steps.reduce((sum, step) => sum + step.seconds, 0);
  const hasBasicError = basicInfo.title.trim().length === 0 || basicInfo.topic.trim().length === 0;

  const settingsError = useMemo(() => {
    if (
      settings.participantCount < MIN_PARTICIPANTS ||
      settings.participantCount > MAX_PARTICIPANTS
    ) {
      return '총 인원은 2명부터 8명까지 선택할 수 있어요.';
    }

    if (settings.steps.length === 0) return '발언 순서를 하나 이상 추가해 주세요.';
    if (settings.steps.some((step) => step.label.trim().length === 0)) {
      return '모든 발언 순서의 이름을 입력해 주세요.';
    }

    if (
      settings.prepBetweenEnabled &&
      (settings.prepBetweenSeconds < MIN_PREP_BETWEEN_SECONDS ||
        settings.prepBetweenSeconds > MAX_PREP_BETWEEN_SECONDS)
    ) {
      return '토론 사이사이 준비시간은 5초부터 20초까지 설정할 수 있어요.';
    }

    if (
      settings.prepFinalEnabled &&
      (settings.prepFinalSeconds < MIN_PREP_FINAL_SECONDS ||
        settings.prepFinalSeconds > MAX_PREP_FINAL_SECONDS)
    ) {
      return '최종 발언 전 준비시간은 30초부터 1분까지 설정할 수 있어요.';
    }

    return '';
  }, [settings]);

  const selectFormat = (formatId: DebateFormatId) => {
    const nextFormat = getFormat(formatId);
    setBasicInfo((current) => ({ ...current, formatId }));
    setSettings((current) => ({
      ...current,
      participantCount: getDefaultParticipantCount(nextFormat),
      steps: toCustomSteps(nextFormat),
    }));
  };

  const goSettings = () => {
    setShowErrors(true);
    if (hasBasicError) return;
    setShowErrors(false);
    setView('settings');
  };

  const updateStep = (id: number, nextStep: Partial<Omit<CustomDebateStep, 'id'>>) => {
    setSettings((current) => ({
      ...current,
      steps: current.steps.map((step) => (step.id === id ? { ...step, ...nextStep } : step)),
    }));
  };

  const addStep = () => {
    setSettings((current) => {
      const nextId = Math.max(0, ...current.steps.map((step) => step.id)) + 1;
      return {
        ...current,
        steps: [...current.steps, { id: nextId, side: 'pro', label: '새 발언 순서', seconds: 60 }],
      };
    });
  };

  const removeStep = (id: number) => {
    setSettings((current) => ({
      ...current,
      steps: current.steps.filter((step) => step.id !== id),
    }));
  };

  const moveStepTo = (draggedId: number, targetId: number) => {
    setSettings((current) => {
      const fromIndex = current.steps.findIndex((step) => step.id === draggedId);
      const toIndex = current.steps.findIndex((step) => step.id === targetId);

      if (fromIndex < 0 || toIndex < 0 || fromIndex === toIndex) return current;

      const nextSteps = [...current.steps];
      const [draggedStep] = nextSteps.splice(fromIndex, 1);
      nextSteps.splice(toIndex, 0, draggedStep);

      return { ...current, steps: nextSteps };
    });
  };

  const handleStepDragStart = (event: DragEvent<HTMLSpanElement>, id: number) => {
    setDraggingStepId(id);
    setDropTargetStepId(null);
    event.dataTransfer.effectAllowed = 'move';
    event.dataTransfer.setData('text/plain', String(id));
  };

  const handleStepDragOver = (event: DragEvent<HTMLDivElement>, targetId: number) => {
    event.preventDefault();
    event.dataTransfer.dropEffect = 'move';
    if (draggingStepId !== targetId) setDropTargetStepId(targetId);
  };

  const handleStepDrop = (event: DragEvent<HTMLDivElement>, targetId: number) => {
    event.preventDefault();
    const draggedId = Number(event.dataTransfer.getData('text/plain')) || draggingStepId;

    if (draggedId) moveStepTo(draggedId, targetId);
    setDraggingStepId(null);
    setDropTargetStepId(null);
  };

  const validateMaxStepSeconds = (nextSeconds: number) => {
    if (nextSeconds > MAX_STEP_SECONDS) {
      setIsMaxStepModalOpen(true);
      return false;
    }

    return true;
  };

  const updateStepMinutes = (step: CustomDebateStep, minutes: number) => {
    const seconds = step.seconds % 60;
    const nextSeconds = minutes * 60 + seconds;

    if (!validateMaxStepSeconds(nextSeconds)) return;

    setInvalidShortStepIds((current) => current.filter((id) => id !== step.id));
    updateStep(step.id, { seconds: nextSeconds });
  };

  const updateStepSecondsRemainder = (step: CustomDebateStep, secondsRemainder: number) => {
    const minutes = Math.floor(step.seconds / 60);
    const nextSeconds = minutes * 60 + clamp(secondsRemainder, 0, 59);

    if (!validateMaxStepSeconds(nextSeconds)) return;

    setInvalidShortStepIds((current) => current.filter((id) => id !== step.id));
    updateStep(step.id, { seconds: nextSeconds });
  };

  const submit = async () => {
    setShowErrors(true);
    if (settingsError) return;

    const nextInvalidShortStepIds = settings.steps
      .filter((step) => step.seconds < MIN_STEP_SECONDS)
      .map((step) => step.id);

    if (nextInvalidShortStepIds.length > 0) {
      setInvalidShortStepIds(nextInvalidShortStepIds);
      const firstInvalidStepId = nextInvalidShortStepIds[0];
      const firstInvalidRow = stepRowRefs.current[firstInvalidStepId];

      firstInvalidRow?.scrollIntoView({ behavior: 'smooth', block: 'center' });
      firstInvalidRow?.focus({ preventScroll: true });
      return;
    }

    const payload = buildPayload(basicInfo, settings);
    const groupId = Number(searchParams.get('groupId'));
    if (!Number.isSafeInteger(groupId) || groupId <= 0) {
      setSubmitError('토론방을 만들 그룹을 확인할 수 없어요. 메인에서 다시 시도해 주세요.');
      return;
    }

    setSubmitError('');
    setIsSubmitting(true);
    try {
      const result = await createDebateRoom({
        roomName: payload.title,
        debateTopic: payload.topic,
        debateType: payload.formatId,
        groupId,
        participantCount: payload.participantCount,
        steps: payload.steps,
        prepBetweenEnabled: payload.preparation.between.enabled,
        prepBetweenSeconds: payload.preparation.between.seconds,
        prepFinalEnabled: payload.preparation.final.enabled,
        prepFinalSeconds: payload.preparation.final.seconds,
      });
      setCreatedPayload(payload);
      setCreatedRoomId(result.debateRoomId);
      setView('complete');
    } catch (error) {
      const code = error instanceof ApiError ? error.code : '';
      setSubmitError(
        code === 'DEBATE_ROOM_NAME_BANNED_WORD'
          ? '토론방 제목에 부적절한 단어가 포함되어 있어요.'
          : error instanceof Error
            ? error.message
            : '토론방을 만들지 못했어요.',
      );
    } finally {
      setIsSubmitting(false);
    }
  };

  const headerTitle = view === 'settings' ? '토론 형식 설정' : '새 토론방 만들기';

  return (
    <Page>
      <AppHeader
        title={headerTitle}
        role={user.role}
        avatarSrc={avatar.icon}
        avatarAlt={avatar.label}
        notificationCount={user.role === 'teacher' ? 3 : undefined}
      />

      {view === 'basic' && (
        <NarrowMain>
          <IntroText>우리 그룹 친구들과 함께 토론할 방을 만들어요</IntroText>
          <FormStack>
            <BasicInfoField>
              <Input
                label="방 제목"
                placeholder="예: 4반 1조"
                value={basicInfo.title}
                onChange={(event) =>
                  setBasicInfo((current) => ({ ...current, title: event.target.value }))
                }
                error={showErrors && basicInfo.title.trim().length === 0}
                helperText={
                  showErrors && basicInfo.title.trim().length === 0
                    ? '방 제목을 입력해 주세요.'
                    : undefined
                }
              />
            </BasicInfoField>
            <BasicInfoField>
              <Input
                label="토론 주제 (논제)"
                placeholder="예: 교실에서 일회용품을 금지해야 한다"
                value={basicInfo.topic}
                onChange={(event) =>
                  setBasicInfo((current) => ({ ...current, topic: event.target.value }))
                }
                error={showErrors && basicInfo.topic.trim().length === 0}
                helperText={
                  showErrors && basicInfo.topic.trim().length === 0
                    ? '토론 주제를 입력해 주세요.'
                    : undefined
                }
              />
            </BasicInfoField>
            <Field>
              <Label>토론 유형</Label>
              <TypeGrid>
                {DEBATE_FORMATS.map((format) => (
                  <TypeButton
                    key={format.id}
                    type="button"
                    $active={basicInfo.formatId === format.id}
                    onClick={() => selectFormat(format.id)}
                  >
                    <span>{format.name}</span>
                    <TypeRatio>{format.ratio} (추천)</TypeRatio>
                  </TypeButton>
                ))}
              </TypeGrid>
              <FormatSummary size="sm">
                <SummaryHeader>
                  <SummaryTitle>
                    {selectedFormat.name} <Highlight>{selectedFormat.ratio} (추천)</Highlight>
                  </SummaryTitle>
                  <Chip>
                    총{' '}
                    {formatSeconds(
                      selectedFormat.steps.reduce((sum, step) => sum + step.seconds, 0),
                    )}
                  </Chip>
                  <Chip>{getDefaultParticipantCount(selectedFormat)}명</Chip>
                  {hasCrossExamStep(selectedFormat) && <Chip>공통(교차 질문) 포함</Chip>}
                </SummaryHeader>
                <MutedText>{selectedFormat.feature}</MutedText>
                <FeaturePointList>
                  {selectedFormat.featurePoints.map((point) => (
                    <FeaturePointItem key={point}>{point}</FeaturePointItem>
                  ))}
                </FeaturePointList>
              </FormatSummary>
              <HintText>
                유형을 고르면 다음 단계에서 순서·시간·인원을 자유롭게 바꿀 수 있어요
              </HintText>
            </Field>
            <ActionRow>
              <Button variant="outline" fullWidth onClick={() => navigate('/')}>
                메인으로
              </Button>
              <Button variant="primary" fullWidth onClick={goSettings}>
                다음
              </Button>
            </ActionRow>
          </FormStack>
        </NarrowMain>
      )}

      {view === 'settings' && (
        <Main>
          <FormatSummary size="md">
            <SummaryHeader>
              <SummaryTitle>
                {selectedFormat.name} <Highlight>{selectedFormat.ratio}</Highlight>
              </SummaryTitle>
              <Chip>총 {formatSeconds(totalSeconds)}</Chip>
              <Chip>{settings.participantCount}명</Chip>
            </SummaryHeader>
            <MutedText>{selectedFormat.feature}</MutedText>
          </FormatSummary>

          <CountRow>
            <StepSectionTitle>총 인원</StepSectionTitle>
            <Counter>
              <IconButton
                type="button"
                onClick={() =>
                  setSettings((current) => ({
                    ...current,
                    participantCount: clamp(
                      current.participantCount - 1,
                      MIN_PARTICIPANTS,
                      MAX_PARTICIPANTS,
                    ),
                  }))
                }
                disabled={settings.participantCount <= MIN_PARTICIPANTS}
              >
                −
              </IconButton>
              <CountValue>{settings.participantCount}명</CountValue>
              <IconButton
                type="button"
                onClick={() =>
                  setSettings((current) => ({
                    ...current,
                    participantCount: clamp(
                      current.participantCount + 1,
                      MIN_PARTICIPANTS,
                      MAX_PARTICIPANTS,
                    ),
                  }))
                }
                disabled={settings.participantCount >= MAX_PARTICIPANTS}
              >
                +
              </IconButton>
            </Counter>
            <CountHintText>2~8명 중 선택</CountHintText>
          </CountRow>

          <StepSectionHeader>
            <StepSectionTitle>발언 순서 · 시간</StepSectionTitle>
            <CountHintText>
              총 {settings.steps.length}단계 · {formatSeconds(totalSeconds)}
            </CountHintText>
            <StepCountNotice $error={invalidShortStepIds.length > 0}>
              {invalidShortStepIds.length > 0
                ? '한 번 발언 할때에는 최소 20초 이상 발언해야 합니다'
                : '1인당 발언 시간은 20초 이상 3분 미만으로 설정해주세요'}
            </StepCountNotice>
          </StepSectionHeader>

          <StepList>
            {settings.steps.map((step, index) => (
              <StepRowWrap
                key={step.id}
                $dropTarget={dropTargetStepId === step.id && draggingStepId !== step.id}
              >
                <StepRow
                  ref={(element) => {
                    stepRowRefs.current[step.id] = element;
                  }}
                  tabIndex={-1}
                  $dragging={draggingStepId === step.id}
                  $dropTarget={dropTargetStepId === step.id && draggingStepId !== step.id}
                  $invalid={invalidShortStepIds.includes(step.id)}
                  onDragOver={(event) => handleStepDragOver(event, step.id)}
                  onDragLeave={() => {
                    if (dropTargetStepId === step.id) setDropTargetStepId(null);
                  }}
                  onDrop={(event) => handleStepDrop(event, step.id)}
                >
                  <DragHandle
                    title="드래그해서 순서 변경"
                    draggable
                    onDragStart={(event) => handleStepDragStart(event, step.id)}
                    onDragEnd={() => {
                      setDraggingStepId(null);
                      setDropTargetStepId(null);
                    }}
                  >
                    <DragDot />
                    <DragDot />
                    <DragDot />
                    <DragDot />
                    <DragDot />
                    <DragDot />
                  </DragHandle>
                  <StepNumber>{index + 1}</StepNumber>
                  <SideGroup>
                    {(Object.keys(SIDE_LABEL) as DebateStepSide[]).map((side) => (
                      <SideButton
                        key={side}
                        type="button"
                        $active={step.side === side}
                        $side={side}
                        onClick={() => updateStep(step.id, { side })}
                      >
                        {SIDE_LABEL[side]}
                      </SideButton>
                    ))}
                  </SideGroup>
                  <StepInput
                    value={step.label}
                    onChange={(event) => updateStep(step.id, { label: event.target.value })}
                    aria-label={`${index + 1}번째 발언 이름`}
                  />
                  <TimeInput
                    type="number"
                    min={0}
                    value={Math.floor(step.seconds / 60)}
                    onChange={(event) =>
                      updateStepMinutes(step, Math.max(0, toSafeNumber(event.target.value)))
                    }
                    aria-label={`${index + 1}번째 발언 시간 분`}
                  />
                  <UnitText>분</UnitText>
                  <TimeInput
                    type="number"
                    min={0}
                    max={59}
                    step={5}
                    value={step.seconds % 60}
                    onChange={(event) =>
                      updateStepSecondsRemainder(step, toSafeNumber(event.target.value))
                    }
                    aria-label={`${index + 1}번째 발언 시간 초`}
                  />
                  <UnitText>초</UnitText>
                  <DeleteStepButton
                    type="button"
                    onClick={() => removeStep(step.id)}
                    disabled={settings.steps.length <= 1}
                    aria-label={`${index + 1}번째 발언 순서 삭제`}
                  >
                    ×
                  </DeleteStepButton>
                </StepRow>
              </StepRowWrap>
            ))}
          </StepList>

          <AddStepButton type="button" onClick={addStep}>
            + 순서 추가
          </AddStepButton>

          <PrepTitle>준비시간 설정</PrepTitle>
          <PrepStack>
            <PrepRow>
              <PrepBody>
                <PrepName>토론 사이사이 준비시간</PrepName>
                <HintText>각 발언 순서 사이에 주어지는 준비시간이에요 (5~20초)</HintText>
              </PrepBody>
              <Toggle
                type="button"
                $on={settings.prepBetweenEnabled}
                onClick={() =>
                  setSettings((current) => ({
                    ...current,
                    prepBetweenEnabled: !current.prepBetweenEnabled,
                  }))
                }
                aria-label="토론 사이사이 준비시간 사용 여부"
              >
                <ToggleKnob $on={settings.prepBetweenEnabled} />
              </Toggle>
              <PrepCounter $visible={settings.prepBetweenEnabled}>
                <IconButton
                  type="button"
                  onClick={() =>
                    setSettings((current) => ({
                      ...current,
                      prepBetweenSeconds: clamp(
                        current.prepBetweenSeconds - 5,
                        MIN_PREP_BETWEEN_SECONDS,
                        MAX_PREP_BETWEEN_SECONDS,
                      ),
                    }))
                  }
                  disabled={!settings.prepBetweenEnabled}
                >
                  −
                </IconButton>
                <CountValue>{settings.prepBetweenSeconds}초</CountValue>
                <IconButton
                  type="button"
                  onClick={() =>
                    setSettings((current) => ({
                      ...current,
                      prepBetweenSeconds: clamp(
                        current.prepBetweenSeconds + 5,
                        MIN_PREP_BETWEEN_SECONDS,
                        MAX_PREP_BETWEEN_SECONDS,
                      ),
                    }))
                  }
                  disabled={!settings.prepBetweenEnabled}
                >
                  +
                </IconButton>
              </PrepCounter>
            </PrepRow>
            <PrepRow>
              <PrepBody>
                <PrepName>최종 발언 전 준비시간</PrepName>
                <HintText>최종 발언을 앞두고 생각을 정리하는 시간이에요 (30초~1분)</HintText>
              </PrepBody>
              <Toggle
                type="button"
                $on={settings.prepFinalEnabled}
                onClick={() =>
                  setSettings((current) => ({
                    ...current,
                    prepFinalEnabled: !current.prepFinalEnabled,
                  }))
                }
                aria-label="최종 발언 전 준비시간 사용 여부"
              >
                <ToggleKnob $on={settings.prepFinalEnabled} />
              </Toggle>
              <PrepCounter $visible={settings.prepFinalEnabled}>
                <IconButton
                  type="button"
                  onClick={() =>
                    setSettings((current) => ({
                      ...current,
                      prepFinalSeconds: clamp(
                        current.prepFinalSeconds - 5,
                        MIN_PREP_FINAL_SECONDS,
                        MAX_PREP_FINAL_SECONDS,
                      ),
                    }))
                  }
                  disabled={!settings.prepFinalEnabled}
                >
                  −
                </IconButton>
                <CountValue>{formatSeconds(settings.prepFinalSeconds)}</CountValue>
                <IconButton
                  type="button"
                  onClick={() =>
                    setSettings((current) => ({
                      ...current,
                      prepFinalSeconds: clamp(
                        current.prepFinalSeconds + 5,
                        MIN_PREP_FINAL_SECONDS,
                        MAX_PREP_FINAL_SECONDS,
                      ),
                    }))
                  }
                  disabled={!settings.prepFinalEnabled}
                >
                  +
                </IconButton>
              </PrepCounter>
            </PrepRow>
          </PrepStack>

          {showErrors && settingsError && <HintText $error>{settingsError}</HintText>}

          <ActionRow>
            <Button
              variant="outline"
              fullWidth
              onClick={() => {
                setShowErrors(false);
                setView('basic');
              }}
            >
              이전
            </Button>
            {submitError && <HintText $error>{submitError}</HintText>}
            <Button
              variant="secondary"
              fullWidth
              onClick={() => void submit()}
              disabled={isSubmitting}
            >
              {isSubmitting ? '개설하는 중…' : '토론방 개설하기'}
            </Button>
          </ActionRow>
        </Main>
      )}

      {view === 'complete' && createdPayload && (
        <NarrowMain>
          <CompleteCard size="lg">
            <CompleteTitle>토론방이 만들어졌어요!</CompleteTitle>
            <CompleteSummary>
              <SummaryTitleRow>
                <strong>{createdPayload.title}</strong>
              </SummaryTitleRow>
              <SummaryTopicRow>{createdPayload.topic}</SummaryTopicRow>
              <SummaryMetaRow>
                {createdPayload.formatName} · 총 {formatSeconds(createdPayload.totalSeconds)} ·{' '}
                {createdPayload.participantCount}명 · {createdPayload.steps.length}단계
              </SummaryMetaRow>
            </CompleteSummary>
            <Button
              variant="primary"
              fullWidth
              onClick={() => {
                if (createdRoomId) {
                  const roomNavigationState = {
                    roomName: createdPayload.title,
                    debateTopic: createdPayload.topic,
                  };
                  window.sessionStorage.setItem(
                    `room:${createdRoomId}:meta`,
                    JSON.stringify(roomNavigationState),
                  );
                  navigate(`/rooms/${createdRoomId}/device-check`, {
                    state: roomNavigationState,
                  });
                }
              }}
            >
              대기방으로 이동하기
            </Button>
          </CompleteCard>
        </NarrowMain>
      )}

      <Modal
        isOpen={isMaxStepModalOpen}
        onClose={() => setIsMaxStepModalOpen(false)}
        maxWidth="360px"
      >
        <WarningModalTitle>발언 시간 제한</WarningModalTitle>
        <WarningModalDescription>3분 이상 발언이 불가능합니다.</WarningModalDescription>
        <Button fullWidth onClick={() => setIsMaxStepModalOpen(false)}>
          확인
        </Button>
      </Modal>
    </Page>
  );
}
