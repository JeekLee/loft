package com.jeeklee.loft.shared.support.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jeeklee.loft.identity.api.security.IdentityAccountSecurityPolicy;
import com.jeeklee.loft.identity.api.support.IdentityFixtures;
import com.jeeklee.loft.identity.api.support.InMemoryUserRepository;
import com.jeeklee.loft.identity.domain.model.user.GoogleAccount;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.shared.support.realtime.RealtimeSessionAttributes;
import com.jeeklee.loft.shared.support.security.realtime.SecurityRealtimeHandshake;
import com.jeeklee.loft.shared.support.security.spi.SecurityErrorWriter;
import java.security.Principal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.web.socket.handler.BinaryWebSocketHandler;

class IdentityRealtimeHandshakeTest {

    private final InMemoryUserRepository users = new InMemoryUserRepository();
    private final ObjectMapper objectMapper =
            JsonMapper.builder().findAndAddModules().build();
    private final SecurityErrorWriter writer = (response, status, code, error) -> {
        response.setStatus(status);
        objectMapper.writeValue(response.getOutputStream(), java.util.Map.of("code", code.getCode()));
    };
    private final SecurityRealtimeHandshake interceptor = new SecurityRealtimeHandshake(
            new IdentityAccountSecurityPolicy(
                    new com.jeeklee.loft.identity.application.service.AccountPresentationService(
                            new com.jeeklee.loft.identity.application.service.AccountService(
                                    users, event -> {}, fact -> {}, IdentityFixtures.CLOCK)),
                    new org.springframework.web.servlet.handler.HandlerMappingIntrospector()),
            writer,
            java.util.List.of());

    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Map<String, Object> attributes = new HashMap<>();

    @Test
    void anonymousIsRejectedWith401() throws Exception {
        assertThat(handshake(null, null)).isFalse();

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(errorCode()).isEqualTo("COM-401");
        assertThat(attributes).isEmpty();
    }

    @Test
    void unauthenticatedTokenIsRejectedWith401() throws Exception {
        TestingAuthenticationToken token =
                new TestingAuthenticationToken(login().id().value(), null);
        token.setAuthenticated(false);

        assertThat(handshake(token, null)).isFalse();

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void deletedUserIsRejectedWith401() throws Exception {
        User user = onboarded();
        users.delete(user.id());

        assertThat(handshake(principal(user), null)).isFalse();

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(errorCode()).isEqualTo("COM-401");
    }

    @Test
    void principalThatIsNotAUserIdIsRejectedWith401() throws Exception {
        assertThat(handshake(new TestingAuthenticationToken("not-a-uuid", null, List.of()), null))
                .isFalse();

        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void userWithoutNicknameIsRejectedWith403() throws Exception {
        assertThat(handshake(principal(login()), null)).isFalse();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(errorCode()).isEqualTo("IDN-004");
        assertThat(attributes).isEmpty();
    }

    /** M2 W4: the nickname alone is not onboarded; the avatar step must be done too. */
    @Test
    void userWithNicknameButNoAvatarIsRejectedWith403() throws Exception {
        User user = login();
        IdentityFixtures.nicknames(users).set(user.id(), "루나");

        assertThat(handshake(principal(user), null)).isFalse();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(errorCode()).isEqualTo("IDN-004");
        assertThat(attributes).isEmpty();
    }

    @Test
    void onboardedUserIsAcceptedAndBoundToTheSocketSession() throws Exception {
        User user = onboarded();
        MockHttpSession httpSession = new MockHttpSession(null, "http-session-1");

        assertThat(handshake(principal(user), httpSession)).isTrue();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(attributes)
                .containsEntry(RealtimeSessionAttributes.USER_ID, user.id().value())
                .containsEntry(RealtimeSessionAttributes.HTTP_SESSION_ID, "http-session-1");
    }

    private boolean handshake(@Nullable Principal principal, @Nullable MockHttpSession session) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/ws");
        request.setUserPrincipal(principal);
        if (session != null) {
            request.setSession(session);
        }
        return interceptor.beforeHandshake(
                new ServletServerHttpRequest(request),
                new ServletServerHttpResponse(response),
                new BinaryWebSocketHandler(),
                attributes);
    }

    private String errorCode() throws Exception {
        return objectMapper
                .readTree(response.getContentAsByteArray())
                .get("code")
                .asText();
    }

    private User login() {
        return IdentityFixtures.googleLogins(users).login(new GoogleAccount("sub-1", "a@example.com", true), null);
    }

    private User onboarded() {
        User user = login();
        IdentityFixtures.nicknames(users).set(user.id(), "루나");
        IdentityFixtures.avatars(users).set(user.id(), IdentityFixtures.OTHER_LOOK);
        return user;
    }

    private static TestingAuthenticationToken principal(User user) {
        return new TestingAuthenticationToken(user.id().value(), null, "ROLE_USER");
    }
}
