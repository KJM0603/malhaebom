/** Backend group API 계약(POST /api/groups, POST /api/groups/join)에 맞춘 타입.
 * 프론트엔드 API 연동 계층이 아직 없어 화면은 이 타입으로 목업 데이터를 다룬다. */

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

/** 메인 페이지 상단 그룹 필터에 필요한 요약 정보. API 연동 전이라 목업 데이터로 다룬다. */
export interface MyGroupSummary {
  id: string;
  name: string;
  inviteCode: string;
  memberCount: number;
  icon: string;
}
