import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { createRoot } from "react-dom/client";
import { MemoryRouter } from "react-router";
import { createStore } from "zustand/vanilla";
import { PlaybackProvider, type PlaybackSession, type PlaybackStoreState } from "@/entities/playback";
import { createWorld, WorldProvider } from "@/entities/world";
import { openSettings } from "@/features/game-shell";
import { StudioPanel } from "@/pages/home";
import { clientEnv } from "@/shared/config/client-env";
import { useTranslation } from "@/shared/lib/i18n";
import { SettingsWindow } from "@/widgets/settings-window";
import { startFriendsFixtureMocks } from "./dev-mocks";
import "./styles.css";
if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
await startFriendsFixtureMocks();
const world = createWorld({ now: () => 0 });
world.connected(() => {});
const store = createStore<PlaybackStoreState>()(() => ({ preciseFallback: false, alignmentAvailable: false, presentedNowPlaying: null, channelId: "studio:public-1", state: null, player: "idle", volume: 0.8, hallVolume: 0.3, hallMuted: false }));
function Fixture() {
  const { t } = useTranslation();
  return <main className="mx-auto flex h-dvh max-w-md flex-col bg-surface"><button type="button" className="min-h-12 text-text" onClick={() => openSettings("friends")}>{t("settingsWindow.title")}</button><div className="min-h-0 flex-1"><StudioPanel /></div><SettingsWindow /></main>;
}
createRoot(document.getElementById("root")!).render(<MemoryRouter><QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><WorldProvider world={world}><PlaybackProvider playback={{ store, mountSoundCloud: () => {} } as unknown as PlaybackSession}><Fixture /></PlaybackProvider></WorldProvider></QueryClientProvider></MemoryRouter>);
