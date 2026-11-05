package com.jeeklee.loft.playback.infrastructure.soundcloud;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.model.SoundCloudUrl;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Run manually: ./gradlew :playback:playback-infra:externalTest */
@Tag("external")
class SoundCloudExternalTest {
    @ParameterizedTest
    @CsvSource({
        "579996300,small-kidd/whatisma-happiness-prod-by-add-blessed,WHATISMA HAPPINESS (Prod. by Add Blessed) by Small Kidd,Small Kidd,artworks-000493580145-nmnk06-t500x500.jpg",
        "465026904,legitgoons-1/bassagong-x-blnk-slotmachine-prodblnk,Bassagong X BLNK - SlotMachine (prod.BLNK) by Legitgoons,Legitgoons,artworks-000366573840-2qmodh-t500x500.jpg"
    })
    void realPublicTracks(String id, String path, String title, String author, String thumbnail) {
        var client = new OEmbedSoundCloudMetadata(
                new SoundCloudHttp(Duration.ofSeconds(3)),
                URI.create("https://soundcloud.com/oembed"),
                URI.create("https://on.soundcloud.com"));
        var info = client.lookup(SoundCloudUrl.parse("https://soundcloud.com/" + path));
        assertThat(info.id()).isEqualTo(id);
        assertThat(info.title()).isEqualTo(title);
        assertThat(info.author()).isEqualTo(author);
        assertThat(info.thumbnailUrl()).isEqualTo("https://i1.sndcdn.com/" + thumbnail);
        System.out.println("SoundCloud external PASS: id=" + id + ", title/author/thumbnail verified");
    }
}
