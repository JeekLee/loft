/** Hermetic F9 integration root: real F5/F6/F8, an external SFU fake, real F7 transport graph. */
import {
  create,
  type ServerMessage,
  PerformStateSchema,
  ServerMessageSchema,
  StudioKind,
  Facing,
  AvatarAppearanceSchema,
} from "@loft/protocol";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useState } from "react";
import { createRoot } from "react-dom/client";
import { FixtureReady } from "./fixture-ready";
import { MemoryRouter } from "react-router";

import { HomePage } from "@/pages/home";
import { setViewer } from "@/entities/viewer";
import { useConnectionStore } from "@/entities/connection";
import { loadAvatarManifest } from "@/entities/avatar";
import { createPerform, PerformProvider, usePerformState } from "@/entities/perform";
import { PlaybackProvider, type PlaybackItem } from "@/entities/playback";
import { createVoiceSession, VoiceProvider } from "@/entities/voice";
import { createWorld, WorldProvider } from "@/entities/world";
import { QueueAddDialog } from "@/features/queue-add";
import { loadSoundCloudApi } from "@/features/playback-player";
import { TalkbackButton } from "@/features/talkback";
import { clientEnv } from "@/shared/config/client-env";
import { CalibrationHost } from "@/features/perform-calibration";
import { PerformTalkback, PerformTurnNotice } from "@/widgets/perform-stage";
import { NowPlaying } from "@/widgets/now-playing";
import { WorldLayout } from "@/widgets/world-layout";
import { WorldMap } from "@/widgets/world-map";

import { createBrowserPerformAudio, createBrowserPerformCalibration } from "./perform-adapters";
import { createBrowserPlayback } from "./playback-binding";
import { bindPerformSession } from "./perform-binding";
import "./styles.css";

if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
const ROOM = "room";
const shellScene = new URLSearchParams(window.location.search).get("shell");
const avatarManifest = await loadAvatarManifest();
const world = createWorld({ now: () => Date.now() });
const chats: string[] = [];
world.connected(message => { if (message.body.case === "sendChat") chats.push(message.body.value.text); });
world.store.setState({
  status: "joined",
  selfUserId: "me",
  worldId: "loft",
  floor: { floorId: "1", number: 1, mapId: "studio" },
  people: {
    me: {
      userId: "me",
      name: "Me",
      tag: "1234",
      appearance: create(AvatarAppearanceSchema, avatarManifest.default),
      seatId: "",
      away: false,
    },
  },
  positions: { me: { x: 48, y: 208, facing: Facing.DOWN, moving: false } },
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
  sourceRef: "plain",
  title: "Test song",
  durationMs: 8000,
  thumbnailUrl: null,
  addedBy: { userId: "me", name: "Me" },
  perform: true,
  hasCover: false,
};
const playback = createBrowserPlayback({ now: () => Date.now(), clockOffset: () => 0 }).session;
playback.setChannel("studio:room");
let published = 0, unpublished = 0;
const voice = createVoiceSession({
  positions: world.store,
  createRoom: () => ({
    connect: async () => {},
    disconnect: () => {},
    setSubscriptionPermissions: () => {},
    publications: () => [],
    setSubscribed: () => {},
    setMicrophoneEnabled: async () => "ok",
    switchInputDevice: async () => {},
    publishPerformTrack: async () => { published++; return async () => { unpublished++; }; },
    startAudio: async () => {},
  }),
  fetchToken: async () => ({ token: "fixture", url: "wss://fixture" }),
  audio: {
    attach: () => {},
    detach: () => {},
    setGain: () => {},
    canPlayback: () => true,
    onPlaybackChange: () => () => {},
    resume: async () => {},
    rms: () => null,
    dispose: () => {},
  },
  devices: {
    available: () => true,
    list: async () => [],
    onChange: () => () => {},
    requestPermission: async () => "granted",
  },
  storage: null,
  onUnauthorized: () => {},
  schedule: (fn, ms) => {
    const timer = setTimeout(fn, ms);
    return () => clearTimeout(timer);
  },
  random: () => 0.5,
});
voice.worldJoined("me");
let version = 0n;
const state = (
  nowPlaying: { item: PlaybackItem; startedAtServerMs: number; delayMs: number } | null,
  upcoming: PlaybackItem[] = [],
) => ({ channelId: "studio:room", version: ++version, nowPlaying, upcoming, listenerDelayMs: 500 });
let receive!: (message: ServerMessage) => void;
const sent: string[] = [];
const perform = createPerform(createBrowserPerformCalibration(voice));
bindPerformSession(
  perform,
  world,
  playback,
  {
    onMessage: (handler) => {
      receive = handler;
      return () => {};
    },
    send: (message) => {
      sent.push(message.body.case ?? "");
    },
  },
  createBrowserPerformAudio(playback, voice),
);
const query = new QueryClient();
if (shellScene) {
  setViewer(query, { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: create(AvatarAppearanceSchema, avatarManifest.default), onboarding: "COMPLETE" });
  useConnectionStore.getState().setStatus("open");
  const inside = shellScene === "studio" || shellScene === "perform";
  world.store.setState({
    floor: { floorId: inside || shellScene === "hall" ? "1" : "2", number: shellScene === "corridor" ? 2 : 1, mapId: inside ? "studio" : shellScene === "hall" ? "hall-1f" : "floor-template" },
    studio: inside ? { ...world.store.getState().studio!, name: "공개 작업실 1" } : null,
    positions: { me: { x: inside ? 208 : 144, y: inside ? 200 : 144, facing: Facing.DOWN, moving: false } },
  });
  playback.setChannel(inside ? "studio:room" : shellScene === "hall" ? "hall" : null);
}

const fixture = {
  chats,
  studioName(name: string) { world.store.setState(s => ({ studio: s.studio ? { ...s.studio, name } : null })); },
  recover() {
    useConnectionStore.setState({ replaced: { useHere: () => useConnectionStore.setState({ replaced: null }) } });
  },
  boundary(x: number, y: number) {
    const current = world.store.getState();
    world.receive(create(ServerMessageSchema, { scope: { worldId: "loft", floorId: current.studio ? "" : current.floor!.floorId, studioId: current.studio?.studioId ?? "" }, body: { case: "snapshot", value: { seq: current.seq + 1n, selfUserId: "me", floor: current.floor!, studio: current.studio ?? undefined, presences: [{ userId: "me", displayName: "루나", tag: "1234", x, y, facing: Facing.DOWN, appearance: create(AvatarAppearanceSchema, avatarManifest.default) }] } } }));
  },
  playHall() {
    playback.receive({ ...state({ item: { ...item, itemId: "hall-demo", source: "SOUNDCLOUD", sourceRef: "103", title: "홀 데모", durationMs: 213_000, perform: false }, startedAtServerMs: Date.now() - 30_000, delayMs: 500 }), channelId: "hall" });
  },
  next() {
    playback.receive(state(null, [item]));
  },
  stage(performer = "me") {
    const nowPlaying = { item, startedAtServerMs: Date.now(), delayMs: 500 };
    playback.receive(state(nowPlaying));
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
  aligned: () => playback.alignmentAvailable(),
  player: () => playback.store.getState().player,
  transport: () => ({ published, unpublished }),
};
Object.assign(window, { __performFixture: fixture });

function FixtureLayout() {
  const stage = usePerformState((s) => s.active);
  const performing = stage?.performerUserId === "me";
  return <WorldLayout
    map={<WorldMap />}
    panelRequired={performing}
    overlay={<PerformTurnNotice />}
    controls={<TalkbackButton />}
    panel={<><NowPlaying />{performing ? <PerformTalkback /> : null}</>}
  />;
}

function Fixture() {
  const [add, setAdd] = useState(!shellScene);
  return (
    <MemoryRouter>
      <QueryClientProvider client={query}>
        <WorldProvider world={world}>
          <VoiceProvider voice={voice}>
            <PlaybackProvider playback={playback}>
              <PerformProvider perform={perform}>
                {shellScene ? <HomePage /> : <FixtureLayout />}
                {add ? (
                  <QueueAddDialog
                    studioId={ROOM}
                    loadSoundCloudApi={loadSoundCloudApi}
                    onClose={() => setAdd(false)}
                  />
                ) : null}
                <CalibrationHost now={() => Date.now()} />
              </PerformProvider>
            </PlaybackProvider>
          </VoiceProvider>
        </WorldProvider>
      </QueryClientProvider>
    </MemoryRouter>
  );
}
createRoot(document.getElementById("root")!).render(<><Fixture /><FixtureReady /></>);
