import { StudioKind } from "@loft/protocol";
import { createRoot } from "react-dom/client";
import { FixtureReady } from "./fixture-ready";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { createStore } from "zustand/vanilla";
import { studioPlaylistFixtureMocks, startStudioPlaylistFixtureWorker } from "./dev-mocks";
const { createStudioPlaylistMock, createStudioMock, createPlaybackMock, createIdentityMock, mockViewers, worldMessages: m } = studioPlaylistFixtureMocks;
import { PlaybackProvider, type PlaybackSession, type PlaybackStoreState } from "@/entities/playback";
import { createWorld, WorldProvider } from "@/entities/world";
import { openComputer } from "@/features/game-shell";
import { StudioComputer } from "@/widgets/studio-computer";
import { NowPlaying, MiniPlayer } from "@/widgets/now-playing";
import { PlayQueue } from "@/widgets/play-queue";
import { AdminPage } from "@/pages/admin";
import { clientEnv } from "@/shared/config/client-env";
import "./styles.css";
if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
const params = new URLSearchParams(window.location.search);
const mode = params.get("view") ?? "owner";
const id = "studio-1";
const viewer = mockViewers.onboarded();
const mock = createStudioPlaylistMock({ publicStudios: [{ studioId: id, name: "공개 작업실 1" }, { studioId: "empty", name: "공개 작업실 2" }] });
mock.get(id).items = ["Flickermood", "느린 오후", "midnight tape 03", "Rain on Glass", "창밖의 비", "Dusk Loop"].map((title, i) => ({ id: `p-${i}`, source: i % 2 ? "UPLOAD" : "SOUNDCLOUD", sourceRef: String(i), sourceUrl: i % 2 ? null : "https://soundcloud.com/forss/flickermood", title, durationMs: 180000, thumbnailUrl: null, addedBy: { userId: viewer.id, name: i % 2 ? "새벽" : "Forss" }, perform: false, hasCover: false }));
mock.get(id).nowPlayingItemId = "p-1";
await startStudioPlaylistFixtureWorker(...mock.handlers, ...createStudioMock({ self: { userId: viewer.id, name: "새벽", tag: "1234" }, studio: { name: "새벽작업실", floor: 2, slot: 1 } }).handlers, ...createPlaybackMock().handlers, ...createIdentityMock({ viewer }).handlers);
const world = createWorld({ now: () => 0 }); world.connected(() => {});
world.receive(m.snapshot({ selfUserId: viewer.id, presences: [{ userId: viewer.id, displayName: "루나" }], studio: { studioId: id, name: "새벽작업실", ownerUserId: mode === "guest" ? "other" : viewer.id, kind: StudioKind.ALLOCATED, floorId: "2", slot: 1 } }));
const dto = mock.get(id).items[1]!;
const song = { ...dto, itemId: dto.id };
const next = mock.get(id).items.slice(2, 5).map(item => ({
  ...item, itemId: item.id,
  // Panel A receives the stored SoundCloud title and the member who added it.
  ...(mode === "A" && item.source === "SOUNDCLOUD" ? { title: `${item.addedBy.name} - ${item.title}`, addedBy: { userId: viewer.id, name: "새벽" } } : {}),
}));
const queueItem = { ...song, itemId: "queue", title: "Night Bus" };
const playing = { item: mode === "C" ? queueItem : song, startedAtServerMs: Date.now() - 68000, delayMs: 0, fromPlaylist: mode !== "C" };
const store = createStore<PlaybackStoreState>()(() => ({ preciseFallback: false, alignmentAvailable: false, channelId: `studio:${id}`, presentedNowPlaying: playing, state: { channelId: `studio:${id}`, version: 1n, nowPlaying: playing, upcoming: mode === "B" ? [queueItem] : [], playlistNext: next, playlistSize: 6, playlistIndex: mode === "C" ? 0 : 2, listenerDelayMs: 0 }, player: "playing", volume: 0.8, hallVolume: 0.3, hallMuted: false }));
const playback = { store, mountSoundCloud() {}, analyser: () => null, setVolume: (volume: number) => store.setState({ volume }) } as unknown as PlaybackSession;
openComputer();
createRoot(document.getElementById("root")!).render(<><MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WorldProvider world={world}><PlaybackProvider playback={playback}>{mode === "admin" ? <AdminPage /> : mode === "owner" || mode === "guest" ? <StudioComputer /> : <div className="mx-auto flex h-dvh max-w-lg flex-col bg-surface"><NowPlaying /><div className="min-h-0 flex-1"><PlayQueue /></div><div className="h-24 shrink-0"><MiniPlayer onOpen={() => {}} /></div></div>}</PlaybackProvider></WorldProvider></QueryClientProvider></MemoryRouter><FixtureReady /></>);
