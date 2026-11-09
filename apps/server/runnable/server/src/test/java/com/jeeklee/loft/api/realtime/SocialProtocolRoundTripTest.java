package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.protocol.v1.ClientMessage;
import com.jeeklee.loft.protocol.v1.FriendsChanged;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.protocol.v1.VisitFriendStudio;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

class SocialProtocolRoundTripTest {
    @Test
    void visit_uses_client_field_180_with_the_same_bytes_as_typescript() throws Exception {
        var message = ClientMessage.newBuilder()
                .setVisitFriendStudio(
                        VisitFriendStudio.newBuilder().setFriendUserId("f").setPassword("p"))
                .build();
        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo("a20b060a0166120170");
        assertThat(ClientMessage.parseFrom(message.toByteArray())).isEqualTo(message);
    }

    @Test
    void hint_uses_server_field_180_with_the_same_bytes_as_typescript() throws Exception {
        var message = ServerMessage.newBuilder()
                .setFriendsChanged(FriendsChanged.getDefaultInstance())
                .build();
        assertThat(HexFormat.of().formatHex(message.toByteArray())).isEqualTo("a20b00");
        assertThat(ServerMessage.parseFrom(message.toByteArray())).isEqualTo(message);
        assertThat(message.getSeq()).isZero();
    }
}
