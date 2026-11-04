import { type ClientMessage, ClientMessageSchema, create, type ServerMessage } from "@loft/protocol";

import {
  channelOf,
  createPlaybackSession,
  fetchPlaybackMedia,
  type PlaybackDebugView,
  type PlaybackSession,
  toPlaybackState,
  type WirePlaybackState,
} from "@/entities/playback";
import type { World, WorldState } from "@/entities/world";
import { createAudioElementPlayer, createYouTubePlayer } from "@/features/playback-player";
import type { SocketClient } from "@/shared/api/realtime";
import { audioUnlock, sharedAudio } from "@/shared/lib/audio";
import { recordClientEvent } from "@/shared/lib/telemetry";

type PlaybackLifecycle = Pick<PlaybackSession, "setChannel" | "receive" | "worldJoined" | "visibilityChanged">;

/** The part of `document` the binding uses (tests pass a fake). */
export type VisibilitySource = {
  readonly visibilityState: DocumentVisibilityState;
  addEventListener(type: "visibilitychange", listener: () => void): void;
  removeEventListener(type: "visibilitychange", listener: () => void): void;
};

/**
 * Whether the generated protocol has `ClientMessage.request_playback` (P1). Until P1 is on main it does not, and a
 * message with an unknown oneof case would go out as an empty frame — so nothing is sent.
 */
const protocolHasRequestPlayback = () => "requestPlayback" in ClientMessageSchema.field;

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
export function createPlaybackRequester(supported: () => boolean = protocolHasRequestPlayback): PlaybackRequester {
  let current: Pick<SocketClient, "send"> | null = null;
  return {
    request() {
      if (current === null) {
        recordClientEvent("playback_request_dropped", { reason: "no socket" });
        return;
      }
      if (!supported()) {
        recordClientEvent("playback_request_dropped", { reason: "unsupported" });
        return;
      }
      // Typed by hand until P1's generated `requestPlayback` case exists.
      current.send(create(ClientMessageSchema, { body: { case: "requestPlayback", value: {} } } as never) as ClientMessage);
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
  playback: PlaybackLifecycle,
  world: World,
  client: Pick<SocketClient, "onMessage">,
  visibility: VisibilitySource = document,
): () => void {
  playback.setChannel(channelOf(world.store.getState()));
  const offWorld = world.store.subscribe((state: WorldState, previous: WorldState) => {
    playback.setChannel(channelOf(state));
    if (state.status === "joined" && previous.status === "joining") playback.worldJoined();
  });

  const offMessage = client.onMessage((message: ServerMessage) => {
    // Read loosely until P1's generated `playbackState` case exists (same field names, see entities/playback types).
    const body = message.body as { case?: string; value?: unknown };
    if (body.case !== "playbackState") return;
    playback.receive(toPlaybackState(body.value as WirePlaybackState));
  });

  const onVisibility = () => playback.visibilityChanged(visibility.visibilityState === "visible");
  visibility.addEventListener("visibilitychange", onVisibility);

  return () => {
    offWorld();
    offMessage();
    visibility.removeEventListener("visibilitychange", onVisibility);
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

/** The playback session with the real players (YouTube IFrame, `<audio>` into the shared 48 kHz context). */
export type AppPlayback = { session: PlaybackSession; requester: PlaybackRequester };

export function createBrowserPlayback(options: { now: () => number; clockOffset: () => number | null }): AppPlayback {
  const requester = createPlaybackRequester();
  const session = createPlaybackSession({
    now: options.now,
    clockOffset: options.clockOffset,
    requestPlayback: () => requester.request(),
    fetchMedia: fetchPlaybackMedia,
    video: createYouTubePlayer(),
    audio: createAudioElementPlayer({ audio: sharedAudio }),
    unlock: audioUnlock,
    storage: browserStorage(),
  });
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
