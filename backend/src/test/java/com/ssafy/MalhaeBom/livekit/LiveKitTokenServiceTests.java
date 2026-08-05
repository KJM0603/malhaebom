package com.ssafy.MalhaeBom.livekit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nimbusds.jwt.SignedJWT;
import com.ssafy.MalhaeBom.livekit.exception.LiveKitConfigurationException;
import java.text.ParseException;
import java.util.Date;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LiveKitTokenServiceTests {

  private static final String API_KEY = "test-api-key";
  private static final String API_SECRET = "test-api-secret";

  @Test
  void createsParticipantTokenForDeterministicDebateRoom() throws Exception {
    LiveKitTokenService service = service(API_KEY, API_SECRET, 3600);

    String token = service.createJoinToken(12L, 34L, ParticipantType.PARTICIPANT);
    Map<String, Object> videoGrant = videoGrant(token);

    assertThat(service.roomName(12L)).isEqualTo("malhaebom-debate-12");
    SignedJWT claims = claims(token);
    assertThat(claims.getJWTClaimsSet().getSubject()).isEqualTo("user-34");
    Date expiresAt = claims.getJWTClaimsSet().getExpirationTime();
    assertThat(expiresAt).isAfter(new Date(System.currentTimeMillis() + 3590_000L));
    assertThat(videoGrant)
        .containsEntry("roomJoin", true)
        .containsEntry("room", "malhaebom-debate-12")
        .containsEntry("canPublish", true)
        .containsEntry("canSubscribe", true)
        .containsEntry("canPublishData", true);
    assertThat(token).doesNotContain(API_SECRET);
  }

  @Test
  void createsSpectatorTokenWithoutPublishPermissions() throws Exception {
    LiveKitTokenService service = service(API_KEY, API_SECRET, 3600);

    String token = service.createJoinToken(12L, 34L, ParticipantType.SPECTATOR);
    Map<String, Object> videoGrant = videoGrant(token);

    assertThat(videoGrant)
        .containsEntry("room", "malhaebom-debate-12")
        .containsEntry("canPublish", false)
        .containsEntry("canSubscribe", true)
        .containsEntry("canPublishData", false);
  }

  @Test
  void createsTeacherTokenWithPublishPermissions() throws Exception {
    LiveKitTokenService service = service(API_KEY, API_SECRET, 3600);

    String token = service.createJoinToken(12L, 34L, ParticipantType.TEACHER, true);
    Map<String, Object> videoGrant = videoGrant(token);

    assertThat(videoGrant)
        .containsEntry("room", "malhaebom-debate-12")
        .containsEntry("canPublish", true)
        .containsEntry("canSubscribe", true)
        .containsEntry("canPublishData", true);
  }

  @Test
  void supportsExplicitPublishRestrictionForLowLevelTokenCreation() throws Exception {
    LiveKitTokenService service = service(API_KEY, API_SECRET, 3600);

    String token = service.createJoinToken(12L, 34L, ParticipantType.PARTICIPANT, false);
    Map<String, Object> videoGrant = videoGrant(token);

    assertThat(videoGrant)
        .containsEntry("canPublish", false)
        .containsEntry("canSubscribe", true)
        .containsEntry("canPublishData", false);
  }

  @Test
  void rejectsMissingLiveKitCredentials() {
    LiveKitTokenService service = service("", "", 3600);

    assertThatThrownBy(() -> service.createJoinToken(1L, 2L, ParticipantType.PARTICIPANT))
        .isInstanceOf(LiveKitConfigurationException.class)
        .hasMessageContaining("LIVEKIT_API_KEY");
  }

  @Test
  void rejectsInvalidTokenTtl() {
    LiveKitTokenService service = service(API_KEY, API_SECRET, 0);

    assertThatThrownBy(() -> service.createJoinToken(1L, 2L, ParticipantType.PARTICIPANT))
        .isInstanceOf(LiveKitConfigurationException.class)
        .hasMessageContaining("LIVEKIT_TOKEN_TTL_SECONDS");
  }

  @Test
  void rejectsInvalidIdentifiersAndParticipantType() {
    LiveKitTokenService service = service(API_KEY, API_SECRET, 3600);

    assertThatThrownBy(() -> service.createJoinToken(0L, 2L, ParticipantType.PARTICIPANT))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.createJoinToken(1L, 0L, ParticipantType.PARTICIPANT))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.createJoinToken(1L, 2L, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private LiveKitTokenService service(String apiKey, String apiSecret, long ttlSeconds) {
    return new LiveKitTokenService(new LiveKitProperties(apiKey, apiSecret, ttlSeconds));
  }

  private SignedJWT claims(String token) throws ParseException {
    return SignedJWT.parse(token);
  }

  @SuppressWarnings("unchecked")
  private Map<String, Object> videoGrant(String token) throws ParseException {
    return (Map<String, Object>) claims(token).getJWTClaimsSet().getClaim("video");
  }
}
