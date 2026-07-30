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
  content: string;
  createdAt: string;
}

export interface StudentProfileResponse {
  studentId: number;
  realName: string;
  profileImageId: number;
  overallEvaluation: OverallEvaluationResponse | null;
  debates: DebateHistoryResponse[];
}

export function fetchMyStudentProfile(): Promise<StudentProfileResponse> {
  return apiFetch<StudentProfileResponse>('/api/users/me/student-profile', { auth: true });
}
