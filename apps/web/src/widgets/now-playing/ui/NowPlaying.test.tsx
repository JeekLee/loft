// @vitest-environment jsdom
import { StudioKind } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";
import { createStore } from "zustand/vanilla";

import {
  createCachedFetchMedia,
  createPlaybackSession,
  type PlaybackItem,
  type PlaybackState,
  PlaybackProvider,
  type PlaybackSession,
  type PlaybackStoreState,
  type PlayerStatus,
  type PlayerEvent,
  type PlaybackMedia,
} from "@/entities/playback";
import { createSoundCloudPlayer, type SCNamespace, type SCWidget } from "@/features/playback-player";
import { type Viewer, viewerQueryKey } from "@/entities/viewer";
import { createWorld, WorldProvider } from "@/entities/world";
import { mockViewers, worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { NowPlaying } from "./NowPlaying";
import { MiniPlayer } from "./MiniPlayer";

const flags = vi.hoisted(() => ({ studioManagement: true, bagLibrary: false, studioPlaylist: false }));
vi.mock("@/shared/config/features", () => ({ features: flags }));

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const server = setupServer(http.get("*/api/studios/:id", () => HttpResponse.json({ viewerIsRegular: false })));
const requests: string[] = [];
beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
  server.events.on("request:start", ({ request }) => {
    requests.push(`${request.method} ${new URL(request.url).pathname}`);
  });
});
afterEach(() => {
  flags.studioManagement = true;
  flags.studioPlaylist = false;
  cleanup();
  server.resetHandlers();
  requests.length = 0;
  vi.useRealTimers();
});
afterAll(() => server.close());

const ME = mockViewers.onboarded();
const START = 1_000_000;

const item = (over: Partial<PlaybackItem> = {}): PlaybackItem => ({
  itemId: "item-1",
  source: "SOUNDCLOUD",
  sourceRef: "dQw4w9WgXcQ",
  title: "밤의 노래",
  durationMs: 213_000,
  thumbnailUrl: null,
  addedBy: { userId: ME.id, name: "루나" },
  perform: false,
  hasCover: false,
  ...over,
});

function fakeSession(nowPlaying: PlaybackItem | null, player: PlayerStatus = "playing") {
  const store = createStore<PlaybackStoreState>()(() => ({
    preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: nowPlaying === null ? null : { item: nowPlaying, startedAtServerMs: START, delayMs: 0 },
    channelId: "studio:public-1",
    state:
      nowPlaying === null
        ? null
        : {
            channelId: "studio:public-1",
            version: 1n,
            nowPlaying: { item: nowPlaying, startedAtServerMs: START, delayMs: 0 },
            upcoming: [],
            listenerDelayMs: 500,
          },
    player,
    volume: 0.8,
    hallVolume: 0.3,
    hallMuted: false,
  }));
  return {
    store,
    mountSoundCloud: vi.fn(),
    analyser: vi.fn(() => null),
    setVolume: vi.fn((v: number) => store.setState({ volume: v })),
  } as unknown as PlaybackSession & { mountSoundCloud: ReturnType<typeof vi.fn>; setVolume: ReturnType<typeof vi.fn> };
}

function setup({
  nowPlaying = item(),
  player = "playing" as PlayerStatus,
  viewer = ME as Viewer,
  ownerUserId = "",
  clock = { now: START + 30_000 },
  queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } }),
  playback,
  hall = false,
  mini = false,
}: {
  nowPlaying?: PlaybackItem | null;
  player?: PlayerStatus;
  viewer?: Viewer;
  ownerUserId?: string;
  clock?: { now: number };
  queryClient?: QueryClient;
  playback?: PlaybackSession;
  hall?: boolean;
  mini?: boolean;
} = {}) {
  const world = createWorld({ now: () => 0 });
  world.connected(() => {});
  world.receive(
    m.studioEntered({
      studio: { studioId: "public-1", name: "공개 작업실 1", floorId: "1", slot: 1, ownerUserId, kind: ownerUserId === "" ? StudioKind.PUBLIC : StudioKind.ALLOCATED },
      seq: 1,
      selfUserId: viewer.id,
      presences: [{ userId: viewer.id, displayName: "루나", tag: "1234" }],
    }),
  );
  const session = (playback ?? fakeSession(nowPlaying, player)) as ReturnType<typeof fakeSession>;
  queryClient.setQueryData(viewerQueryKey, viewer);
  render(
    <QueryClientProvider client={queryClient}>
      <WorldProvider world={world}>
        <PlaybackProvider playback={session}>
          <NowPlaying now={() => clock.now} hall={hall} />
          {mini ? <MiniPlayer onOpen={() => {}} /> : null}
        </PlaybackProvider>
      </WorldProvider>
    </QueryClientProvider>,
  );
  return { session, clock };
}

const region = () => screen.getByRole("region", { name: t("playback.nowPlaying.region") });

describe("NowPlaying", () => {
  it("shows Loft metadata and canonical attribution without provider controls", () => {
    setup({ nowPlaying: item({ source: "SOUNDCLOUD", sourceUrl: "https://soundcloud.com/a/b" }) });
    const link = screen.getByRole("link", { name: t("playback.soundcloud.listen") });
    expect(link.getAttribute("href")).toBe("https://soundcloud.com/a/b");
    expect(link.getAttribute("rel")).toBe("noopener noreferrer");
    expect(link.getAttribute("target")).toBe("_blank");
    expect(document.querySelector("[data-soundcloud-mark]")).toBeTruthy();
    expect(document.querySelector("[data-soundcloud-engine]")?.getAttribute("aria-hidden")).toBe("true");
    expect(screen.queryByTestId("soundcloud-shield")).toBeNull();
  });
  it("shows snippet status while waiting silently", () => {
    setup({ nowPlaying: item({ source: "SOUNDCLOUD" }), player: "snippet" });
    expect(screen.getByRole("status").textContent).toBe(t("playback.soundcloud.snippet"));
  });
  it.each(["next", "idle"] as const)("keeps the actual outgoing SoundCloud container/output until listener end on %s", async (transition) => {
    vi.useFakeTimers();
    let clock = START;
    let mounted: HTMLElement | null = null;
    let src: string | null = null;
    let output = false;
    const video = { load: vi.fn((value: string) => { src = value; output = false; }),
      play: () => { output = true; }, stop: () => { src = null; output = false; },
      mount: (element: HTMLElement | null) => { mounted = element; },
      seek: vi.fn(), positionMs: () => null, setVolume: vi.fn(), onEvent: () => () => {}, dispose: vi.fn() };
    const session = createPlaybackSession({ now: () => clock, clockOffset: () => 0,
      requestPlayback: vi.fn(), fetchMedia: vi.fn(), soundcloud: video, audio: { ...video, analyser: () => null },
      unlock: { report: vi.fn(), clear: vi.fn() }, storage: null });
    session.setChannel("studio:public-1");
    const old = { item: item({ durationMs: 1000 }), startedAtServerMs: START - 1500, delayMs: 1500 };
    const current: PlaybackState = { channelId: "studio:public-1", version: 1n, nowPlaying: old,
      upcoming: [], listenerDelayMs: 1500 };
    session.receive(current);
    setup({ playback: session, clock: { now: clock } });
    const original = mounted!;
    // Server ended 500 ms ago; the listener still has 1000 ms of the short song to hear.
    const next = transition === "idle" ? null : { item: item({ itemId: "next", sourceRef: "next", title: "다음" }),
      startedAtServerMs: START + 1000, delayMs: 1500 };
    act(() => session.receive({ ...current, version: 2n, nowPlaying: next }));
    expect(mounted).toBe(original);
    expect(original.isConnected).toBe(true);
    expect(output && src === old.item.sourceRef).toBe(true);
    clock += 999;
    await act(() => vi.advanceTimersByTimeAsync(999));
    expect(original.isConnected && output).toBe(true);
    expect(video.load).toHaveBeenCalledTimes(1);
    clock += 1;
    await act(() => vi.advanceTimersByTimeAsync(1));
    expect(original.isConnected).toBe(true);
    expect(output).toBe(false);
    expect(src).toBe(transition === "idle" ? null : "next");
    session.dispose();
  });

  it("says the queue is empty when nothing plays", () => {
    setup({ nowPlaying: null });
    expect(within(region()).getByText(t("playback.nowPlaying.empty"))).toBeTruthy();
    expect(screen.queryByRole("button", { name: /건너뛰기/u })).toBeNull();
  });

  it("SoundCloud: mounts only the hidden engine and shows title, adder and m:ss / m:ss", () => {
    const { session } = setup();
    const video = document.querySelector("[data-soundcloud-engine]");
    expect(session.mountSoundCloud).toHaveBeenCalledWith(video);
    expect(within(region()).getByText("밤의 노래")).toBeTruthy();
    expect(within(region()).getByText(t("playback.nowPlaying.addedBy", { name: "루나" }))).toBeTruthy();
    expect(within(region()).getByText("0:30 / 3:33")).toBeTruthy();
    const bar = screen.getByRole("progressbar", { name: t("playback.nowPlaying.progress") });
    expect(bar.getAttribute("value")).toBe("30000");
    expect(bar.getAttribute("max")).toBe("213000");
  });

  it("releases the video container when it unmounts", () => {
    const { session } = setup();
    cleanup();
    expect(session.mountSoundCloud).toHaveBeenLastCalledWith(null);
  });

  it("advances the progress with the clock", () => {
    vi.useFakeTimers({ toFake: ["setInterval", "clearInterval"] });
    const { clock } = setup();
    clock.now += 53_000;
    act(() => vi.advanceTimersByTime(500));
    expect(within(region()).getByText("1:23 / 3:33")).toBeTruthy();
  });

  it("public studio: skip only for the adder and admins", () => {
    setup({ nowPlaying: item({ addedBy: { userId: "someone-else", name: "솔" } }) });
    expect(screen.queryByRole("button", { name: t("playback.nowPlaying.skipLabel", { title: "밤의 노래" }) })).toBeNull();
    cleanup();
    setup({ nowPlaying: item({ addedBy: { userId: "someone-else", name: "솔" } }), viewer: mockViewers.admin() });
    expect(screen.getByRole("button", { name: t("playback.nowPlaying.skipLabel", { title: "밤의 노래" }) })).toBeTruthy();
  });

  it("allocated studio: anyone inside may skip; the click posts the current item", async () => {
    let body: unknown = null;
    server.use(
      http.post("*/api/studios/public-1/playback/skip", async ({ request }) => {
        body = await request.json();
        return new HttpResponse(null, { status: 204 });
      }),
    );
    setup({ nowPlaying: item({ addedBy: { userId: "someone-else", name: "솔" } }), ownerUserId: "owner-1" });
    fireEvent.click(screen.getByRole("button", { name: t("playback.nowPlaying.skipLabel", { title: "밤의 노래" }) }));
    await waitFor(() => expect(body).toEqual({ itemId: "item-1" }));
  });

  it("shows a refused skip inline", async () => {
    server.use(
      http.post("*/api/studios/public-1/playback/skip", () =>
        HttpResponse.json({ code: "COM-429", message: "x", timestamp: "" }, { status: 429 }),
      ),
    );
    setup();
    fireEvent.click(screen.getByRole("button", { name: t("playback.nowPlaying.skipLabel", { title: "밤의 노래" }) }));
    expect((await screen.findByRole("alert")).textContent).toBe(t("playback.error.tooMany"));
  });

  it("the volume slider starts at the stored 80 % and sets the session's volume", () => {
    const { session } = setup();
    const slider = screen.getByRole("slider", { name: t("playback.nowPlaying.volume") }) as HTMLInputElement;
    expect(slider.value).toBe("80");
    fireEvent.change(slider, { target: { value: "50" } });
    expect(session.setVolume).toHaveBeenCalledWith(0.5);
  });

  it("an unplayable song says so", () => {
    setup({ player: "unplayable" });
    const status = within(region()).getByText(t("playback.nowPlaying.unplayable"));
    expect(status).toBeTruthy();
    expect(status.className).not.toContain("absolute");
  });

  it.each([false, true])("mp3 cover and visualizer are shown (hall=%s)", async (hall) => {
    vi.useFakeTimers({ toFake: ["setInterval", "clearInterval"] });
    server.use(
      http.get("*/api/playback/items/item-1/media", () =>
        HttpResponse.json({
          encoderDelaySamples: null,
          encoderPaddingSamples: null,
          audioUrl: "/a.mp3",
          coverUrl: "/cover.jpg",
          expiresAt: "2026-11-05T01:00:00Z",
        }),
      ),
    );
    setup({ hall, nowPlaying: item({ source: "UPLOAD", sourceRef: "up-1", hasCover: true }) });
    const cover = await screen.findByRole("img", { name: t("playback.nowPlaying.cover", { title: "밤의 노래" }) });
    expect(cover.getAttribute("src")).toBe("/cover.jpg");
    expect(screen.getByTestId("visualizer")).toBeTruthy();
    expect(screen.queryByRole("region", { name: /SoundCloud/u })).toBeNull();
  });

  it("mp3 without cover: the LP art and a decorative visualizer (no analyser), no media request", () => {
    setup({ nowPlaying: item({ source: "UPLOAD", hasCover: false }) });
    expect(screen.getByTestId("lp-art")).toBeTruthy();
    expect(screen.getByTestId("visualizer").getAttribute("data-mode")).toBe("decorative");
    expect(requests).toEqual([]);
  });

  it("reads cover from the media the engine already fetched: one GET …/media per item (review M4)", async () => {
    server.use(
      http.get("*/api/playback/items/item-1/media", () =>
        HttpResponse.json({
          encoderDelaySamples: null,
          encoderPaddingSamples: null,
          audioUrl: "/a.mp3",
          coverUrl: "/cover.jpg",
          expiresAt: new Date(START + 3_600_000).toISOString(),
        }),
      ),
    );
    const clock = { now: START + 30_000 };
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    // The engine (createPlaybackSession's fetchMedia) asks first, as soon as the state arrives.
    await createCachedFetchMedia(queryClient, () => clock.now)("item-1");
    setup({ nowPlaying: item({ source: "UPLOAD", hasCover: true }), clock, queryClient });
    expect(screen.getByRole("img", { name: t("playback.nowPlaying.cover", { title: "밤의 노래" }) })).toBeTruthy();
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(requests).toEqual(["GET /api/playback/items/item-1/media"]);
  });
});

it("keeps the SoundCloud mount across consecutive items", () => {
  const { session } = setup();
  const original = document.querySelector("[data-soundcloud-engine]");
  session.mountSoundCloud.mockClear();
  act(() => session.store.setState({ presentedNowPlaying: { item: item({ itemId: "next", title: "다음 곡" }), startedAtServerMs: START + 1000, delayMs: 0 } }));
  expect(document.querySelector("[data-soundcloud-engine]")).toBe(original);
  expect(session.mountSoundCloud).not.toHaveBeenCalled();
});

it("restricted policy hides skip for another member's song until regular metadata allows it", async () => {
  server.use(http.get("*/api/studios/public-1", () => HttpResponse.json({ viewerIsRegular: true })));
  const session = fakeSession(item({ addedBy: { userId: "other", name: "솔" } }));
  session.store.setState((s) => ({ state: { ...s.state!, queuePolicy: "OWNER_AND_REGULARS" } }));
  setup({ playback: session, ownerUserId: "owner" });
  const label = t("playback.nowPlaying.skipLabel", { title: "밤의 노래" });
  expect(screen.queryByRole("button", { name: label })).toBeNull();
  await waitFor(() => expect(screen.queryByRole("button", { name: label })).toBeTruthy());
});

it("restricted policy still shows skip for my own song", () => {
  const session = fakeSession(item());
  session.store.setState((s) => ({ state: { ...s.state!, queuePolicy: "OWNER_AND_REGULARS" } }));
  setup({ playback: session, ownerUserId: "owner" });
  expect(screen.queryByRole("button", { name: t("playback.nowPlaying.skipLabel", { title: "밤의 노래" }) })).toBeTruthy();
});

it("supplements missing artwork and artist from widget metadata while retaining the canonical Loft title", () => {
  const { session } = setup({ nowPlaying: item({ title: "Track", thumbnailUrl: null, sourceUrl: null }) });
  act(() => session.store.setState({ soundCloudMetadata: { title: "Provider title", user: { username: "Provider artist" },
    artwork_url: "https://i1.sndcdn.com/widget-art.jpg", permalink_url: "https://soundcloud.com/artist/track" } }));
  expect(screen.getByText("Track")).toBeTruthy(); expect(screen.getByText("Provider artist")).toBeTruthy();
  expect(document.querySelector("[data-soundcloud-card] img")?.getAttribute("src")).toBe("https://i1.sndcdn.com/widget-art.jpg");
  expect(screen.getByRole("link", { name: t("playback.soundcloud.listen") }).getAttribute("href")).toBe("https://soundcloud.com/artist/track");
});

it("flag off preserves legacy skip for restricted studios without a regular lookup", async () => {
  flags.studioManagement = false;
  const session = fakeSession(item({ addedBy: { userId: "other", name: "솔" } }));
  session.store.setState((s) => ({ state: { ...s.state!, queuePolicy: "OWNER_AND_REGULARS" } }));
  setup({ playback: session, ownerUserId: "owner" });
  expect(screen.queryByRole("button", { name: t("playback.nowPlaying.skipLabel", { title: "밤의 노래" }) })).toBeTruthy();
  await act(async () => {});
  expect(requests.filter(r => r === "GET /api/studios/public-1")).toHaveLength(0);
});

it.each(["delayed", "failed", "replacement", "channel exit", "disposal"] as const)(
  "final review: retains real hidden SC through pending upload media (%s)", async (transition) => {
    vi.useFakeTimers();
    const callbacks = new Map<string, (data?: { currentPosition: number }) => void>();
    let audible = false;
    const widget: SCWidget = {
      bind: (event, callback) => { callbacks.set(event, callback); },
      unbind: event => { callbacks.delete(event); },
      play: () => { audible = true; callbacks.get("PLAY")?.(); },
      pause: () => { audible = false; },
      seekTo() {}, setVolume() {}, getPosition() {}, getDuration() {}, load() {},
      getCurrentSound: callback => callback({ duration: 213000, full_duration: 213000 }),
    };
    const Widget: SCNamespace["Widget"] = Object.assign(() => widget, { Events: {
      READY: "READY", PLAY: "PLAY", PAUSE: "PAUSE", SEEK: "SEEK", FINISH: "FINISH", ERROR: "ERROR", PLAY_PROGRESS: "PLAY_PROGRESS",
    } });
    const sc = createSoundCloudPlayer({ now: () => START + 30000, loadApi: async () => ({ Widget }) });
    const audioListeners = new Set<(event: PlayerEvent) => void>();
    const audio = {
      load: vi.fn(), play: vi.fn(), stop() {}, seek() {}, setVolume() {}, positionMs: () => null, analyser: () => null,
      onEvent: (listener: (event: PlayerEvent) => void) => { audioListeners.add(listener); return () => { audioListeners.delete(listener); }; },
      dispose() {}, keepAlive: vi.fn(),
    };
    let resolveMedia!: (media: PlaybackMedia) => void;
    let rejectMedia!: (error: Error) => void;
    const media = new Promise<PlaybackMedia>((resolve, reject) => { resolveMedia = resolve; rejectMedia = reject; });
    const session = createPlaybackSession({ now: () => START + 30000, clockOffset: () => 0, requestPlayback() {},
      fetchMedia: () => media, soundcloud: sc, audio, storage: null, unlock: { clear() {}, report() {} } });
    session.setChannel("studio:public-1");
    const state: PlaybackState = { channelId: "studio:public-1", version: 1n,
      nowPlaying: { item: item({ sourceRef: "123" }), startedAtServerMs: START, delayMs: 0 }, upcoming: [], listenerDelayMs: 0 };
    session.receive(state);
    setup({ playback: session });
    try {
      await act(async () => { await Promise.resolve(); });
      act(() => callbacks.get("READY")?.());
      expect(audible).toBe(true);
      expect(session.store.getState().player).toBe("playing");
      const host = document.querySelector("[data-soundcloud-engine]")!;
      const frame = host.querySelector("iframe")!;
      expect(frame.getAttribute("aria-hidden")).toBe("true");
      expect(frame.hasAttribute("inert")).toBe(true);
      expect(frame.tabIndex).toBe(-1);
      expect(frame.style.pointerEvents).toBe("none");
      expect(frame.style.opacity).toBe("0");
      expect(frame.style.width).toBe("320px");
      expect(frame.style.height).toBe("166px");
      act(() => session.receive({ ...state, version: 2n, nowPlaying: {
        item: item({ itemId: "upload", source: "UPLOAD", sourceRef: "upload", hasCover: false }),
        startedAtServerMs: START + 30000, delayMs: 0,
      } }));
      expect(session.store.getState().player).toBe("loading");
      expect(audible, "outgoing SC must remain audible while upload URL is pending").toBe(true);
      expect(document.querySelectorAll("[data-soundcloud-engine] iframe")).toHaveLength(1);
      expect(document.querySelector("[data-soundcloud-engine]")).toBe(host);
      expect(frame.isConnected).toBe(true);
      expect(audio.keepAlive).toHaveBeenLastCalledWith(false);
      if (transition === "channel exit" || transition === "disposal") {
        act(() => transition === "channel exit" ? session.setChannel(null) : session.dispose());
        expect(audible).toBe(false);
        expect(frame.isConnected).toBe(false);
        expect(callbacks.has("FINISH")).toBe(false);
        if (transition === "channel exit") expect(host.isConnected).toBe(false);
      } else if (transition === "failed") {
        await act(async () => rejectMedia(new Error("network failed")));
        expect(session.store.getState().player).toBe("unplayable");
        expect(audible).toBe(true);
        expect(audio.keepAlive).toHaveBeenLastCalledWith(false);
        act(() => callbacks.get("FINISH")?.());
        expect(audible).toBe(false);
        expect(audio.keepAlive).toHaveBeenLastCalledWith(true);
      } else {
        if (transition === "delayed") {
          await act(() => vi.advanceTimersByTimeAsync(5000));
          expect(audible).toBe(true);
          expect(frame.isConnected).toBe(true);
          expect(audio.load).not.toHaveBeenCalled();
        }
        await act(async () => resolveMedia({ audioUrl: "/upload.mp3", coverUrl: null,
          expiresAt: START + 3600000, encoderDelaySamples: null, encoderPaddingSamples: null }));
        expect(audio.load).toHaveBeenCalledWith("/upload.mp3", 0, true);
        expect(audible, "loading/asking native play is not yet audible output").toBe(true);
        act(() => audioListeners.forEach(listener => listener("playing")));
        expect(audible).toBe(false);
        expect(session.store.getState().player).toBe("playing");
        expect(audio.keepAlive).toHaveBeenLastCalledWith(false);
        expect(frame.isConnected).toBe(true);
      }
    } finally {
      act(() => session.dispose());
    }
  },
);

it("bag library flag off preserves the original now-playing layout without a save header", () => {
  setup({ nowPlaying: item() });
  expect(screen.queryByRole("button", { name: t("librarySave.label") })).toBeNull();
  expect(region().querySelector(".justify-end")).toBeNull();
});


it.each([
  ["owner", ME.id, "USER", true],
  ["guest", "someone", "USER", false],
  ["allocated admin", "someone", "ADMIN", false],
  ["public admin", "", "ADMIN", true],
  ["public adder", "", "USER", false],
] as const)("playlist skip: %s", (_, ownerUserId, role, expected) => {
  flags.studioPlaylist = true;
  const playback = fakeSession(item());
  const state = playback.store.getState();
  playback.store.setState({ state: { ...state.state!, nowPlaying: { ...state.state!.nowPlaying!, fromPlaylist: true }, playlistSize: 2, playlistIndex: 1 }, presentedNowPlaying: { ...state.presentedNowPlaying!, fromPlaylist: true } });
  setup({ playback, ownerUserId, viewer: { ...ME, role } });
  expect(!!screen.queryByRole("button", { name: t("playback.nowPlaying.skipLabel", { title: item().title }) })).toBe(expected);
  cleanup();
  flags.studioPlaylist = false;
});

it("playlist flag off keeps the original skip rule and hides the lane", () => {
  flags.studioPlaylist = false;
  const playback = fakeSession(item());
  const state = playback.store.getState();
  playback.store.setState({ state: { ...state.state!, nowPlaying: { ...state.state!.nowPlaying!, fromPlaylist: true }, playlistSize: 2, playlistIndex: 1 }, presentedNowPlaying: { ...state.presentedNowPlaying!, fromPlaylist: true } });
  setup({ playback });
  expect(screen.queryByText("기본 재생목록")).toBeNull();
  expect(screen.getByRole("button", { name: t("playback.nowPlaying.skipLabel", { title: item().title }) })).toBeTruthy();
});


it.each(["P→Q", "Q→P", "P→P"] as const)("desktop and mini lane follow the presented occurrence during %s", async transition => {
  flags.studioPlaylist = true;
  vi.useFakeTimers();
  let now = START;
  const clock = { now };
  const playback = createPlaybackSession({
    now: () => now, clockOffset: () => 0, storage: null, requestPlayback() {},
    fetchMedia: async () => ({ audioUrl: "/song.mp3", coverUrl: null, encoderDelaySamples: null, encoderPaddingSamples: null, expiresAt: START + 600000 }),
    audio: { analyser: () => null, load() {}, play() {}, seek() {}, stop() {}, positionMs: () => null, setVolume() {}, onEvent: () => () => {}, dispose() {} },
    unlock: { report() {}, clear() {} },
  });
  const initialPlaylist = transition !== "Q→P";
  const incomingPlaylist = transition !== "P→Q";
  const first = { item: item({ itemId: "first", title: "First", source: "UPLOAD", durationMs: 10000 }), startedAtServerMs: START, delayMs: 1000, fromPlaylist: initialPlaylist };
  // P→P deliberately reuses the item id: the start time identifies the new occurrence.
  const next = { item: item({ itemId: transition === "P→P" ? "first" : "next", title: "Incoming", source: "UPLOAD", durationMs: 10000 }), startedAtServerMs: START + 10000, delayMs: 1000, fromPlaylist: incomingPlaylist };
  const initial: PlaybackState = { channelId: "studio:public-1", version: 1n, nowPlaying: first, upcoming: [], listenerDelayMs: 1000, playlistSize: 6, playlistIndex: initialPlaylist ? 2 : 0, playlistNext: [next.item] };
  playback.setChannel(initial.channelId);
  playback.receive(initial);
  setup({ playback, clock, mini: true });
  const views = () => [region(), document.querySelector("[data-mini-player]") as HTMLElement];
  const assertLane = (playlist: boolean, index: string, title: string) => {
    for (const view of views()) {
      expect(within(view).getByText(title, { exact: true })).toBeTruthy();
      const lane = view.querySelector("[data-playlist-lane]")!;
      expect(lane.textContent).toContain(playlist ? "기본 재생목록" : "큐");
      if (playlist) expect(lane.textContent).toContain(index);
      else expect(lane.textContent).not.toContain(" / ");
    }
  };
  assertLane(initialPlaylist, "2 / 6", "First");
  // A same-occurrence playlist edit must update the snapshot before the handoff.
  act(() => playback.receive({ ...initial, version: 2n, upcoming: incomingPlaylist ? [] : [next.item], playlistSize: 7, playlistIndex: initialPlaylist ? 3 : 0 }));
  assertLane(initialPlaylist, "3 / 7", "First");
  if (transition === "P→Q") for (const view of views()) expect(view.querySelector("[data-playlist-lane]")?.textContent).toContain("다음: 큐 곡 Incoming");
  await act(async () => { now += 10000; clock.now = now; await vi.advanceTimersByTimeAsync(10000); });
  act(() => playback.receive({ ...initial, version: 3n, nowPlaying: next, upcoming: [], playlistSize: 8, playlistIndex: incomingPlaylist ? 5 : 0, playlistNext: [item({ itemId: "following", title: "Following" })] }));
  assertLane(initialPlaylist, "3 / 7", "First");
  for (const view of views()) expect(view.querySelector("[data-playlist-lane]")?.textContent).toContain(transition === "P→Q" ? "다음: 큐 곡 Incoming" : transition === "Q→P" ? "다음: 기본 재생목록 Incoming" : "3 / 7");
  await act(async () => { now += 999; clock.now = now; await vi.advanceTimersByTimeAsync(999); });
  assertLane(initialPlaylist, "3 / 7", "First");
  // A closed/reopened panel must still use the session-owned outgoing snapshot.
  cleanup();
  setup({ playback, clock, mini: true });
  assertLane(initialPlaylist, "3 / 7", "First");
  await act(async () => { now += 1; clock.now = now; await vi.advanceTimersByTimeAsync(1); });
  assertLane(incomingPlaylist, "5 / 8", "Incoming");
  if (!incomingPlaylist) for (const view of views()) expect(view.querySelector("[data-playlist-lane]")?.textContent).toContain("다음: 기본 재생목록 Following");
  playback.dispose();
});
