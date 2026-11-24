package com.jeeklee.loft.playback.infrastructure.external.soundcloud;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.playback.domain.model.channel.SoundCloudUrl;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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

    @Test
    void realShortLinkResolution() {
        var client = new OEmbedSoundCloudMetadata(
                new SoundCloudHttp(Duration.ofSeconds(3)),
                URI.create("https://soundcloud.com/oembed"),
                URI.create("https://on.soundcloud.com"));
        var track = client.lookup(SoundCloudUrl.fromShareText("https://on.soundcloud.com/HJ5Z94RannNVZZIsOk"));
        assertThat(track.permalink()).startsWith("https://soundcloud.com/");
        assertThat(track.title()).isNotBlank();
        System.out.println("SoundCloud resolve external PASS: url=" + track.permalink() + ", title=" + track.title());
    }

    @Test
    void realKoreanShareTextShortLink() {
        var client = new OEmbedSoundCloudMetadata(
                new SoundCloudHttp(Duration.ofSeconds(3)),
                URI.create("https://soundcloud.com/oembed"),
                URI.create("https://on.soundcloud.com"));
        var info = client.lookup(SoundCloudUrl.fromShareText("Listen to GongGongGoo009 - 산책 by 최강성윤 on #SoundCloud\n"
                + "https://on.soundcloud.com/HJ5Z94RannNVZZIsOk"));
        assertThat(info.id()).matches("[0-9]+");
        assertThat(info.permalink()).startsWith("https://soundcloud.com/");
        assertThat(info.title()).contains("산책");
        System.out.println("SoundCloud share external PASS: id=" + info.id() + ", permalink=" + info.permalink()
                + ", title=" + info.title());
    }
}
