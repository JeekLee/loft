package com.jeeklee.loft.playback.application.service;

import static com.jeeklee.loft.playback.application.service.PlaybackFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.application.dto.Actor;
import com.jeeklee.loft.playback.application.dto.ItemView;
import com.jeeklee.loft.playback.domain.model.channel.ItemId;
import com.jeeklee.loft.playback.domain.model.common.UploadId;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PlaybackPerformTest {
    final PlaybackFixture f = new PlaybackFixture();

    @BeforeEach
    void enter() {
        f.performEnabled = true;
        f.audience.enter(ALICE.id(), PUBLIC_1);
        f.audience.enter(BOB.id(), PUBLIC_1);
        f.engine.occupancyChanged(PUBLIC_1, true);
    }

    ItemView song(boolean perform) {
        return f.queue.addUpload(ALICE, PUBLIC_1, f.upload(ALICE, 10_000), perform);
    }

    void report(ItemId item, Actor reporter, long chunks, long late, int p01) {
        f.engine.reportMargin(PUBLIC_1, reporter.id(), item.value(), chunks, late, p01, p01);
    }

    void finish() {
        f.scheduler.advance(Duration.ofMillis(11_500));
    }

    @ParameterizedTest
    @ValueSource(strings = {"natural", "skip", "delete", "clear", "empty", "upload", "close"})
    void everyStopEndsExactlyOnce(String stop) {
        var first = song(true);
        song(false);
        assertThat(f.stages).containsExactly("begin:" + first.id().value());
        f.state(PUBLIC_1);
        switch (stop) {
            case "natural" -> finish();
            case "skip" -> f.queue.skip(ALICE, PUBLIC_1, first.id());
            case "delete" -> f.queue.remove(ALICE, PUBLIC_1, first.id());
            case "clear" -> f.queue.clear(PUBLIC_1);
            case "empty" -> {
                f.audience.leave(ALICE.id(), PUBLIC_1);
                f.audience.leave(BOB.id(), PUBLIC_1);
                f.engine.occupancyChanged(PUBLIC_1, false);
            }
            case "upload" -> f.engine.removeUpload(new UploadId(first.sourceRef()));
            case "close" -> f.engine.close(PUBLIC_1);
            default -> throw new AssertionError(stop);
        }
        assertThat(f.stages)
                .containsExactly(
                        "begin:" + first.id().value(), "end:" + first.id().value());
    }

    @Test
    void noBeginForNormalSoundCloudAbsentAdderOrDisabledFlag() {
        song(false);
        finish();
        f.add(ALICE, PUBLIC_1, 10_000);
        finish();
        var waiting = song(false);
        var absent = song(true);
        f.audience.leave(ALICE.id(), PUBLIC_1);
        f.queue.skip(ADMIN, PUBLIC_1, waiting.id());
        assertThat(f.playing(PUBLIC_1)).isEqualTo(absent.id());
        assertThat(f.stages).isEmpty();
        f.audience.enter(ALICE.id(), PUBLIC_1);
        f.performEnabled = false;
        var disabled = song(true);
        finish();
        report(disabled.id(), BOB, 100, 1, 30);
        song(false);
        finish();
        assertThat(f.stages).isEmpty();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(500);
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 119, 120, 250})
    void raisesInFiftyMsStepsWhenLateOrLowAndNeverChangesCurrentDelay(int p01) {
        var first = song(true);
        song(false);
        report(first.id(), BOB, 100, p01 >= 120 ? 1 : 0, p01);
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(500);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(p01 == 30 ? 600 : 550);
        assertThat(f.state(PUBLIC_1).listenerDelayMs()).isEqualTo(500);
    }

    @Test
    void capsDecaysKeepsNoReportAndUsesConfiguredFloorAndResetsOnIdle() {
        var first = song(true);
        song(true);
        song(true);
        song(true);
        report(first.id(), BOB, 100, 1, Integer.MIN_VALUE);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(1500);
        report(f.playing(PUBLIC_1), BOB, 100, 1, -1000);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(1500);
        report(f.playing(PUBLIC_1), BOB, 100, 0, 250);
        finish();
        // Stored boost decays 1100 → 1050; effective D remains capped at 1500 with configured D=500.
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(1500);
        f.queue.setDelay(ADMIN, PUBLIC_1, 1000);
        song(true);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(1500);
        f.audience.leave(ALICE.id(), PUBLIC_1);
        f.audience.leave(BOB.id(), PUBLIC_1);
        f.engine.occupancyChanged(PUBLIC_1, false);
        f.audience.enter(ALICE.id(), PUBLIC_1);
        f.engine.occupancyChanged(PUBLIC_1, true);
        song(true);
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(1000);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void configuredDelayRoundTripRetainsBoostAndLateReportsStillRaiseIt(boolean lateWhileRaised) {
        var first = song(true);
        song(true);
        song(true);
        song(true);
        report(first.id(), BOB, 100, 0, 30);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(600);
        f.queue.setDelay(ADMIN, PUBLIC_1, 1500);
        if (lateWhileRaised) {
            report(f.playing(PUBLIC_1), BOB, 100, 1, 30);
        }
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(1500);
        f.queue.setDelay(ADMIN, PUBLIC_1, 500);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(lateWhileRaised ? 700 : 600);
    }

    @Test
    void storedBoostHasAnAbsolute1100MsBoundIndependentOfConfiguredDelay() {
        f.queue.setDelay(ADMIN, PUBLIC_1, 1500);
        var first = song(true);
        song(true);
        song(true);
        song(true);
        report(first.id(), BOB, 100, 1, Integer.MIN_VALUE);
        finish();
        f.queue.setDelay(ADMIN, PUBLIC_1, 400);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(1500);
        report(f.playing(PUBLIC_1), BOB, 100, 0, 250);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(1450);
    }

    @Test
    void rejectsOwnWrongItemOutsideTooFrequentAndInvalidReports() {
        var first = song(true);
        song(false);
        report(first.id(), ALICE, 100, 1, -1000);
        report(new ItemId("00000000-0000-7000-8000-000000000099"), BOB, 100, 1, -1000);
        report(first.id(), OWNER, 100, 1, -1000);
        report(first.id(), BOB, 0, 0, -1000);
        report(first.id(), BOB, 1, 2, -1000);
        report(first.id(), BOB, 100, 0, 250);
        f.scheduler.advance(Duration.ofMillis(3999));
        report(first.id(), BOB, 100, 1, -1000);
        f.scheduler.advance(Duration.ofMillis(7501));
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(500);
    }

    @Test
    void reportBudgetSurvivesItemBoundaryButOldItemStatisticsDoNot() {
        var first = song(true);
        var second = song(true);
        song(false);
        report(first.id(), BOB, 100, 0, 30);
        f.queue.skip(ALICE, PUBLIC_1, first.id());
        report(second.id(), BOB, 100, 1, -1000);
        f.queue.skip(ALICE, PUBLIC_1, second.id());
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(600);
    }

    @Test
    void failedStorageChangeRetainsStageAndReportsForExactlyOneSuccessfulBoundary() {
        var first = song(true);
        song(true);
        report(first.id(), BOB, 100, 1, 30);
        f.channels.failLocks(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> f.queue.skip(ALICE, PUBLIC_1, first.id()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(f.stages).containsExactly("begin:" + first.id().value());
        f.channels.failLocks(false);
        f.queue.skip(ALICE, PUBLIC_1, first.id());
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(600);
        assertThat(f.stages).hasSize(3);
        f.state(PUBLIC_1);
        assertThat(f.stages).hasSize(3);
    }

    @Test
    void worstListenerWinsAndHealthySongsDecayOnlyToConfiguredDelay() {
        var first = song(true);
        song(true);
        song(true);
        song(true);
        f.audience.enter(OWNER.id(), PUBLIC_1);
        report(first.id(), BOB, 100, 0, 300);
        report(first.id(), OWNER, 100, 0, 30);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(600);
        report(f.playing(PUBLIC_1), BOB, 100, 0, 250);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(550);
        report(f.playing(PUBLIC_1), BOB, 100, 0, 250);
        finish();
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(500);
    }

    @Test
    void acceptsAtFourSecondsAndUsesWorstReportAcrossListeners() {
        var first = song(true);
        song(false);
        report(first.id(), BOB, 100, 0, 250);
        f.scheduler.advance(Duration.ofSeconds(4));
        report(first.id(), BOB, 100, 0, 30);
        f.scheduler.advance(Duration.ofMillis(7500));
        assertThat(f.state(PUBLIC_1).nowPlaying().delayMs()).isEqualTo(600);
    }
}
