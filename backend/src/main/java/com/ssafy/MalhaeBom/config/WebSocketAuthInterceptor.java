package com.ssafy.MalhaeBom.config;

import com.ssafy.MalhaeBom.debate.service.DebateRoomAccessService;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.stereotype.Component;

/** SockJS HTTP handshake 이후 STOMP 사용자 인증과 토론방 destination 권한을 검증한다. */
@Component
public class WebSocketAuthInterceptor implements ChannelInterceptor {

  private static final String AUTHORIZATION = "Authorization";
  private static final String DUMMY_USER_ID = "X-Dummy-User-Id";
  private static final String BEARER_PREFIX = "Bearer ";
  private static final Pattern SUBSCRIBE_DESTINATION =
      Pattern.compile("^/topic/debate-rooms/(\\d+)/(state|chat)$");
  private static final Pattern SEND_DESTINATION =
      Pattern.compile("^/app/debate-rooms/(\\d+)/chat$");

  private final boolean dummyAuthEnabled;
  private final ObjectProvider<JwtDecoder> jwtDecoderProvider;
  private final DebateRoomAccessService debateRoomAccessService;

  public WebSocketAuthInterceptor(
      @Value("${app.dummy-auth.enabled:false}") boolean dummyAuthEnabled,
      ObjectProvider<JwtDecoder> jwtDecoderProvider,
      DebateRoomAccessService debateRoomAccessService) {
    this.dummyAuthEnabled = dummyAuthEnabled;
    this.jwtDecoderProvider = jwtDecoderProvider;
    this.debateRoomAccessService = debateRoomAccessService;
  }

  @Override
  public Message<?> preSend(Message<?> message, MessageChannel channel) {
    StompHeaderAccessor accessor =
        MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
    if (accessor == null) {
      return message;
    }
    StompCommand command = accessor.getCommand();
    if (command == StompCommand.CONNECT) {
      Long userId = authenticate(accessor);
      accessor.setUser(
          new UsernamePasswordAuthenticationToken(userId.toString(), null, List.of()));
      return message;
    }

    if (command == StompCommand.SUBSCRIBE || command == StompCommand.SEND) {
      Long userId = authenticatedUserId(accessor);
      Long debateRoomId = debateRoomId(accessor.getDestination(), command);
      if (!debateRoomAccessService.canAccess(debateRoomId, userId)) {
        throw new MessageDeliveryException("토론방 실시간 채널에 접근할 권한이 없습니다.");
      }
    }
    return message;
  }

  private Long authenticate(StompHeaderAccessor accessor) {
    if (dummyAuthEnabled) {
      return parseUserId(accessor.getFirstNativeHeader(DUMMY_USER_ID));
    }

    String authorization = accessor.getFirstNativeHeader(AUTHORIZATION);
    if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
      throw new MessageDeliveryException("WebSocket 인증 토큰이 필요합니다.");
    }
    JwtDecoder decoder = jwtDecoderProvider.getIfAvailable();
    if (decoder == null) {
      throw new MessageDeliveryException("WebSocket JWT 검증기를 사용할 수 없습니다.");
    }
    try {
      Jwt jwt = decoder.decode(authorization.substring(BEARER_PREFIX.length()));
      return parseUserId(jwt.getSubject());
    } catch (RuntimeException exception) {
      throw new MessageDeliveryException("유효하지 않은 WebSocket 인증 토큰입니다.");
    }
  }

  private Long authenticatedUserId(StompHeaderAccessor accessor) {
    if (accessor.getUser() == null) {
      throw new MessageDeliveryException("인증되지 않은 WebSocket 세션입니다.");
    }
    return parseUserId(accessor.getUser().getName());
  }

  private Long debateRoomId(String destination, StompCommand command) {
    Pattern pattern = command == StompCommand.SUBSCRIBE ? SUBSCRIBE_DESTINATION : SEND_DESTINATION;
    Matcher matcher = destination == null ? pattern.matcher("") : pattern.matcher(destination);
    if (!matcher.matches()) {
      throw new MessageDeliveryException("허용되지 않은 WebSocket destination입니다.");
    }
    return Long.valueOf(matcher.group(1));
  }

  private Long parseUserId(String value) {
    try {
      if (value == null || value.isBlank()) {
        throw new NumberFormatException();
      }
      return Long.valueOf(value);
    } catch (NumberFormatException exception) {
      throw new MessageDeliveryException("유효하지 않은 WebSocket 사용자입니다.");
    }
  }
}
