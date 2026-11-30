package com.jeeklee.loft.shared.support.realtime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.protocol.v1.*;
import java.time.Clock;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.*;

class RealtimeRoutesTest {
    @Test
    void duplicateHandlerBeansFailContextStartup() {
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(RealtimeHandlerBeans.class)
                .withBean(Clock.class, Clock::systemUTC)
                .withBean(RealtimeConnections.class, () -> mock(RealtimeConnections.class))
                .withBean(RealtimeLoginValidator.class, () -> socket -> true)
                .withBean(RealtimeLifecycle.class, () -> mock(RealtimeLifecycle.class))
                .withBean(
                        "first",
                        RealtimeRouteRegistrar.class,
                        () -> routes -> routes.register(ClientMessage.BodyCase.JOIN_WORLD, (s, m) -> {}))
                .withBean(
                        "duplicate",
                        RealtimeRouteRegistrar.class,
                        () -> routes -> routes.register(ClientMessage.BodyCase.JOIN_WORLD, (s, m) -> {}))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasRootCauseInstanceOf(IllegalStateException.class)
                            .hasStackTraceContaining("Duplicate realtime body: JOIN_WORLD");
                });
    }

    @Test
    void missingKnownBodyFailsBeforeEndpointStartup() {
        assertThatIllegalStateException()
                .isThrownBy(() -> allExcept(ClientMessage.BodyCase.JOIN_WORLD).build())
                .withMessageContaining("Missing realtime body: JOIN_WORLD");
    }

    private static RealtimeRoutes.Builder allExcept(ClientMessage.BodyCase excluded) {
        var builder = RealtimeRoutes.builder();
        for (var body : ClientMessage.BodyCase.values()) {
            if (body != ClientMessage.BodyCase.PING
                    && body != ClientMessage.BodyCase.BODY_NOT_SET
                    && body != excluded) {
                builder.register(body, (s, m) -> {});
            }
        }
        return builder;
    }

    @Test
    void duplicateBodyFailsBeforeEndpointStartup() {
        var builder = RealtimeRoutes.builder().register(ClientMessage.BodyCase.JOIN_WORLD, (s, m) -> {});
        assertThatIllegalStateException()
                .isThrownBy(() -> builder.register(ClientMessage.BodyCase.JOIN_WORLD, (s, m) -> {}))
                .withMessageContaining("JOIN_WORLD");
    }

    @Test
    void transportBodiesCannotBeOverridden() {
        for (var body :
                new ClientMessage.BodyCase[] {ClientMessage.BodyCase.PING, ClientMessage.BodyCase.BODY_NOT_SET}) {
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> RealtimeRoutes.builder().register(body, (s, m) -> {}));
        }
    }

    @Test
    void dispatchUsesExactBodyAndBuiltRegistryIsImmutable() {
        @SuppressWarnings("unchecked")
        BiConsumer<WebSocketSession, ClientMessage> route = mock(BiConsumer.class);
        var builder = allExcept(ClientMessage.BodyCase.JOIN_WORLD).register(ClientMessage.BodyCase.JOIN_WORLD, route);
        var routes = builder.build();
        assertThatIllegalStateException().isThrownBy(() -> builder.register(ClientMessage.BodyCase.MOVE, (s, m) -> {}));
        var socket = mock(WebSocketSession.class);
        var message = ClientMessage.newBuilder()
                .setJoinWorld(JoinWorld.getDefaultInstance())
                .build();
        assertThat(routes.dispatch(socket, message)).isTrue();
        verify(route).accept(socket, message);
        assertThat(routes.dispatch(
                        socket,
                        ClientMessage.newBuilder()
                                .setMove(Move.getDefaultInstance())
                                .build()))
                .isTrue();
        verifyNoMoreInteractions(route);
    }

    @Test
    void unknownAndUnsetBodiesPreserveInvalidRequestReplyAndKeepSocketOpen() throws Exception {
        var connections = mock(RealtimeConnections.class);
        var lifecycle = mock(RealtimeLifecycle.class);
        var socket = mock(WebSocketSession.class);
        when(lifecycle.admit(socket)).thenReturn(true);
        when(connections.beforeFrame(socket)).thenReturn(true);
        var handler = new RealtimeWebSocketHandler(
                Clock.systemUTC(),
                connections,
                s -> true,
                lifecycle,
                allExcept(ClientMessage.BodyCase.BODY_NOT_SET).build());
        // Future protobuf field 1000, length-delimited empty message: parse succeeds, body stays unknown.
        handler.handleBinaryMessage(socket, new BinaryMessage(new byte[] {(byte) 0xc2, 0x3e, 0}));
        handler.handleBinaryMessage(
                socket, new BinaryMessage(ClientMessage.getDefaultInstance().toByteArray()));
        verify(connections, times(2))
                .send(socket, ServerMessages.error(com.jeeklee.loft.shared.exception.CommonErrorCode.INVALID_REQUEST));
        verify(socket, never()).close(any());
    }
}
