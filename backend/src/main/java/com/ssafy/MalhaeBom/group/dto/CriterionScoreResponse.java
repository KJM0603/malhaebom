package com.ssafy.MalhaeBom.group.dto;

import com.ssafy.MalhaeBom.report.domain.AiReportCriterion;

public record CriterionScoreResponse(String criterionCode, String speechScore, int score) {

  public static CriterionScoreResponse from(AiReportCriterion criterion) {
    return new CriterionScoreResponse(
        criterion.getCriterionCode(),
        criterion.getSpeechScore(),
        toNumericScore(criterion.getSpeechScore()));
  }

  private static int toNumericScore(String speechScore) {
    return switch (speechScore) {
      case "잘함" -> 3;
      case "부분수행" -> 2;
      case "개선필요" -> 1;
      case "판단불가" -> 0;
      default -> throw new IllegalArgumentException("지원하지 않는 발언 판정입니다.");
    };
  }
}
