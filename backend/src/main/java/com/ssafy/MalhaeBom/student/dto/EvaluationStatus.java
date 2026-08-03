package com.ssafy.MalhaeBom.student.dto;

/**
 * 토론 상세의 AI 평가 진행 상태. 별도 상태 컬럼이 없으므로 final_report 적재 여부와 전사 상태로 파생한다.
 */
public enum EvaluationStatus {
  /** 토론이 아직 끝나지 않아 평가 파이프라인이 시작되지 않았다. */
  NOT_STARTED,
  /** 토론은 끝났고 전사/평가가 진행 중이다. */
  IN_PROGRESS,
  /** final_report 가 적재돼 개인/팀 리포트를 모두 읽을 수 있다. */
  COMPLETED,
  /**
   * 전사가 하나라도 실패했다. 평가는 방의 전사가 모두 COMPLETED 여야 트리거되므로 재전사 없이는 리포트가 생기지 않는다.
   */
  FAILED
}
