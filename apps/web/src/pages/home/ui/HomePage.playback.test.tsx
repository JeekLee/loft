// @vitest-environment jsdom
import { StudioKind } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import { friendsQueryKey } from "@/entities/friend";
import { blocksQueryKey } from "@/entities/block";
import {
  type PlaybackItem,
  PlaybackProvider,
  type PlaybackSession,
  type PlaybackStoreState,
} from "@/entities/playback";
import { myStudioQueryKey } from "@/entities/studio";
import { setViewer } from "@/entities/viewer";
import { createWorld, WorldProvider } from "@/entities/world";
import { mockFriendsSnapshot, mockViewers, worldMessages } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { HomePage } from "./HomePage";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
vi.mock("@/features/playback-player", () => ({ loadSoundCloudApi: () => new Promise(() => {}) }));
// One flags object the tests flip: HomePage reads `features.playback` when it renders.
const flags = vi.hoisted(() => ({ studios: true, voice: true, playback: true, friends: false, perform: false }));
vi.mock("@/shared/config/features", () => ({ features: flags }));

beforeEach(() => {
  flags.playback = true;
  flags.friends = false;
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

const scTrack: PlaybackItem = {
  itemId: "yt-1",
  source: "SOUNDCLOUD",
  sourceRef: "dQw4w9WgXcQ",
  title: "영상 곡",
  durationMs: 213_000,
  thumbnailUrl: null,
  addedBy: { userId: "other", name: "솔" },
  perform: false,
  hasCover: false,
};

/** A playback session double: the store (a SoundCloud song in public studio 1) and the video port. */
function fakePlayback() {
  const store = createStore<PlaybackStoreState>()(() => ({
    preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: { item: scTrack, startedAtServerMs: 0, delayMs: 0 },
    channelId: "studio:public-1",
    state: {
      channelId: "studio:public-1",
      version: 1n,
      nowPlaying: { item: scTrack, startedAtServerMs: 0, delayMs: 0 },
      upcoming: [],
      listenerDelayMs: 500,
    },
    player: "loading",
    volume: 0.8,
    hallVolume: 0.3,
    hallMuted: false,
  }));
  const mountSoundCloud = vi.fn();
  return { session: { store, mountSoundCloud, analyser: () => null } as unknown as PlaybackSession, mountSoundCloud };
}

/** A session on floor 1 outside the rooms with a hall song playing. */
function hallPlayback() {
  const store = createStore<PlaybackStoreState>()(() => ({
    preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: { item: { ...scTrack, itemId: "h1", source: "UPLOAD", title: "홀 곡" }, startedAtServerMs: 0, delayMs: 500 },
    channelId: "hall",
    state: {
      channelId: "hall",
      version: 1n,
      nowPlaying: { item: { ...scTrack, itemId: "h1", source: "UPLOAD", title: "홀 곡" }, startedAtServerMs: 0, delayMs: 500 },
      upcoming: [],
      listenerDelayMs: 500,
    },
    player: "playing",
    volume: 0.8,
    hallVolume: 0.3,
    hallMuted: false,
  }));
  return { store, mountSoundCloud: vi.fn(), analyser: () => null, setHallMuted: vi.fn(), setHallVolume: vi.fn() } as unknown as PlaybackSession;
}

/** Below 900px (the drawer layout) or wide. */
function stubViewport(wide: boolean) {
  vi.stubGlobal("matchMedia", () => ({ matches: wide, addEventListener: () => {}, removeEventListener: () => {} }));
}

function renderHome({ playback = null, floorId = "1" }: { playback?: PlaybackSession | null; floorId?: string } = {}) {
  const me = mockViewers.onboarded({ name: "루나", tag: "0427" });
  const queryClient = new QueryClient({ defaultOptions: { queries: { staleTime: Infinity } } });
  setViewer(queryClient, me);
  queryClient.setQueryData(friendsQueryKey, mockFriendsSnapshot());
  queryClient.setQueryData(myStudioQueryKey, { studio: null, application: null, notices: [] });
  queryClient.setQueryData(blocksQueryKey, []);
  const router = createMemoryRouter([{ path: "/", element: <HomePage /> }], { initialEntries: ["/"] });
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(
    worldMessages.snapshot({ floorId, seq: 1, selfUserId: me.id, presences: [{ userId: me.id, displayName: "루나", tag: "0427" }] }),
  );
  render(
    <QueryClientProvider client={queryClient}>
      <WorldProvider world={world}>
        <PlaybackProvider playback={playback}>
          <RouterProvider router={router} />
        </PlaybackProvider>
      </WorldProvider>
    </QueryClientProvider>,
  );
  const enterStudio = () =>
    act(() =>
      world.receive(
        worldMessages.studioEntered({
          studio: { studioId: "public-1", name: "공개 작업실 1", floorId: "1", slot: 1, kind: StudioKind.PUBLIC },
          seq: 1,
          selfUserId: me.id,
          presences: [{ userId: me.id, displayName: "루나", tag: "0427" }],
        }),
      ),
    );
  return { enterStudio };
}

const panel = () => screen.getByRole("complementary", { name: t("shell.panelRegion") });

describe("HomePage right panel with playback on (M5 P8)", () => {
  it("outside a studio: only the 사람 tab, no now playing", () => {
    renderHome();
    expect(screen.getAllByRole("tab").map((tab) => tab.textContent)).toEqual([
      `${t("world.people.tab")}${t("world.people.count", { count: 1 })}`,
    ]);
    expect(screen.queryByRole("region", { name: t("playback.nowPlaying.region") })).toBeNull();
  });

  it("floor 1 outside a studio: the ♪ 1층 음악 strip on top of the panel, above the 사람 tab (P9)", () => {
    renderHome({ playback: hallPlayback() });
    const strip = screen.getByRole("region", { name: t("playback.hall.region") });
    expect(panel().contains(strip)).toBe(true);
    expect(screen.getByRole("progressbar")).toBeTruthy();
    expect(strip.textContent).toContain(t("playback.hall.label", { title: "홀 곡" }));
    const tab = screen.getByRole("tab");
    expect(strip.compareDocumentPosition(tab) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it("keeps the hidden hall engine mounted while the Loft card follows panel disclosure", () => {
    stubViewport(false);
    const { session, mountSoundCloud } = fakePlayback();
    session.store.setState({ channelId: "hall" });
    renderHome({ playback: session });
    fireEvent.click(screen.getByRole("button", { name: t("shell.panelOpen") }));
    const video = document.querySelector("[data-soundcloud-engine]")!;
    expect(video.getAttribute("aria-hidden")).toBe("true");
    expect(mountSoundCloud).toHaveBeenCalledWith(video);
    expect(video.closest("aside")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: t("shell.panelClose") }));
    expect(video.closest("aside")).toBeNull();
    expect(video.isConnected).toBe(true);
    expect(screen.getByRole("progressbar", { hidden: true })).toBeTruthy();
    expect(screen.queryByRole("button", { name: t("playback.nowPlaying.skip") })).toBeNull();
  });

  it("hides the hall now-playing area on upper floors", () => {
    const { session, mountSoundCloud } = fakePlayback();
    session.store.setState({ channelId: null, state: null, presentedNowPlaying: null });
    renderHome({ playback: session });
    expect(screen.queryByRole("region", { name: t("playback.nowPlaying.region") })).toBeNull();
    expect(mountSoundCloud).not.toHaveBeenCalled();
  });

  it("inside a studio: now playing on top and the 큐 / 사람 tabs", () => {
    const { session } = fakePlayback();
    const { enterStudio } = renderHome({ playback: session });
    enterStudio();
    expect(panel().querySelector("section")?.getAttribute("aria-label")).toBe(t("playback.nowPlaying.region"));
    expect(screen.getAllByRole("tab").map((tab) => tab.getAttribute("aria-selected"))).toEqual(["true", "false"]);
    expect(screen.getByRole("button", { name: t("playback.queue.add") })).toBeTruthy();
  });

  it("below 900px a studio SoundCloud song gets its player with the drawer closed, and keeps it across open and close (R30)", () => {
    stubViewport(false);
    const { session, mountSoundCloud } = fakePlayback();
    const { enterStudio } = renderHome({ playback: session });
    enterStudio();
    const toggle = screen.getByRole("button", { name: t("shell.panelOpen") });
    expect(toggle.getAttribute("aria-expanded")).toBe("false");
    expect(mountSoundCloud).toHaveBeenCalledTimes(1);
    const container = mountSoundCloud.mock.calls[0]![0] as HTMLElement;
    expect(container.isConnected).toBe(true);
    expect(container.closest("aside")).toBeNull();

    fireEvent.click(toggle);
    fireEvent.click(screen.getByRole("button", { name: t("shell.panelClose") }));
    expect(mountSoundCloud).toHaveBeenCalledTimes(1);
    expect(mountSoundCloud).not.toHaveBeenCalledWith(null);
    expect(container.isConnected).toBe(true);
  });
});

describe("HomePage right panel with playback off (the production build, ruling R16)", () => {
  it("inside a studio: the M4 panel (one 사람 tab with the room's people), no now playing, no queue", () => {
    flags.playback = false;
    const { enterStudio } = renderHome();
    enterStudio();
    const tabs = screen.getAllByRole("tab");
    expect(tabs).toHaveLength(1);
    expect(tabs[0]?.textContent).toContain(t("world.people.tab"));
    expect(screen.getByRole("list", { name: t("world.people.listLabelStudio") })).toBeTruthy();
    expect(screen.queryByRole("region", { name: t("playback.nowPlaying.region") })).toBeNull();
    expect(screen.queryByRole("button", { name: t("playback.queue.add") })).toBeNull();
    expect(panel().textContent).not.toContain(t("playback.queue.tab"));
  });

  it("floor 1 outside a studio: no hall strip", () => {
    flags.playback = false;
    renderHome({ playback: hallPlayback() });
    expect(screen.queryByRole("region", { name: t("playback.hall.region") })).toBeNull();
  });
});

it.each(["1", "2"])("friends enabled outside studios on floor %s adds people and friends tabs with badge", (floorId) => {
  flags.friends = true;
  renderHome({ floorId });
  expect(screen.getAllByRole("tab")).toHaveLength(2);
  expect(screen.getByRole("tab", { name: /친구/u })).toBeTruthy();
  expect(screen.getByLabelText("받은 친구 신청 2개")).toBeTruthy();
});
it("friends remain available when playback is disabled, including inside a studio", () => {
  flags.friends = true; flags.playback = false;
  const { enterStudio } = renderHome(); enterStudio();
  expect(screen.getAllByRole("tab")).toHaveLength(2);
  expect(screen.getByRole("tab", { name: /친구/u })).toBeTruthy();
  expect(screen.queryByRole("tab", { name: /큐/u })).toBeNull();
});
