package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.service.Actor;
import com.jeeklee.loft.playback.application.service.QueueService;
import com.jeeklee.loft.playback.domain.model.ChannelId;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.playback.domain.model.UploadId;
import com.jeeklee.loft.protocol.v1.PlaybackState;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.upload.application.service.UploadMeta;
import com.jeeklee.loft.upload.application.service.UploadService;
import com.jeeklee.loft.upload.application.service.UploadView;
import com.jeeklee.loft.upload.application.testing.Mp3Fixtures;
import com.jeeklee.loft.world.application.command.WorldCommand;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import com.jeeklee.loft.world.domain.model.ParticipantId;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * M5 P6 with {@code loft.features.playback} off (rule 11, Ruling R19): a queue change in a studio someone is inside
 * pushes nothing, entering pushes nothing, and RequestPlayback gets the EMPTY state. Same context configuration as
 * {@code UploadApiDisabledIT} (KI-008).
 */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.features.playback=false")
class PlaybackRealtimeDisabledIT {

    @LocalServerPort
    int port;

    @Autowired
    WorldRuntime world;

    @Autowired
    StudioDirectory directory;

    @Autowired
    QueueService queue;

    @Autowired
    UploadService uploads;

    @Test
    void nothingReachesTheWireAndRequestPlaybackIsEmpty() throws Exception {
        StudioDirectory.Loaded loaded = directory.load();
        world.tell(new WorldCommand.LoadDirectory(loaded.studios(), loaded.floors()));
        StudioTestClient luna = StudioTestClient.connect(port, new LoftHttp(port).devLogin("luna@example.com", "루나"));
        try {
            luna.join();
            Thread.sleep(300);
            luna.walkTo(112, 144);
            luna.entered("public-1", "");
            UploadView upload = uploads.upload(
                    new com.jeeklee.loft.upload.domain.model.MemberId(luna.selfId),
                    new ByteArrayInputStream(Mp3Fixtures.cbr(2_300)),
                    "a.mp3",
                    new UploadMeta("곡", null, null),
                    null);

            queue.addUpload(
                    new Actor(new MemberId(luna.selfId), "루나", false),
                    ChannelId.studio("public-1"),
                    new UploadId(upload.uploadId().value()),
                    false);
            luna.requestPlayback();

            ServerMessage reply = luna.next(ServerMessage::hasPlaybackState);
            assertThat(reply.getPlaybackState()).isEqualTo(PlaybackState.getDefaultInstance());
            assertThat(reply.getSeq()).isZero();
            luna.assertNothing(ServerMessage::hasPlaybackState, 500);
        } finally {
            luna.close();
            if (luna.selfId != null) {
                world.tell(new WorldCommand.Leave(new ParticipantId(luna.selfId)));
            }
        }
    }
}
