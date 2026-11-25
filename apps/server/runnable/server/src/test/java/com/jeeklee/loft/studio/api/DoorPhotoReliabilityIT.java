package com.jeeklee.loft.studio.api;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.shared.setting.storage.ImageObjects;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.DoorPhoto;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import com.jeeklee.loft.track.application.service.TrackService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class DoorPhotoReliabilityIT {
    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    StudioRepository studios;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    StudioDoorService doors;

    @Autowired
    ImageObjects images;

    @Autowired
    TrackService uploads;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PlatformTransactionManager transactions;

    @Test
    void removalQueueFailureRollsBackEveryLifecycleMutation() throws Exception {
        var http = new LoftHttp(port);
        String session = http.devLogin("atomic@example.com", "사진주인");
        MemberId owner = new MemberId(users.findByGoogleSubject("dev:atomic@example.com")
                .orElseThrow()
                .id()
                .value());
        StudioId id =
                allocation.approve(applications.submit(owner, "사진", ""), owner).studioId();
        doors.put(owner, png());
        Studio before = studios.findById(id).orElseThrow();
        String key = before.doorPhoto().key();
        failRemovalInsert(key);
        try {
            for (String action : java.util.List.of("replace", "remove", "admin", "return", "revoke", "account")) {
                if (action.equals("account")) {
                    assertThat(http.send("DELETE", "/api/me", session, null, true)
                                    .statusCode())
                            .isEqualTo(500);
                    assertThat(users.findByGoogleSubject("dev:atomic@example.com"))
                            .isPresent();
                } else {
                    assertThatThrownBy(() -> {
                                switch (action) {
                                    case "replace" -> doors.put(owner, png());
                                    case "remove" -> doors.remove(owner);
                                    case "admin" -> doors.removeAsAdmin(id);
                                    case "return" -> allocation.returnStudio(owner);
                                    case "revoke" -> allocation.revoke(id, owner, "test");
                                    default -> throw new AssertionError(action);
                                }
                            })
                            .as(action)
                            .isInstanceOf(RuntimeException.class);
                }
                Studio after = studios.findById(id).orElseThrow();
                assertThat(after.doorPhoto()).as(action).isEqualTo(before.doorPhoto());
                assertThat(after.status()).as(action).isEqualTo(before.status());
                assertThat(images.read(key)).as(action).isNotEmpty();
                assertThat(jdbc.queryForObject(
                                "select count(*) from loft.storage_object_removals where object_key=?",
                                Integer.class,
                                key))
                        .isZero();
            }
        } finally {
            stopFailing();
        }
    }

    @Test
    void durableJournalRecoversWhenRollbackEnqueueAndReconciliationEnqueueBothFail() throws Exception {
        new LoftHttp(port).devLogin("orphan@example.com", "사진주인");
        MemberId owner = new MemberId(users.findByGoogleSubject("dev:orphan@example.com")
                .orElseThrow()
                .id()
                .value());
        StudioId id =
                allocation.approve(applications.submit(owner, "사진", ""), owner).studioId();
        byte[] bytes = png();
        failRemovalInsert("*");
        String key;
        try {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                doors.put(owner, bytes);
                status.setRollbackOnly();
            });
            assertThat(studios.findById(id).orElseThrow().doorPhoto()).isNull();
            key = jdbc.queryForObject("select object_key from loft.storage_write_intents", String.class);
            assertThat(key).isNotNull();
            assertThat(images.read(key)).isNotEmpty();
            assertThat(jdbc.queryForObject("select count(*) from loft.storage_object_removals", Integer.class))
                    .isZero();
            assertThat(images.reconcile()).isZero(); // Young pending writes have a one-hour grace period.
            jdbc.update("update loft.storage_write_intents set started_at = now() - interval '2 hours'");
            assertThatThrownBy(images::reconcile).isInstanceOf(RuntimeException.class);
            assertThat(jdbc.queryForObject("select count(*) from loft.storage_write_intents", Integer.class))
                    .isEqualTo(1);
        } finally {
            stopFailing();
        }
        assertThat(images.reconcile()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from loft.storage_write_intents", Integer.class))
                .isZero();
        uploads.removeQueuedObjects();
        assertThatThrownBy(() -> images.read(key))
                .isInstanceOf(com.jeeklee.loft.shared.setting.storage.ObjectStoreException.class);
    }

    @Test
    void confirmedImagesHaveNoRecoveryIntentAndAreNotReclaimed() throws Exception {
        new LoftHttp(port).devLogin("confirmed@example.com", "사진주인");
        MemberId owner = new MemberId(users.findByGoogleSubject("dev:confirmed@example.com")
                .orElseThrow()
                .id()
                .value());
        StudioId id =
                allocation.approve(applications.submit(owner, "사진", ""), owner).studioId();
        doors.put(owner, png());
        String key = studios.findById(id).orElseThrow().doorPhoto().key();
        assertThat(jdbc.queryForObject("select count(*) from loft.storage_write_intents", Integer.class))
                .isZero();
        assertThat(images.reconcile()).isZero();
        uploads.removeQueuedObjects();
        assertThat(images.read(key)).isNotEmpty();
    }

    @Test
    void reconciliationSkipsAnExpiredIntentLockedByAnInFlightWriter() throws Exception {
        String key = "door-photos/0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5c/999.png";
        jdbc.update(
                "insert into loft.storage_write_intents (object_key,started_at) values (?,now()-interval '2 hours')",
                key);
        var locked = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            var writer = executor.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
                jdbc.queryForObject(
                        "select object_key from loft.storage_write_intents where object_key=? for update",
                        String.class,
                        key);
                locked.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
            }));
            assertThat(locked.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(images.reconcile()).isZero();
            release.countDown();
            writer.get(2, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(images.reconcile()).isEqualTo(1);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    private void failRemovalInsert(String key) {
        jdbc.execute("create function loft.k1_fail_removal() returns trigger language plpgsql as $$ begin if "
                + (key.equals("*") ? "true" : "new.object_key='" + key + "'")
                + " then raise exception 'injected removal queue failure'; end if; return new; end $$");
        jdbc.execute(
                "create trigger k1_fail_removal before insert on loft.storage_object_removals for each row execute function loft.k1_fail_removal()");
    }

    private void stopFailing() {
        jdbc.execute("drop trigger if exists k1_fail_removal on loft.storage_object_removals");
        jdbc.execute("drop function if exists loft.k1_fail_removal()");
    }

    private static byte[] png() throws Exception {
        var image = new BufferedImage(DoorPhoto.SIZE, DoorPhoto.SIZE, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < DoorPhoto.SIZE; y++) for (int x = 0; x < DoorPhoto.SIZE; x++) image.setRGB(x, y, 0x6e96e6);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }
}
