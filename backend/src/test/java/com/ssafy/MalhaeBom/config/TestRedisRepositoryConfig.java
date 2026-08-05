package com.ssafy.MalhaeBom.config;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.repository.DebateRoomSessionRepository;
import com.ssafy.MalhaeBom.livekit.LiveKitTrackRegistryRepository;
import java.util.List;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@TestConfiguration(proxyBeanMethods = false)
public class TestRedisRepositoryConfig {

  @Bean
  DebateRoomSessionRepository debateRoomSessionRepository() {
    DebateRoomSessionRepository repository = mock(DebateRoomSessionRepository.class);
    when(repository.findAll()).thenReturn(List.of());
    return repository;
  }

  @Bean
  LiveKitTrackRegistryRepository liveKitTrackRegistryRepository() {
    return mock(LiveKitTrackRegistryRepository.class);
  }
}
