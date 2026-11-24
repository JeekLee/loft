package com.jeeklee.loft.library.domain.model;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.library.domain.model.common.MemberId;
import com.jeeklee.loft.library.domain.model.library.*;
import com.jeeklee.loft.library.domain.model.library.Library;
import com.jeeklee.loft.library.domain.model.library.LibraryFolder;
import com.jeeklee.loft.library.domain.model.track.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class LibraryTest {
    private static final Instant NOW = Instant.parse("2026-11-07T00:00:00Z");

    @Test
    void namesUseStrippedCodePointsAndRejectLineBreaks() {
        assertThat(Library.name("  음악  ")).isEqualTo("음악");
        assertThat(Library.name("🎵".repeat(40))).hasSize(80);
        for (String bad : List.of(" ", "a\nb", "a\rb", "a\u2028b", "🎵".repeat(41)))
            assertThatThrownBy(() -> Library.name(bad)).hasMessageContaining("LIB-002");
    }

    @Test
    void folderTreeRejectsCyclesDepthAndSiblingNames() {
        Library l = new Library(List.of(), List.of());
        UUID top = UUID.randomUUID();
        l = l.createFolder(top, "top", null, NOW);
        Library one = l;
        assertThatThrownBy(() -> one.createFolder(UUID.randomUUID(), " top ", null, NOW))
                .hasMessageContaining("LIB-003");
        UUID parent = top;
        for (int i = 2; i <= 10; i++) {
            UUID id = UUID.randomUUID();
            l = l.createFolder(id, "level" + i, parent, NOW);
            parent = id;
        }
        Library full = l;
        UUID bottom = parent;
        assertThatThrownBy(() -> full.createFolder(UUID.randomUUID(), "too deep", bottom, NOW))
                .hasMessageContaining("LIB-004");
        assertThatThrownBy(() -> full.move(top, bottom)).hasMessageContaining("LIB-005");
        UUID other = UUID.randomUUID();
        l = l.createFolder(other, "other", null, NOW);
        Library tree = l;
        assertThatThrownBy(() -> tree.move(top, other)).hasMessageContaining("LIB-004");
        assertThat(tree.deleteFolder(top).folders())
                .extracting(LibraryFolder::id)
                .containsExactly(other);
    }

    @Test
    void capsAndDurationAreDomainRules() {
        Library l = new Library(List.of(), List.of());
        for (int i = 0; i < 200; i++) l = l.createFolder(UUID.randomUUID(), "f" + i, null, NOW);
        Library full = l;
        assertThatThrownBy(() -> full.createFolder(UUID.randomUUID(), "extra", null, NOW))
                .hasMessageContaining("LIB-006");
        for (int ms : List.of(-1, 0, 999, 1200001))
            assertThatThrownBy(() -> Library.duration(ms)).hasMessageContaining("LIB-010");
        Library.duration(1000);
        Library.duration(1200000);
    }

    @Test
    void dedupeRefreshesAndUnionsWithoutChangingExistingMembershipTimes() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        Library l = new Library(List.of(), List.of())
                .createFolder(a, "a", null, NOW)
                .createFolder(b, "b", null, NOW);
        LibraryEntry first = sc("123", "old");
        l = l.saveSoundCloud(first, List.of(a), NOW);
        l = l.put(l.item(first.id()).unplayable());
        Instant later = NOW.plusSeconds(2);
        l = l.saveSoundCloud(sc("123", "new"), List.of(a, b), later);
        assertThat(l.items()).hasSize(1);
        LibraryEntry saved = l.items().getFirst();
        assertThat(saved.id()).isEqualTo(first.id());
        assertThat(saved.saved().track()).isEqualTo(first.saved().track());
        assertThat(saved.track().createdAt()).isEqualTo(first.track().createdAt());
        assertThat(saved.addedAt()).isEqualTo(first.addedAt());
        assertThat(saved.title()).isEqualTo("new");
        assertThat(saved.playable()).isTrue();
        assertThat(saved.memberships()).containsEntry(a, NOW).containsEntry(b, later);
        assertThat(saved.refreshRevision()).isEqualTo(1);
        assertThat(saved.withMemberships(Map.of()).refreshRevision()).isEqualTo(1);
        assertThat(saved.unplayable().refreshRevision()).isEqualTo(1);
        assertThat(l.rename(a, "renamed").item(first.id()).refreshRevision()).isEqualTo(1);
        assertThat(l.saveSoundCloud(sc("123", "new"), List.of(a, b), later)
                        .item(first.id())
                        .refreshRevision())
                .isEqualTo(2);
    }

    @Test
    void itemCapStillAllowsDedupeButUploadsCountTowardSaveCap() {
        List<LibraryEntry> items = new ArrayList<>();
        for (int i = 0; i < 1000; i++) items.add(sc("" + i, "t"));
        Library full = new Library(List.of(), items);
        assertThatThrownBy(() -> full.saveSoundCloud(sc("extra", "t"), List.of(), NOW))
                .hasMessageContaining("LIB-007");
        assertThat(full.saveSoundCloud(sc("0", "refresh"), List.of(), NOW).items())
                .hasSize(1000);
    }

    private static LibraryEntry sc(String id, String title) {
        TrackId track = TrackId.of(UUID.randomUUID());
        MemberId owner = MemberId.of(UUID.fromString("0190a000-0000-7000-8000-000000000001"));
        return new LibraryEntry(
                new LibraryTrack(LibraryTrackId.of(UUID.randomUUID()), owner, track, NOW, Map.of()),
                new SoundCloudTrack(
                        track, owner, id, "https://soundcloud.com/a/b", title, "artist", 1000, null, true, 0, NOW));
    }
}
