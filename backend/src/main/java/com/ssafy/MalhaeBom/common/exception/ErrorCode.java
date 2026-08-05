package com.ssafy.MalhaeBom.common.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
  INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
  UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "사용자 인증 정보가 필요합니다."),
  INVALID_AUTHORIZATION_CODE(HttpStatus.UNAUTHORIZED, "카카오 인증 코드를 확인할 수 없습니다."),
  INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "Refresh Token이 유효하지 않습니다."),
  ACCOUNT_WITHDRAWN(HttpStatus.UNAUTHORIZED, "탈퇴한 계정입니다."),
  INVALID_INVITE_CODE(HttpStatus.BAD_REQUEST, "초대코드 형식이 올바르지 않습니다."),
  FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),
  ONBOARDING_REQUIRED(HttpStatus.FORBIDDEN, "온보딩을 완료해야 서비스를 이용할 수 있습니다."),
  ONBOARDING_ALREADY_COMPLETED(HttpStatus.CONFLICT, "이미 온보딩을 완료했습니다."),
  INVALID_TEACHER_INVITE_CODE(HttpStatus.BAD_REQUEST, "유효하지 않은 교사 인증코드입니다."),
  RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 리소스를 찾을 수 없습니다."),
  GROUP_NOT_FOUND(HttpStatus.NOT_FOUND, "그룹을 찾을 수 없습니다."),
  DEBATE_ROOM_NAME_BANNED_WORD(HttpStatus.BAD_REQUEST, "욕설을 포함하면 생성이 안됩니다."),
  DEBATE_ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "토론방을 찾을 수 없습니다."),
  DEBATE_ROOM_SESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "토론방 세션을 찾을 수 없습니다."),
  DEBATE_ROOM_FULL(HttpStatus.CONFLICT, "토론 참여 인원이 모두 찼습니다."),
  DEBATE_NOT_IN_ROOM(HttpStatus.BAD_REQUEST, "대기방에 입장하지 않았습니다."),
  DEBATE_NOT_PARTICIPANT(HttpStatus.BAD_REQUEST, "참여자만 역할을 선택할 수 있습니다."),
  DEBATE_SLOT_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 발언 슬롯을 찾을 수 없습니다."),
  DEBATE_SLOT_NOT_SELECTABLE(HttpStatus.BAD_REQUEST, "선택할 수 없는 슬롯입니다."),
  DEBATE_SLOT_ALREADY_TAKEN(HttpStatus.CONFLICT, "이미 다른 사용자가 선택한 슬롯입니다."),
  DEBATE_TEAM_CONFLICT(HttpStatus.BAD_REQUEST, "이미 다른 팀을 선택했습니다."),
  DEBATE_ROLE_REQUIRED(HttpStatus.BAD_REQUEST, "역할을 먼저 선택해야 합니다."),
  DEBATE_START_NOT_READY(HttpStatus.BAD_REQUEST, "모든 참여자가 역할을 선택하고 모든 발언 역할이 배정되어야 시작할 수 있습니다."),
  DEBATE_RECORDER_MANIFEST_INVALID(HttpStatus.CONFLICT, "STT 전사 manifest를 구성할 수 없습니다."),
  DEBATE_START_SNAPSHOT_CONFLICT(HttpStatus.CONFLICT, "기존 토론 시작 스냅샷이 현재 선택과 일치하지 않습니다."),
  DEBATE_ALREADY_STARTED(HttpStatus.CONFLICT, "이미 시작된 토론입니다."),
  DEBATE_CURRENT_SPEAKER_CANNOT_LEAVE(
      HttpStatus.BAD_REQUEST, "현재 발언 중인 교사는 발언을 마친 후 토론방을 나갈 수 있습니다."),
  DEBATE_NOT_IN_PROGRESS(HttpStatus.BAD_REQUEST, "현재 토론이 진행 중이 아닙니다."),
  DEBATE_NOT_CURRENT_SPEAKER(HttpStatus.FORBIDDEN, "현재 발언자만 다음 단계로 넘길 수 있습니다."),
  DEBATE_EARLY_ADVANCE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "동시 발언 단계는 제한시간까지 진행됩니다."),
  DEBATE_MEDIA_CONTROL_REQUIRES_PAUSE(
      HttpStatus.BAD_REQUEST, "토론이 일시정지된 동안에만 참가자 미디어를 제어할 수 있습니다."),
  DEBATE_MEDIA_CONTROL_FAILED(HttpStatus.SERVICE_UNAVAILABLE, "토론 미디어 제어에 실패했습니다."),
  EVENT_PAYLOAD_CONFLICT(HttpStatus.CONFLICT, "동일한 이벤트 ID에 다른 payload가 전달되었습니다."),
  RECORDING_TERMINAL_IMMUTABLE(HttpStatus.CONFLICT, "이미 종료된 전사 결과는 변경할 수 없습니다."),
  EVALUATION_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 평가가 완료된 토론입니다."),
  EVALUATION_INPUT_NOT_READY(HttpStatus.CONFLICT, "평가할 수 있는 전사 자료가 준비되지 않았습니다."),
  EVALUATION_ROOM_DELETED(HttpStatus.CONFLICT, "삭제된 토론방은 평가할 수 없습니다."),
  AI_EVALUATION_FAILED(HttpStatus.BAD_GATEWAY, "AI 평가 처리에 실패했습니다."),
  INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다.");

  private final HttpStatus status;
  private final String message;

  ErrorCode(HttpStatus status, String message) {
    this.status = status;
    this.message = message;
  }

  public HttpStatus status() {
    return status;
  }

  public String message() {
    return message;
  }
}
