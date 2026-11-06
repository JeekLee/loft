import { ClientMessageSchema, create, type ServerMessage } from "@loft/protocol";

import {
  channelOf,
  createPlaybackSession,
  type FetchMedia,
  fetchPlaybackMedia,
  type PlaybackDebugView,
  type PlaybackSession,
  toPlaybackState,
} from "@/entities/playback";
import type { World, WorldState } from "@/entities/world";
import { bindPlaybackMediaSession, createAudioElementPlayer, createPreciseMp3Player, createSoundCloudPlayer } from "@/features/playback-player";
import type { SocketClient } from "@/shared/api/realtime";
import { clientEnv } from "@/shared/config/client-env";
import { detectBrowserSupport } from "@/shared/lib/browser-support";
import { audioUnlock, sharedAudio } from "@/shared/lib/audio";
import { recordClientEvent } from "@/shared/lib/telemetry";

const browserMediaFetchers = new WeakMap<PlaybackSession, FetchMedia>();

type PlaybackLifecycle = Pick<PlaybackSession, "setChannel" | "receive" | "worldJoined" | "visibilityChanged" | "clockOffsetChanged">;

/** The part of `document` the binding uses (tests pass a fake). */
export type VisibilitySource = {
  readonly visibilityState: DocumentVisibilityState;
  addEventListener(type: "visibilitychange", listener: () => void): void;
  removeEventListener(type: "visibilitychange", listener: () => void): void;
};

export type PlaybackRequester = {
  /** Sends `RequestPlayback` on the attached socket (ruling R3). */
  request(): void;
  /** The current socket client; returns the detach function. */
  attach(client: Pick<SocketClient, "send">): () => void;
};

/**
 * The session lives as long as the app, sockets come and go: `RequestPlayback` goes to whichever client is attached.
 * Only ever created while `features.playback` is on (Ruling R19 (1)).
 */
export function createPlaybackRequester(): PlaybackRequester {
  let current: Pick<SocketClient, "send"> | null = null;
  return {
    request() {
      if (current === null) {
        recordClientEvent("playback_request_dropped", { reason: "no socket" });
        return;
      }
      current.send(create(ClientMessageSchema, { body: { case: "requestPlayback", value: {} } }));
    },
    attach(client) {
      current = client;
      return () => {
        if (current === client) current = null;
      };
    },
  };
}

/**
 * Binds the playback engine to the world and the socket (plan P7): the world's place decides the channel
 * (`channelOf`: room = `studio:<id>`, floor 1 = `hall`, elsewhere none); every (re)join asks for the state after the
 * channel is set (ruling R3); `PlaybackState` (direct, seq 0, P1 case 90) goes to the session, which drops other
 * channels and stale versions; the tab's visibility goes to the session (state request + drift check, ruling R7).
 * Bind after `bindWorldSession`, so a StudioEntered has moved the world before the state that follows it arrives.
 */
export function bindPlaybackSession(
  playback: PlaybackLifecycle & Partial<Pick<PlaybackSession, "store" | "setVolume" | "setHallMuted" | "recover">>,
  world: World,
  client: Pick<SocketClient, "onMessage" | "onClockOffset">,
  visibility: VisibilitySource = document,
  observeVisibility = true,
): () => void {
  const media = playback.store && playback.setVolume && playback.setHallMuted
    ? bindPlaybackMediaSession({ store: playback.store, setVolume: playback.setVolume, setHallMuted: playback.setHallMuted, recover: playback.recover },
      () => world.store.getState().studio?.name ?? "studio", browserMediaFetchers.get(playback as PlaybackSession) ?? fetchPlaybackMedia) : null;
  playback.setChannel(channelOf(world.store.getState()));
  const offWorld = world.store.subscribe((state: WorldState, previous: WorldState) => {
    playback.setChannel(channelOf(state));
    media?.refresh();
    if (state.status === "joined" && previous.status === "joining") playback.worldJoined();
  });

  const offMessage = client.onMessage((message: ServerMessage) => {
    // The world store ignores this direct message (seq 0); the session checks the channel and the version.
    if (message.body.case !== "playbackState") return;
    playback.receive(toPlaybackState(message.body.value));
  });

  // Ruling R38: a moved offset estimate re-checks the position. The connection store gets the value from its own
  // listener, which may run after this one: look on the next task, when both have run.
  let offsetTimer: ReturnType<typeof setTimeout> | null = null;
  const offOffset = client.onClockOffset(() => {
    if (offsetTimer !== null) return;
    offsetTimer = setTimeout(() => {
      offsetTimer = null;
      playback.clockOffsetChanged();
    }, 0);
  });

  const onVisibility = () => playback.visibilityChanged(visibility.visibilityState === "visible");
  if (observeVisibility) visibility.addEventListener("visibilitychange", onVisibility);

  return () => {
    media?.dispose();
    offWorld();
    offMessage();
    offOffset();
    if (offsetTimer !== null) clearTimeout(offsetTimer);
    if (observeVisibility) visibility.removeEventListener("visibilitychange", onVisibility);
    playback.setChannel(null);
  };
}

const browserStorage = () => {
  try {
    return globalThis.localStorage ?? null;
  } catch {
    return null;
  }
};

/** The playback session with the real players (SoundCloud IFrame, native `<audio>`; perform uses the shared 48 kHz context). */
export type AppPlayback = { session: PlaybackSession; requester: PlaybackRequester };

export function createBrowserPlayback(options: {
  now: () => number;
  clockOffset: () => number | null;
  /** Default: straight to the server. The app passes the query-cached one (shared with the panel, P8 review M4). */
  fetchMedia?: FetchMedia;
}): AppPlayback {
  const requester = createPlaybackRequester();
  const session = createPlaybackSession({
    now: options.now,
    clockOffset: options.clockOffset,
    requestPlayback: () => requester.request(),
    fetchMedia: options.fetchMedia ?? fetchPlaybackMedia,
    soundcloud: createSoundCloudPlayer(),
    audio: createAudioElementPlayer({ audio: sharedAudio, output: "element" }),
    preciseAudio: clientEnv.features.perform && detectBrowserSupport(globalThis).performListen.supported ? createPreciseMp3Player({
      audio: sharedAudio, fallback: createAudioElementPlayer({ audio: sharedAudio, output: "shared-context" }),
      now: options.now, clockOffset: options.clockOffset, performanceNow: () => performance.now(),
    }) : undefined,
    unlock: audioUnlock,
    storage: browserStorage(),
  });
  browserMediaFetchers.set(session, options.fetchMedia ?? fetchPlaybackMedia);
  return { session, requester };
}

type PlaybackDebugWindow = { __loftPlayback?: PlaybackDebugView };

/** `window.__loftPlayback = { positionMs(), channelId(), itemId() }` for the e2e (P10); never in production builds. */
export function installPlaybackDebugHook(session: PlaybackSession): () => void {
  const w = window as unknown as PlaybackDebugWindow;
  const view = session.debugView();
  w.__loftPlayback = view;
  return () => {
    if (w.__loftPlayback === view) delete w.__loftPlayback;
  };
}
