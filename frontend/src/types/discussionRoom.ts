export type DebateFormatId = 'minsa' | 'pf' | 'ld' | 'kp';
export type DebateStepSide = 'pro' | 'con' | 'both';

export interface DebateFormatStep {
  side: DebateStepSide;
  label: string;
  seconds: number;
}

export interface DebateFormat {
  id: DebateFormatId;
  name: string;
  ratio: string;
  perSide: number;
  feature: string;
  featurePoints: string[];
  steps: DebateFormatStep[];
}

export interface DiscussionRoomBasicInfo {
  title: string;
  topic: string;
  formatId: DebateFormatId;
}

export interface CustomDebateStep extends DebateFormatStep {
  id: number;
}

export interface DiscussionRoomSettings {
  participantCount: number;
  steps: CustomDebateStep[];
  prepBetweenEnabled: boolean;
  prepBetweenSeconds: number;
  prepFinalEnabled: boolean;
  prepFinalSeconds: number;
}

export type DiscussionRoomStatus = 'waiting' | 'inProgress' | 'completed';

export interface DiscussionRoomSummary {
  id: number;
  title: string;
  topic: string;
  formatName: string;
  status: DiscussionRoomStatus;
  hostUserName: string | null;
  participantCount: number;
  spectatorCount: number;
}

export interface DebateRoomCreateRequest {
  roomName: string;
  debateTopic: string;
  debateType: DebateFormatId;
  groupId: number;
  participantCount: number;
  steps: {
    order: number;
    side: DebateStepSide;
    label: string;
    seconds: number;
  }[];
  prepBetweenEnabled: boolean;
  prepBetweenSeconds: number;
  prepFinalEnabled: boolean;
  prepFinalSeconds: number;
}

export interface DebateRoomResult {
  debateRoomId: number;
}

export interface DebateRoomDetail {
  debateRoomId: number;
  roomName: string;
  debateTopic: string;
  debateType: string;
  hostUserId: number;
  hostUserName: string | null;
  groupId: number;
  createdAt: string;
  endedAt: string | null;
  participantCount: number;
  spectatorCount: number;
  status: 'WAITING' | 'PREPARING' | 'IN_PROGRESS' | 'FINISHED';
  inProgress: boolean;
}

export interface DebateRoomListResult {
  debateRooms: DebateRoomDetail[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
}

export interface CreateDiscussionRoomPayload {
  title: string;
  topic: string;
  formatId: DebateFormatId;
  formatName: string;
  formatRatio: string;
  participantCount: number;
  totalSeconds: number;
  steps: {
    order: number;
    side: DebateStepSide;
    label: string;
    seconds: number;
  }[];
  preparation: {
    between: {
      enabled: boolean;
      seconds: number;
    };
    final: {
      enabled: boolean;
      seconds: number;
    };
  };
}
