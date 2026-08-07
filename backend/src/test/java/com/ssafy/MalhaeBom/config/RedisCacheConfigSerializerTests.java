package com.ssafy.MalhaeBom.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.MalhaeBom.student.dto.StudentEvaluationResponse;
import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.RedisSerializer;

/**
 * Redis 캐시 값 직렬화기의 왕복 검증. record DTO 와 List.of 가 만드는 불변 리스트가 원래 값으로 복원되는지
 * Redis 없이 확인한다.
 */
class RedisCacheConfigSerializerTests {

  @Test
  void roundTripsTeamEvaluationListWithNestedRecords() {
    RedisSerializer<List<StudentTeamEvaluationResponse>> serializer =
        RedisCacheConfig.teamEvaluationsSerializer();
    List<StudentTeamEvaluationResponse> original =
        List.of(
            new StudentTeamEvaluationResponse(
                31L,
                "찬성 팀",
                "AFF",
                "전략 요약",
                "우선 개선점",
                List.of(
                    new StudentEvaluationResponse.CriterionResponse(
                        301L, "T1", "잘함", "관찰", "개선점"))),
            new StudentTeamEvaluationResponse(32L, "반대 팀", "NEG", "전략 요약", "우선 개선점", List.of()));

    List<StudentTeamEvaluationResponse> restored =
        serializer.deserialize(serializer.serialize(original));

    assertThat(restored).isEqualTo(original);
  }
}
