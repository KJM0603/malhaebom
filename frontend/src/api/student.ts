import { apiFetch } from './client';

export interface StudentCriterionResponse {
  criterionId: number;
  criterionCode: string;
  speechScore: string;
  observation: string;
  improvement: string;
}

export interface StudentEvaluationResponse {
  reportId: number;
  priorityImprovement: string;
  createdAt: string;
  criteria: StudentCriterionResponse[];
}

export type EvaluationStatus = 'NOT_STARTED' | 'IN_PROGRESS' | 'COMPLETED' | 'FAILED';

export interface StudentTeamEvaluationResponse {
  reportId: number;
  teamName: string;
  side: string;
  strategySummary: string;
  priorityImprovement: string;
  criteria: StudentCriterionResponse[];
}

export interface DebateHistoryResponse {
  debateRoomId: number;
  groupId: number;
  groupName: string;
  roomName: string;
  debateTopic: string;
  debateType: string;
  teamSide: string;
  roleName: string;
  createdAt: string;
  endedAt: string | null;
  evaluation: StudentEvaluationResponse | null;
}

export interface OverallEvaluationResponse {
  userReportId: number;
  /** 종합 총평. 나머지 세 문단과 달리 항상 존재한다. */
  content: string;
  /** 누적 피드백이 근거로 삼은 토론 수. 참여 토론 수와 다를 수 있다. */
  sessionCount: number | null;
  consistentStrengthsSummary: string | null;
  notableGrowthSummary: string | null;
  priorityNextAction: string | null;
  createdAt: string;
}

export interface StudentProfileResponse {
  studentId: number;
  realName: string;
  profileImageId: number;
  overallEvaluation: OverallEvaluationResponse | null;
  debates: DebateHistoryResponse[];
}

export interface TranscriptReportResponse {
  transcriptReportId: number;
  criterionCode: string;
  quotedText: string;
  observation: string;
  improvement: string;
  suggestedPhrase: string;
  createdAt: string;
}

export interface TranscriptResponse {
  transcriptId: number;
  userId: number;
  name: string | null;
  profileImageId: number | null;
  teamSide: string;
  roleName: string;
  content: string;
  spokenAt: string;
  endedAt: string | null;
  aiReports: TranscriptReportResponse[];
}

export interface StudentDebateDetailResponse {
  debateRoomId: number;
  roomName: string;
  debateTopic: string;
  debateType: string;
  teamSide: string;
  roleName: string;
  createdAt: string;
  endedAt: string | null;
  evaluationStatus: EvaluationStatus;
  teamEvaluations: StudentTeamEvaluationResponse[];
  personalEvaluation: StudentEvaluationResponse | null;
  transcripts: TranscriptResponse[];
}

export interface DebateRoomTeamEvaluationResponse {
  debateRoomId: number;
  roomName: string;
  debateTopic: string;
  debateType: string;
  createdAt: string;
  endedAt: string | null;
  evaluationStatus: EvaluationStatus;
  teamEvaluations: StudentTeamEvaluationResponse[];
}

export function fetchMyStudentProfile(): Promise<StudentProfileResponse> {
  return apiFetch<StudentProfileResponse>('/api/users/me/student-profile', { auth: true });
}

export function fetchMyDebate(debateRoomId: number): Promise<StudentDebateDetailResponse> {
  return apiFetch<StudentDebateDetailResponse>(`/api/users/me/debates/${debateRoomId}`, {
    auth: true,
  });
}

export function fetchStudentProfile(
  groupId: number,
  studentId: number,
): Promise<StudentProfileResponse> {
  return apiFetch<StudentProfileResponse>(`/api/groups/${groupId}/students/${studentId}/profile`, {
    auth: true,
  });
}

export function fetchStudentDebate(
  groupId: number,
  studentId: number,
  debateRoomId: number,
): Promise<StudentDebateDetailResponse> {
  return apiFetch<StudentDebateDetailResponse>(
    `/api/groups/${groupId}/students/${studentId}/debates/${debateRoomId}`,
    { auth: true },
  );
}

export function fetchDebateRoomTeamEvaluations(
  debateRoomId: number,
): Promise<DebateRoomTeamEvaluationResponse> {
  return apiFetch<DebateRoomTeamEvaluationResponse>(
    `/api/debate-rooms/${debateRoomId}/team-evaluations`,
    { auth: true },
  );
}
