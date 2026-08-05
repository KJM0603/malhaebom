export interface CreateGroupPayload {
  groupName: string;
  groupDescription?: string;
}

export interface CreateGroupResult {
  /** Backend는 Long(JPA @Id)을 내려주므로 number로 받는다. */
  groupId: number;
  groupName: string;
  inviteCode: string;
}

export interface JoinGroupPayload {
  inviteCode: string;
}

export interface JoinGroupResult {
  groupId: number;
  groupName: string;
  memberCount: number;
}

export interface GroupSummary {
  groupId: number;
  groupName: string;
  groupDescription: string | null;
  memberCount: number;
  /** 참여 그룹 조회에서는 공개되지 않는다. */
  inviteCode: string | null;
}

export interface CriterionScore {
  criterionCode: string;
  speechScore: string;
  score: number;
}

export interface RecentEvaluation {
  reportId: number;
  summary: string;
  createdAt: string;
  criterionScores: CriterionScore[];
}

export interface GroupStudent {
  studentId: number;
  realName: string;
  profileImageId: number;
  participationCount: number;
  recentEvaluation: RecentEvaluation | null;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

/** 메인 페이지 표현에 필요한 그룹 요약 정보. */
export interface MyGroupSummary {
  id: number;
  name: string;
  inviteCode: string | null;
  memberCount: number;
  icon: string;
}
