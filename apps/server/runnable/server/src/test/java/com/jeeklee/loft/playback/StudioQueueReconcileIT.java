package com.jeeklee.loft.playback;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.playback.application.repository.PlaybackChannelRepository;
import com.jeeklee.loft.playback.application.service.ItemIdGenerator;
import com.jeeklee.loft.playback.application.service.StudioChannelReconciler;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.QueueItem;
import com.jeeklee.loft.playback.domain.model.channel.SongDuration;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.time.Clock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * TD-024 (#539): a revoked or returned studio whose after-commit queue clear failed (the listener only logs) loses its
 * channel and items on the next studio reconcile; live and public studios' queues are never touched. The real revoke,
 * the context's listener, engine and reconciler; the failure is a database trigger (no new Spring context, KI-008).
 */
@IntegrationTest
@ActiveProfiles("e2e")
class StudioQueueReconcileIT {

    private static final ChannelId PUBLIC_1 = ChannelId.studio("public-1");

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    PlaybackChannelRepository repository;

    @Autowired
    StudioChannelReconciler reconciler;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Clock clock;

    @AfterEach
    void dropTrigger() {
        jdbc.execute("drop trigger if exists td024_channel_delete on loft.playback_channel");
        jdbc.execute("drop function if exists loft.td024_channel_delete()");
    }

    @Test
    void aRevokedStudioWhoseClearFailedLosesItsQueueOnTheNextReconcile() {
        MemberId owner = member("revoked-owner@example.com", "회수주인");
        MemberId neighbour = member("live-owner@example.com", "이웃주인");
        StudioId revoked = allocate(owner, "회수될 방");
        StudioId live = allocate(neighbour, "남는 방");
        ChannelId revokedChannel = ChannelId.studio(revoked.value());
        ChannelId liveChannel = ChannelId.studio(live.value());
        insertItems(revokedChannel, 2);
        insertItems(liveChannel, 1);
        insertItems(PUBLIC_1, 1);

        jdbc.execute("create function loft.td024_channel_delete() returns trigger language plpgsql as $$ begin"
                + " raise exception 'injected channel delete failure'; end $$");
        jdbc.execute("create trigger td024_channel_delete before delete on loft.playback_channel for each row"
                + " execute function loft.td024_channel_delete()");
        allocation.revoke(revoked, owner, "test"); // commits; the after-commit clear fails and is only logged

        assertThat(channelRows(revokedChannel))
                .as("left behind by the failed clear")
                .isEqualTo(1);
        assertThat(items(revokedChannel)).isEqualTo(2);
        assertThat(reconciler.reconcile()).as("the database still refuses").isZero();
        assertThat(channelRows(revokedChannel)).isEqualTo(1);

        dropTrigger();
        assertThat(reconciler.reconcile()).isEqualTo(1);

        assertThat(channelRows(revokedChannel)).isZero();
        assertThat(items(revokedChannel)).isZero();
        assertThat(channelRows(liveChannel)).isEqualTo(1);
        assertThat(items(liveChannel)).isEqualTo(1);
        assertThat(channelRows(PUBLIC_1)).isEqualTo(1);
        assertThat(items(PUBLIC_1)).isEqualTo(1);
        assertThat(reconciler.reconcile()).isZero();
        assertThat(items(liveChannel)).isEqualTo(1);
    }

    @Test
    void aReturnedStudioWhoseEventNeverArrivedIsAlsoCleared() {
        MemberId owner = member("returned-owner@example.com", "반납주인");
        StudioId returned = allocate(owner, "반납될 방");
        ChannelId channel = ChannelId.studio(returned.value());
        insertItems(channel, 1);
        // The return commits but its event is lost (a crash after the commit): mark the studio returned directly.
        jdbc.update("update loft.studio set status = 'RETURNED', ended_at = now() where id = ?", returned.value());

        assertThat(reconciler.reconcile()).isEqualTo(1);

        assertThat(channelRows(channel)).isZero();
        assertThat(items(channel)).isZero();
    }

    private MemberId member(String email, String nickname) {
        new LoftHttp(port).devLogin(email, nickname);
        return new MemberId(
                users.findByGoogleSubject("dev:" + email).orElseThrow().id().value());
    }

    private StudioId allocate(MemberId owner, String name) {
        return allocation.approve(applications.submit(owner, name, ""), owner).studioId();
    }

    private void insertItems(ChannelId channel, int n) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            var stored = repository.lock(channel);
            ItemIdGenerator ids = new ItemIdGenerator(clock, new java.security.SecureRandom());
            for (int i = 0; i < n; i++) {
                stored = stored.add(
                        new QueueItem(
                                ids.next(),
                                channel,
                                0,
                                ItemSource.SOUNDCLOUD,
                                "dQw4w9WgXcQ",
                                "song " + i,
                                new SongDuration(60_000),
                                null,
                                new com.jeeklee.loft.playback.domain.model.common.MemberId(
                                        String.format("00000000-0000-7000-8000-%012d", i + 1)),
                                String.format("사람%d#%04d", i + 1, i + 1),
                                false,
                                clock.instant()),
                        null);
            }
            repository.save(stored);
        });
    }

    private int channelRows(ChannelId channel) {
        Integer n = jdbc.queryForObject(
                "select count(*) from loft.playback_channel where channel_id = ?", Integer.class, channel.value());
        return n == null ? 0 : n;
    }

    private int items(ChannelId channel) {
        Integer n = jdbc.queryForObject(
                "select count(*) from loft.playback_item where channel_id = ?", Integer.class, channel.value());
        return n == null ? 0 : n;
    }
}
