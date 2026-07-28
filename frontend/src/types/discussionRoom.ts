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
