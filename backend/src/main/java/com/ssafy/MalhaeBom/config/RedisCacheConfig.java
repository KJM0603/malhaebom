package com.ssafy.MalhaeBom.config;

import com.ssafy.MalhaeBom.student.dto.StudentTeamEvaluationResponse;
import java.time.Duration;
import java.util.List;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.data.redis.serializer.RedisSerializer;
import tools.jackson.databind.json.JsonMapper;

/**
 * DB 조회 결과를 Redis 에 얹는 캐시 계층. Redis 를 원본 저장소로 쓰는 RedisRepositoryConfig 와 달리 여기
 * 데이터는 전부 DB 에서 재구성할 수 있는 사본이므로, Redis 장애 시에는 예외를 올리지 않고 캐시를 건너뛰어
 * DB 조회로 폴백한다(LoggingCacheErrorHandler). 값은 캐시마다 타입을 지정한 JSON 으로 저장한다. JSON 에
 * 클래스명을 심는 다형성 직렬화는 record 같은 final 타입에서 타입 정보가 빠져 역직렬화가 깨지고 화이트리스트
 * 관리도 필요해서 쓰지 않는다. spring.cache.type=none 으로 기동하면 이 설정 전체가 빠져 캐시 없이 동작한다
 * (장애 시 킬스위치, 성능 비교 측정용).
 */
@Configuration(proxyBeanMethods = false)
@EnableCaching
@ConditionalOnProperty(name = "spring.cache.type", havingValue = "redis", matchIfMissing = true)
public class RedisCacheConfig implements CachingConfigurer {

  /**
   * 완료된 토론의 팀 평가. 완료 후에는 고쳐 쓰이지 않는 데이터라 무효화를 두지 않고, TTL 은 메모리 상한과
   * 그 가정이 깨졌을 때의 최대 노출 시간을 묶어두는 안전망이다. 캐싱 조건은 TeamEvaluationAssembler 참고.
   */
  public static final String TEAM_EVALUATIONS = "team-evaluations";

  @Bean
  public CacheManager cacheManager(RedisConnectionFactory connectionFactory) {
    RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig();
    return RedisCacheManager.builder(connectionFactory)
        .cacheDefaults(defaults)
        .withCacheConfiguration(
            TEAM_EVALUATIONS,
            defaults
                .entryTtl(Duration.ofHours(6))
                .disableCachingNullValues()
                .serializeValuesWith(
                    SerializationPair.fromSerializer(teamEvaluationsSerializer())))
        .build();
  }

  static RedisSerializer<List<StudentTeamEvaluationResponse>> teamEvaluationsSerializer() {
    JsonMapper mapper = JsonMapper.builder().build();
    return new JacksonJsonRedisSerializer<>(
        mapper,
        mapper
            .getTypeFactory()
            .constructCollectionType(List.class, StudentTeamEvaluationResponse.class));
  }

  @Override
  public CacheErrorHandler errorHandler() {
    return new LoggingCacheErrorHandler();
  }
}
