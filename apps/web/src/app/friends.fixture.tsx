import { create, ServerMessageSchema } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { createRoot } from "react-dom/client";
import { FixtureReady } from "./fixture-ready";
import { MemoryRouter } from "react-router";
import { createStore } from "zustand/vanilla";
import { PlaybackProvider, type PlaybackItem, type PlaybackSession, type PlaybackStoreState } from "@/entities/playback";
import { createWorld, WorldProvider } from "@/entities/world";
import { openSettings } from "@/features/game-shell";
import { FloorPanel, StudioPanel } from "@/pages/home";
import { clientEnv } from "@/shared/config/client-env";
import { useTranslation } from "@/shared/lib/i18n";
import { WorldLayout } from "@/widgets/world-layout";
import { SettingsWindow } from "@/widgets/settings-window";
import { startFriendsFixtureMocks } from "./dev-mocks";
import "./styles.css";
if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
await startFriendsFixtureMocks();
const world = createWorld({ now: () => 0 });
world.connected(() => {});
const floor = new URLSearchParams(location.search).get("floor");
if (floor) world.receive(create(ServerMessageSchema, { scope: { worldId: "loft", floorId: floor }, body: { case: "snapshot", value: { seq: 1n, selfUserId: "me", floor: { floorId: floor, number: Number(floor), mapId: floor === "1" ? "hall-1f" : "floor-template" } } } }));
const store = createStore<PlaybackStoreState>()(() => ({ preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: null, channelId: "studio:public-1", state: null, player: "idle", volume: 0.8, hallVolume: 0.3, hallMuted: false }));
if (floor) {
  const item: PlaybackItem = { itemId: "hall-fixture", source: "UPLOAD", sourceRef: "hall-fixture", title: "홀 곡", durationMs: 180000, thumbnailUrl: null, hasCover: false, addedBy: { userId: "me", name: "루나" }, perform: false };
  const song = { item, startedAtServerMs: 0, delayMs: 0 };
  store.setState({ channelId: floor === "1" ? "hall" : null, presentedNowPlaying: floor === "1" ? song : null, state: floor === "1" ? { channelId: "hall", version: 1n, nowPlaying: song, upcoming: [], listenerDelayMs: 500 } : null });
}
function Fixture() {
  const { t } = useTranslation();
  if (floor) return <WorldLayout panelTitle={t(floor === "1" ? "shell.hallPanel" : "world.people.tab")} map={null} controls={null} panel={<FloorPanel />} />;
  return <main className="mx-auto flex h-dvh max-w-md flex-col bg-surface"><button type="button" className="min-h-12 text-text" onClick={() => openSettings("friends")}>{t("settingsWindow.title")}</button><div className="min-h-0 flex-1"><StudioPanel /></div><SettingsWindow /></main>;
}
createRoot(document.getElementById("root")!).render(<><MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WorldProvider world={world}><PlaybackProvider playback={{ store, mountSoundCloud: () => {}, analyser: () => null, setHallVolume: () => {}, setHallMuted: () => {}, setVolume: () => {} } as unknown as PlaybackSession}><Fixture /></PlaybackProvider></WorldProvider></QueryClientProvider></MemoryRouter><FixtureReady /></>);
