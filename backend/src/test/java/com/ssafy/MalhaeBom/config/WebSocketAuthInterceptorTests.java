package com.ssafy.MalhaeBom.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.MalhaeBom.debate.service.DebateRoomAccessService;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class WebSocketAuthInterceptorTests {

  private final ObjectProvider<JwtDecoder> jwtDecoderProvider = mock(ObjectProvider.class);
  private final DebateRoomAccessService accessService = mock(DebateRoomAccessService.class);
  private final MessageChannel channel = mock(MessageChannel.class);

  @Test
  void authenticatesDummyUserFromConnectHeader() {
    WebSocketAuthInterceptor interceptor =
        new WebSocketAuthInterceptor(true, jwtDecoderProvider, accessService);
    Message<byte[]> message = connectMessage("X-Dummy-User-Id", "20");

    Message<?> result = interceptor.preSend(message, channel);

    assertThat(StompHeaderAccessor.wrap(result).getUser().getName()).isEqualTo("20");
  }

  @Test
  void authenticatesJwtSubjectFromConnectHeader() {
    JwtDecoder jwtDecoder = mock(JwtDecoder.class);
    Jwt jwt =
        Jwt.withTokenValue("access-token")
            .header("alg", "HS256")
            .subject("21")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build();
    when(jwtDecoderProvider.getIfAvailable()).thenReturn(jwtDecoder);
    when(jwtDecoder.decode("access-token")).thenReturn(jwt);
    WebSocketAuthInterceptor interceptor =
        new WebSocketAuthInterceptor(false, jwtDecoderProvider, accessService);
    Message<byte[]> message = connectMessage("Authorization", "Bearer access-token");

    Message<?> result = interceptor.preSend(message, channel);

    assertThat(StompHeaderAccessor.wrap(result).getUser().getName()).isEqualTo("21");
  }

  @Test
  void allowsAuthorizedStateSubscription() {
    when(accessService.canAccess(10L, 20L)).thenReturn(true);
    WebSocketAuthInterceptor interceptor =
        new WebSocketAuthInterceptor(true, jwtDecoderProvider, accessService);
    Message<byte[]> message =
        message(
            StompCommand.SUBSCRIBE,
            "/topic/debate-rooms/10/state",
            new UsernamePasswordAuthenticationToken("20", null));

    assertThat(interceptor.preSend(message, channel)).isSameAs(message);
  }

  @Test
  void rejectsUnauthorizedOrUnknownDestination() {
    WebSocketAuthInterceptor interceptor =
        new WebSocketAuthInterceptor(true, jwtDecoderProvider, accessService);
    Message<byte[]> unauthorized =
        message(
            StompCommand.SUBSCRIBE,
            "/topic/debate-rooms/10/state",
            new UsernamePasswordAuthenticationToken("20", null));
    Message<byte[]> unknown =
        message(
            StompCommand.SUBSCRIBE,
            "/topic/debate-rooms/10/private",
            new UsernamePasswordAuthenticationToken("20", null));

    assertThatThrownBy(() -> interceptor.preSend(unauthorized, channel))
        .isInstanceOf(MessageDeliveryException.class);
    assertThatThrownBy(() -> interceptor.preSend(unknown, channel))
        .isInstanceOf(MessageDeliveryException.class);
  }

  private Message<byte[]> message(
      StompCommand command, String destination, UsernamePasswordAuthenticationToken user) {
    StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
    accessor.setDestination(destination);
    accessor.setUser(user);
    accessor.setLeaveMutable(true);
    return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
  }

  private Message<byte[]> connectMessage(String headerName, String headerValue) {
    StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
    accessor.setNativeHeader(headerName, headerValue);
    accessor.setLeaveMutable(true);
    return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
  }
}
