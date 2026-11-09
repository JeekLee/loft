package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.social.application.port.FriendNotifier;
import com.jeeklee.loft.social.application.port.FriendPresence;
import com.jeeklee.loft.social.domain.model.UserId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.features.friends=false")
class FriendsRealtimeDisabledIT {
    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    FriendNotifier notifier;

    @Autowired
    FriendPresence presence;

    @Test
    void visitStillReturnsTheOriginalInvalidRequestAndNoHintsArePushed() throws Exception {
        var http = new LoftHttp(port);
        var user = StudioTestClient.connect(port, http.devLogin("disabled-friends@example.com", "꺼짐"));
        try {
            user.join();
            user.send(ClientMessage.newBuilder()
                    .setVisitFriendStudio(VisitFriendStudio.newBuilder()
                            .setFriendUserId(user.selfId)
                            .setPassword("never logged"))
                    .build());
            assertThat(user.next(ServerMessage::hasError))
                    .isEqualTo(ServerMessages.error(com.jeeklee.loft.shared.exception.CommonErrorCode.INVALID_REQUEST));
            var ids = Set.of(UserId.of(user.selfId));
            notifier.changed(ids, FriendNotifier.Kind.REQUESTED);
            assertThat(presence.locate(ids)).isEmpty();
            user.send(ClientMessage.newBuilder()
                    .setPing(Ping.newBuilder().setClientSentAtMs(180))
                    .build());
            user.next(ServerMessage::hasPong);
            user.assertNothing(ServerMessage::hasFriendsChanged, 250);
        } finally {
            user.close();
            if (user.selfId != null) world.tell(new WorldCommand.Leave(new ParticipantId(user.selfId)));
        }
    }
}
