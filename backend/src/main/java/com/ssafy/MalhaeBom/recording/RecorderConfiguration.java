package com.ssafy.MalhaeBom.recording;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Configuration
@EnableConfigurationProperties(RecorderProperties.class)
public class RecorderConfiguration {
  @Bean("recorderRestClient")
  RestClient recorderRestClient(RecorderProperties properties) {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(properties.connectTimeoutMillis());
    factory.setReadTimeout(properties.readTimeoutMillis());
    return RestClient.builder().requestFactory(factory)
        .baseUrl(properties.aiBaseUrl() == null ? "http://localhost:8000" : properties.aiBaseUrl())
        .build();
  }

  @Bean("recorderTransitionRestClient")
  RestClient recorderTransitionRestClient(RecorderProperties properties) {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(properties.transitionConnectTimeoutMillis());
    factory.setReadTimeout(properties.transitionReadTimeoutMillis());
    return RestClient.builder().requestFactory(factory)
        .baseUrl(properties.aiBaseUrl() == null ? "http://localhost:8000" : properties.aiBaseUrl())
        .build();
  }

  @Bean("evaluationRestClient")
  RestClient evaluationRestClient(RecorderProperties properties) {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(properties.connectTimeoutMillis());
    factory.setReadTimeout(properties.resultTimeoutSeconds() * 1_000);
    return RestClient.builder().requestFactory(factory)
        .baseUrl(properties.aiBaseUrl() == null ? "http://localhost:8000" : properties.aiBaseUrl())
        .build();
  }
}
