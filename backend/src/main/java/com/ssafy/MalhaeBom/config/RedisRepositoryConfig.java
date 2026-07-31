package com.ssafy.MalhaeBom.config;

import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.livekit.LiveKitTrackRegistryRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.RedisKeyValueAdapter;
import org.springframework.data.redis.repository.configuration.EnableRedisRepositories;

/**
 * Cleans Redis repository indexes when TTL-backed debate and LiveKit hashes expire while this
 * application is running. The transition scheduler still tolerates stale entries because Redis
 * expiration events are not durable and can be missed while the application is stopped.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
    name = "app.redis.repositories.enabled",
    havingValue = "true",
    matchIfMissing = true)
@EnableRedisRepositories(
    basePackageClasses = {
      DebateRoomSessionRepository.class,
      LiveKitTrackRegistryRepository.class
    },
    enableKeyspaceEvents = RedisKeyValueAdapter.EnableKeyspaceEvents.ON_STARTUP,
    keyspaceNotificationsConfigParameter = "Ex")
public class RedisRepositoryConfig {}
