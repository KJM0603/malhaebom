package com.ssafy.MalhaeBom.livekit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** LiveKit 설정 프로퍼티를 Spring Bean으로 등록한다. */
@Configuration
@EnableConfigurationProperties(LiveKitProperties.class)
public class LiveKitConfiguration {}
