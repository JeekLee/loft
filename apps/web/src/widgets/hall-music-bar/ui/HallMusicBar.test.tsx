// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { createStore, type StoreApi } from "zustand/vanilla";

import { type PlaybackItem, PlaybackProvider, type PlaybackSession, type PlaybackStoreState } from "@/entities/playback";
import { t } from "@/shared/lib/i18n";

import { HallMusicBar } from "./HallMusicBar";

afterEach(cleanup);

const song = (title: string): PlaybackItem => ({
  itemId: "h1",
  source: "UPLOAD",
  sourceRef: "u1",
  title,
  durationMs: 200_000,
  thumbnailUrl: null,
  addedBy: { userId: "admin", name: "관리자" },
  perform: false,
  lyrics: "NONE",
  hasCover: false,
});

function setup(over: Partial<PlaybackStoreState> = {}) {
  const store: StoreApi<PlaybackStoreState> = createStore<PlaybackStoreState>()(() => ({
    preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: null,
    channelId: "hall",
    state: {
      channelId: "hall",
      version: 1n,
      nowPlaying: { item: song("홀의 노래"), startedAtServerMs: 0, delayMs: 500 },
      upcoming: [],
      listenerDelayMs: 500,
    },
    player: "playing",
    volume: 0.8,
    hallVolume: 0.3,
    hallMuted: false,
    ...over,
  }));
  const session = {
    store,
    mountSoundCloud: vi.fn(),
    setHallMuted: vi.fn((muted: boolean) => store.setState({ hallMuted: muted })),
    setHallVolume: vi.fn((value: number) => store.setState({ hallVolume: value })),
  };
  render(
    <PlaybackProvider playback={session as unknown as PlaybackSession}>
      <HallMusicBar />
    </PlaybackProvider>,
  );
  return { session, store };
}

describe("HallMusicBar (1층 음악)", () => {
  it("on floor 1 outside rooms: ♪ 1층 음악 · <title>, mute and the volume (default 30 %)", () => {
    setup();
    const bar = screen.getByRole("region", { name: t("playback.hall.region") });
    expect(bar.textContent).toContain(t("playback.hall.label", { title: "홀의 노래" }));
    expect((screen.getByRole("slider", { name: t("playback.hall.volume") }) as HTMLInputElement).value).toBe("30");
    expect(screen.getByRole("button", { name: t("playback.hall.mute") }).getAttribute("aria-pressed")).toBe("false");
  });

  it("mutes and unmutes through the session (kept in this browser by P7)", () => {
    const { session } = setup();
    fireEvent.click(screen.getByRole("button", { name: t("playback.hall.mute") }));
    expect(session.setHallMuted).toHaveBeenCalledWith(true);
    const unmute = screen.getByRole("button", { name: t("playback.hall.unmute") });
    expect(unmute.getAttribute("aria-pressed")).toBe("true");
    fireEvent.click(unmute);
    expect(session.setHallMuted).toHaveBeenLastCalledWith(false);
  });

  it("sets the hall volume", () => {
    const { session } = setup();
    fireEvent.change(screen.getByRole("slider", { name: t("playback.hall.volume") }), { target: { value: "55" } });
    expect(session.setHallVolume).toHaveBeenCalledWith(0.55);
  });

  it("is not there in a studio, on other floors, or when nothing plays", () => {
    setup({ channelId: "studio:public-1" });
    expect(screen.queryByRole("region", { name: t("playback.hall.region") })).toBeNull();
    cleanup();
    setup({ channelId: null, state: null });
    expect(screen.queryByRole("region", { name: t("playback.hall.region") })).toBeNull();
    cleanup();
    setup({ state: { channelId: "hall", version: 2n, nowPlaying: null, upcoming: [], listenerDelayMs: 500 } });
    expect(screen.queryByRole("region", { name: t("playback.hall.region") })).toBeNull();
  });

  it("touch targets are at least 40 px", () => {
    setup();
    expect(screen.getByRole("button", { name: t("playback.hall.mute") }).className).toMatch(/\bmin-h-10\b/u);
    expect(screen.getByRole("button", { name: t("playback.hall.mute") }).className).toMatch(/\bmin-w-10\b/u);
  });
});

it("renders SoundCloud Loft art, artist, progress and canonical attribution when used standalone", () => {
  const item = { ...song("Artist - Track"), source: "SOUNDCLOUD" as const, sourceRef: "293", thumbnailUrl: "https://i1.sndcdn.com/art.jpg", sourceUrl: "https://soundcloud.com/artist/track" };
  setup({ state: { channelId: "hall", version: 1n, upcoming: [], listenerDelayMs: 0, nowPlaying: { item, startedAtServerMs: Date.now() - 1000, delayMs: 0 } } });
  expect(screen.getByText("Artist")).toBeTruthy(); expect(screen.getByText("Track")).toBeTruthy();
  expect(screen.getByRole("link", { name: t("playback.soundcloud.listen") }).getAttribute("href")).toBe(item.sourceUrl);
  expect(document.querySelector("img")?.getAttribute("src")).toBe(item.thumbnailUrl);
  expect(screen.getByRole("progressbar")).toBeTruthy();
});
