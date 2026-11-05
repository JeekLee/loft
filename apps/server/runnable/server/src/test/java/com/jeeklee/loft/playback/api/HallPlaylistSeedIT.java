package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import com.jeeklee.loft.playback.application.port.HallSeedAdmin;
import com.jeeklee.loft.playback.application.port.HallSeedLedger;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata;
import com.jeeklee.loft.playback.application.port.YouTubeMetadata.VideoInfo;
import com.jeeklee.loft.playback.application.service.HallPlaylistSeeder;
import com.jeeklee.loft.playback.application.service.HallPlaylistService;
import com.jeeklee.loft.playback.application.service.ItemView;
import com.jeeklee.loft.playback.domain.exception.PlaybackErrorCode;
import com.jeeklee.loft.playback.domain.model.VideoId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.util.List;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Real PostgreSQL transactions: successful receipt and add commit together, failures roll both back. */
@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class HallPlaylistSeedIT {
    @LocalServerPort
    int port;

    @Autowired
    HallPlaylistService hall;

    @Autowired
    HallSeedLedger ledger;

    @Autowired
    HallSeedAdmin admins;

    @MockitoBean
    YouTubeMetadata youtube;

    @Test
    void noAdminThenCrashResumeSkippedIdsOrderAndFinalMarker() {
        var seed = new HallPlaylistSeeder(hall, ledger, admins);
        List<String> ids = List.of("first000001", "bad00000001", "second00001");
        seed.seed(ids);
        assertThat(ledger.completed(HallPlaylistSeeder.SEED_KEY)).isFalse();
        new LoftHttp(port).devLogin("owner@example.com", "사장님");
        when(youtube.lookup(any())).thenAnswer(call -> {
            VideoId id = call.getArgument(0);
            if (id.value().equals("bad00000001")) {
                throw ExceptionCreator.create(PlaybackErrorCode.VIDEO_NOT_PLAYABLE);
            }
            return new VideoInfo(id.value(), OptionalLong.of(60_000));
        });
        var crashing = spy(hall);
        doAnswer(call -> {
                    call.callRealMethod();
                    throw new IllegalStateException("crash after committed add");
                })
                .when(crashing)
                .addYouTube(any(), anyString(), any(), any());
        assertThatThrownBy(() -> new HallPlaylistSeeder(crashing, ledger, admins).seed(ids))
                .isInstanceOf(IllegalStateException.class);
        assertThat(ledger.attempted(HallPlaylistSeeder.SEED_KEY, ids.getFirst()))
                .isTrue();
        assertThat(ledger.completed(HallPlaylistSeeder.SEED_KEY)).isFalse();
        seed.seed(ids);
        var admin = admins.find().orElseThrow();
        assertThat(hall.state(admin).upcoming())
                .extracting(ItemView::sourceRef)
                .containsExactly("first000001", "second00001");
        assertThat(ledger.attempted(HallPlaylistSeeder.SEED_KEY, "bad00000001")).isTrue();
        hall.state(admin).upcoming().forEach(item -> hall.remove(admin, item.id()));
        seed.seed(ids);
        assertThat(hall.state(admin).upcoming()).isEmpty();
    }

    @Test
    void transientMetadataOutageResumesCommittedPrefixWithoutSkippedReceiptsOrDuplicates() {
        new LoftHttp(port).devLogin("owner@example.com", "사장님");
        var admin = admins.find().orElseThrow();
        var seed = new HallPlaylistSeeder(hall, ledger, admins);
        List<String> ids = List.of("first000001", "second00001", "third000001");
        var outage = new AtomicBoolean(true);
        when(youtube.lookup(any())).thenAnswer(call -> {
            VideoId id = call.getArgument(0);
            if (outage.get() && id.value().equals("second00001")) {
                throw ExceptionCreator.create(PlaybackErrorCode.YOUTUBE_UNAVAILABLE);
            }
            return new VideoInfo(id.value(), OptionalLong.of(60_000));
        });

        seed.seed(ids);

        assertThat(ledger.completed(HallPlaylistSeeder.SEED_KEY)).isFalse();
        assertThat(ledger.attempted(HallPlaylistSeeder.SEED_KEY, ids.get(0))).isTrue();
        assertThat(ledger.attempted(HallPlaylistSeeder.SEED_KEY, ids.get(1))).isFalse();
        assertThat(ledger.attempted(HallPlaylistSeeder.SEED_KEY, ids.get(2))).isFalse();
        assertThat(hall.state(admin).upcoming()).extracting(ItemView::sourceRef).containsExactly(ids.getFirst());
        outage.set(false);
        seed.seed(ids);
        seed.seed(ids);

        assertThat(ledger.completed(HallPlaylistSeeder.SEED_KEY)).isTrue();
        assertThat(hall.state(admin).upcoming()).extracting(ItemView::sourceRef).containsExactlyElementsOf(ids);
        // The engine keeps a published state across tests; clear through its normal path before DB cleanup.
        hall.state(admin).upcoming().forEach(item -> hall.remove(admin, item.id()));
    }

    @Test
    void receiptFailureRollsBackTheAddAndDoesNotPublishIt() {
        new LoftHttp(port).devLogin("owner@example.com", "사장님");
        var admin = admins.find().orElseThrow();
        when(youtube.lookup(any())).thenReturn(new VideoInfo("rollback", OptionalLong.of(60_000)));
        assertThatThrownBy(() -> hall.addYouTube(admin, "https://youtu.be/rollback001", OptionalInt.empty(), () -> {
                    ledger.record("rollback-test", "rollback001", "added");
                    throw new IllegalStateException("receipt transaction failed");
                }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(ledger.attempted("rollback-test", "rollback001")).isFalse();
        assertThat(hall.state(admin).upcoming()).isEmpty();
    }
}
