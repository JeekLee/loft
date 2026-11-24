package com.jeeklee.loft.voice.infrastructure.external.livekit;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.voice.application.dto.VoiceToken;
import com.jeeklee.loft.voice.domain.model.room.VoiceParticipant;
import com.jeeklee.loft.voice.domain.model.room.VoiceRoom;
import com.jeeklee.loft.voice.infrastructure.config.LiveKitProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

/** Decodes the issued JWT: signature, identity, name, room, exact grants and TTL (Ruling R14, V1 report). */
class LiveKitTokenIssuerTest {

    static final String KEY = "test-key";
    static final String SECRET = "test-secret-that-is-at-least-32-characters";
    static final Instant NOW = Instant.parse("2026-11-05T10:00:00Z");
    static final String LUNA = "01890a5d-ac96-774b-bcce-b302099a8057";

    final LiveKitTokenIssuer issuer = new LiveKitTokenIssuer(
            new LiveKitProperties("wss://lk.example.test", null, KEY, SECRET, Duration.ofMinutes(10)),
            Clock.fixed(NOW, ZoneOffset.UTC));

    final VoiceToken token = issuer.issue(new VoiceRoom("loft-loft"), new VoiceParticipant(LUNA, "루나"));

    @Test
    void returnsTheConfiguredClientUrl() {
        assertThat(token.url()).isEqualTo("wss://lk.example.test");
    }

    @Test
    void isSignedWithTheApiSecretAndNamesTheApiKeyAsIssuer() throws Exception {
        String[] parts = segments();
        assertThat(parts).hasSize(3);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] expected = mac.doFinal((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(MessageDigest.isEqual(expected, Base64.getUrlDecoder().decode(parts[2])))
                .isTrue();
        assertThat(header().get("alg").asText()).isEqualTo("HS256");
        assertThat(claims().get("iss").asText()).isEqualTo(KEY);
    }

    @Test
    void identityIsTheUserIdAndNameIsTheNicknameName() throws Exception {
        JsonNode claims = claims();
        assertThat(claims.get("sub").asText()).isEqualTo(LUNA);
        assertThat(claims.get("name").asText()).isEqualTo("루나");
    }

    @Test
    void expiresTenMinutesAfterTheClock() throws Exception {
        assertThat(claims().get("exp").asLong())
                .isEqualTo(NOW.plus(Duration.ofMinutes(10)).getEpochSecond());
    }

    @Test
    void grantsExactlyJoinSubscribeAndMicrophonePublish() throws Exception {
        JsonNode video = claims().get("video");
        assertThat(video.get("room").asText()).isEqualTo("loft-loft");
        assertThat(video.get("roomJoin").asBoolean()).isTrue();
        assertThat(video.get("canSubscribe").asBoolean()).isTrue();
        assertThat(video.get("canPublish").asBoolean()).isTrue();
        assertThat(video.get("canPublishData").asBoolean()).isFalse();
        assertThat(video.get("canUpdateOwnMetadata").asBoolean()).isFalse();
        List<String> sources = new ArrayList<>();
        video.get("canPublishSources").forEach(source -> sources.add(source.asText()));
        assertThat(sources).containsExactly("microphone");
        List<String> fields = new ArrayList<>();
        video.fieldNames().forEachRemaining(fields::add);
        // No roomAdmin, roomCreate, roomList, roomRecord, ingressAdmin, hidden, recorder, agent, ...
        assertThat(fields)
                .containsExactlyInAnyOrder(
                        "room",
                        "roomJoin",
                        "canSubscribe",
                        "canPublish",
                        "canPublishData",
                        "canPublishSources",
                        "canUpdateOwnMetadata");
    }

    @Test
    void carriesNoOtherClaims() throws Exception {
        JsonNode claims = claims();
        List<String> fields = new ArrayList<>();
        claims.fieldNames().forEachRemaining(fields::add);
        // No metadata, attributes or room configuration; nbf/iat/jti are allowed (they are not permissions).
        assertThat(fields).isSubsetOf("iss", "sub", "name", "exp", "nbf", "iat", "jti", "video", "sip");
        assertThat(fields).contains("iss", "sub", "name", "exp", "video");
        // The SDK always writes a SIP grant object; it must grant nothing.
        if (claims.has("sip")) {
            List<String> sip = new ArrayList<>();
            claims.get("sip").properties().forEach(field -> {
                if (field.getValue().asBoolean(false)) {
                    sip.add(field.getKey());
                }
            });
            assertThat(sip).as("SIP grants set to true").isEmpty();
        }
    }

    /** header.payload.signature (JWT segments are base64url, never empty). */
    @SuppressWarnings("StringSplitter")
    private String[] segments() {
        return token.token().split("\\.");
    }

    private JsonNode header() throws Exception {
        return part(0);
    }

    private JsonNode claims() throws Exception {
        return part(1);
    }

    private JsonNode part(int index) throws Exception {
        return new ObjectMapper().readTree(Base64.getUrlDecoder().decode(segments()[index]));
    }
}
