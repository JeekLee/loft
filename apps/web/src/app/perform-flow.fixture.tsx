/** Hermetic browser composition root for F9's unmerged F5/F7/F8 adapters; never imported by the application. */
import { create, type ServerMessage, PerformStateSchema, ServerMessageSchema, StudioKind } from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useState } from "react";
import { createRoot } from "react-dom/client";
import { MemoryRouter } from "react-router";
import { createStore } from "zustand/vanilla";

import { createPerform, PerformProvider } from "@/entities/perform";
import {
  PlaybackProvider,
  type PlaybackSession,
  type PlaybackStoreState,
  type PlaybackItem,
} from "@/entities/playback";
import { VoiceProvider, type Voice, type VoiceState } from "@/entities/voice";
import { createWorld, WorldProvider } from "@/entities/world";
import { QueueAddDialog } from "@/features/queue-add";
import { TalkbackButton } from "@/features/talkback";
import { clientEnv } from "@/shared/config/client-env";
import { useTranslation } from "@/shared/lib/i18n";
import { Modal } from "@/shared/ui/modal";
import { PerformLyrics, PerformTurnNotice } from "@/widgets/perform-lyrics";
import { WorldLayout } from "@/widgets/world-layout";

import { bindPerformSession } from "./perform-binding";
import "./styles.css";

if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
const NO_YOUTUBE = "No YouTube in this fixture";
const ROOM = "room";
const world = createWorld({ now: () => Date.now() });
world.store.setState({
  status: "joined",
  selfUserId: "me",
  studio: {
    studioId: ROOM,
    name: ROOM,
    floorId: "1",
    slot: 1,
    kind: StudioKind.PUBLIC,
    ownerUserId: "",
    locked: false,
  },
});
const item: PlaybackItem = {
  itemId: "song",
  source: "UPLOAD",
  sourceRef: "lrc",
  title: "Test song",
  durationMs: 60000,
  thumbnailUrl: null,
  addedBy: { userId: "me", name: "Me" },
  perform: true,
  lyrics: "LRC",
  hasCover: false,
};
const initial: PlaybackStoreState = {
  channelId: "studio:room",
  state: {
    channelId: "studio:room",
    version: 1n,
    nowPlaying: null,
    upcoming: [],
    listenerDelayMs: 500,
  },
  presentedNowPlaying: null,
  player: "idle",
  volume: 0.8,
  hallMuted: false,
  hallVolume: 0.3,
};
const playback = {
  store: createStore<PlaybackStoreState>()(() => initial),
} as PlaybackSession;
const voiceStore = createStore<VoiceState>()(() => ({ mic: "off" }) as VoiceState);
const voice = {
  store: voiceStore,
  enableMic: async () => {
    voiceStore.setState({ mic: "on" });
    return "on";
  },
  disableMic: async () => {
    voiceStore.setState({ mic: "off" });
  },
} as Voice;
let receive!: (message: ServerMessage) => void;
const sent: string[] = [];
let openCalibration: () => Promise<boolean> = async () => false;
let latency: number | null = null;
const perform = createPerform({
  getLatency: () => latency,
  open: () => openCalibration(),
});
bindPerformSession(perform, world, playback, {
  onMessage: (handler) => {
    receive = handler;
    return () => {};
  },
  send: (message) => {
    sent.push(message.body.case ?? "");
  },
});
const query = new QueryClient();

const fixture = {
  next() {
    playback.store.setState({ state: { ...initial.state!, upcoming: [item] } });
  },
  stage(performer = "me") {
    const nowPlaying = { item, startedAtServerMs: Date.now(), delayMs: 500 };
    playback.store.setState({
      state: { ...initial.state!, nowPlaying, upcoming: [] },
      presentedNowPlaying: nowPlaying,
    });
    receive(
      create(ServerMessageSchema, {
        body: {
          case: "performState",
          value: create(PerformStateSchema, {
            studioId: ROOM,
            itemId: item.itemId,
            version: (perform.store.getState().stage?.version ?? 0n) + 1n,
            performerUserId: performer,
            talkbackEnabled: true,
            performerConnected: true,
          }),
        },
      }),
    );
  },
  sent,
};
Object.assign(window, { __performFixture: fixture });

function Fixture() {
  const { t } = useTranslation();
  const [add, setAdd] = useState(true);
  const [calibrate, setCalibrate] = useState<((saved: boolean) => void) | null>(null);
  openCalibration = () => new Promise((resolve) => setCalibrate(() => resolve));
  return (
    <MemoryRouter>
      <QueryClientProvider client={query}>
        <WorldProvider world={world}>
          <VoiceProvider voice={voice}>
            <PlaybackProvider playback={playback}>
              <PerformProvider perform={perform}>
                <WorldLayout
                  header={null}
                  map={null}
                  mapOverlay={<PerformLyrics />}
                  overlay={<PerformTurnNotice />}
                  controls={<TalkbackButton />}
                  panel={null}
                />
                {add ? (
                  <QueueAddDialog
                    studioId={ROOM}
                    loadYouTubeApi={async () => {
                      throw new Error(NO_YOUTUBE);
                    }}
                    onClose={() => setAdd(false)}
                  />
                ) : null}
                {calibrate ? (
                  <Modal
                    title={t("playback.add.perform")}
                    onClose={() => {
                      calibrate(false);
                      setCalibrate(null);
                    }}
                  >
                    <button
                      type="button"
                      className="min-h-10 px-3"
                      onClick={() => {
                        latency = 120;
                        calibrate(true);
                        setCalibrate(null);
                      }}
                    >
                      {t("playback.add.submit")}
                    </button>
                  </Modal>
                ) : null}
              </PerformProvider>
            </PlaybackProvider>
          </VoiceProvider>
        </WorldProvider>
      </QueryClientProvider>
    </MemoryRouter>
  );
}
createRoot(document.getElementById("root")!).render(<Fixture />);
