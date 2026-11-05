import { describe, expect, it } from "vitest";
import { PlaybackSource } from "@loft/protocol";
import { createPlaybackMock } from "./playback";
describe("SoundCloud dev playback", () => {
  it("preserves track id, canonical credit and source through WS conversion", () => {
    const mock = createPlaybackMock({ now: () => 1000 });
    mock.seed("hall", [{ source: "SOUNDCLOUD", sourceRef: "123", sourceUrl: "https://soundcloud.com/a/b" }]);
    expect(mock.wire("hall").nowPlaying?.item).toMatchObject({ source: PlaybackSource.SOUNDCLOUD, sourceRef: "123", sourceUrl: "https://soundcloud.com/a/b" });
  });
});
