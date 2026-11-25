package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.playback.application.port.SoundCloudMetadata;
import org.junit.jupiter.api.Test;

class LibraryPlaybackRequestsTest {
    @Test
    void resolvedTitleUsesQueueLengthAndFallbackRulesWithoutAddingArtist() {
        SoundCloudMetadata metadata = mock(SoundCloudMetadata.class);
        LibraryPlaybackRequests library = new LibraryPlaybackRequests(
                metadata,
                mock(QueueService.class),
                mock(PlaybackActors.class),
                mock(com.jeeklee.loft.playback.application.service.StudioPlaylistService.class));
        when(metadata.lookup(any()))
                .thenReturn(new SoundCloudMetadata.TrackInfo(
                        "123", "https://soundcloud.com/a/b", "🎵".repeat(250) + " BY Artist", " Artist ", null));
        var longTitle = library.resolve("https://soundcloud.com/a/b");
        assertThat(longTitle.title().codePointCount(0, longTitle.title().length()))
                .isEqualTo(200);
        assertThat(longTitle.artist()).isEqualTo("Artist");
        when(metadata.lookup(any()))
                .thenReturn(new SoundCloudMetadata.TrackInfo("123", "https://soundcloud.com/a/b", " ", "", null));
        assertThat(library.resolve("https://soundcloud.com/a/b").title()).isEqualTo("123");
    }
}
