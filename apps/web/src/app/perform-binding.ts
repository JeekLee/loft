import { ClientMessageSchema, create, type PerformMarginReport } from "@loft/protocol";

import type { Perform, PerformSongAnchor } from "@/entities/perform";
import type { NowPlaying, PlaybackSession } from "@/entities/playback";
import type { World } from "@/entities/world";
import type { SocketClient } from "@/shared/api/realtime";

/** F5/F7/F6 ports. Sender owns replacing/restoring the M3 mic; stop must cancel pending start. */
export type PerformAudioPorts = {
  /** Lookup the player's shared anchor; null while unavailable or after precise playback falls back. */
  anchor(nowPlaying: NowPlaying, performer: boolean): PerformSongAnchor | null;
  /** Adapters notify SFU readiness, failed starts and anchor/fallback changes independently of PlaybackState. */
  onChange?(listener: () => void): () => void;
  sender?: {
    start(options: { itemId: string; anchor: PerformSongAnchor; latencyMs: number }): void;
    stop(): void;
  };
  receiver?: {
    start(options: {
      itemId: string;
      performerId: string;
      anchor: PerformSongAnchor;
      report(value: Omit<PerformMarginReport, "$typeName">): void;
    }): void;
    stop(): void;
  };
  setDucking(factor: number | null): void;
  setGainOverride(identity: string, gain: number | null): void;
  requestMicPermission(): void;
};

/** Direct seq-0 full states, scoped to the joined room, gated by current playback item identity. */
export function bindPerformSession(
  perform: Perform,
  world: World,
  playback: PlaybackSession,
  client: Pick<SocketClient, "onMessage" | "send">,
  audio?: PerformAudioPorts,
) {
  let running: { key: string; performerId: string; self: boolean; anchor: PerformSongAnchor } | null = null;
  const announced = new Set<string>();
  const stop = () => {
    if (!running) return;
    if (running.self) audio?.sender?.stop();
    else {
      audio?.receiver?.stop();
      audio?.setGainOverride(running.performerId, null);
      audio?.setDucking(null);
    }
    running = null;
  };
  const sync = () => {
    const w = world.store.getState();
    const p = playback.store.getState();
    const studioId = w.status === "joined" ? (w.studio?.studioId ?? null) : null;
    perform.setScope(studioId);
    const current = p.state?.channelId === `studio:${studioId}` ? p.state.nowPlaying : null;
    perform.setPlaying(current?.item.itemId ?? null);
    const next = studioId !== null && p.state?.channelId === `studio:${studioId}` ? p.state.upcoming[0] : undefined;
    if (perform.store.getState().turnItemId !== null && perform.store.getState().turnItemId !== next?.itemId)
      perform.store.setState({ turnItemId: null });
    if (next?.perform && next.addedBy.userId === w.selfUserId && !announced.has(next.itemId)) {
      announced.add(next.itemId);
      perform.store.setState({ turnItemId: next.itemId });
      audio?.requestMicPermission();
    }
    const stage = perform.store.getState().active;
    const self = stage?.performerUserId === w.selfUserId;
    playback.setPerformDelay(stage && self ? 0 : null);
    const key =
      stage && current ? `${stage.itemId}@${current.startedAtServerMs}:${stage.performerUserId}:${self}` : null;
    let anchor = stage && current && audio ? audio.anchor(current, self) : null;
    if (key === running?.key && anchor === running?.anchor) return;
    stop();
    anchor = stage && current && audio ? audio.anchor(current, self) : null;
    if (!stage || !current || !key || !audio || !anchor || (self ? !audio.sender : !audio.receiver)) return; // normal voice on precise-player fallback
    running = { key, performerId: stage.performerUserId, self, anchor };
    if (self)
      audio.sender!.start({
        itemId: stage.itemId,
        anchor,
        latencyMs: perform.calibration?.getLatency() ?? 0,
      });
    else {
      const currentRun = running;
      audio.receiver!.start({
        itemId: stage.itemId,
        performerId: stage.performerUserId,
        anchor,
        report: (value) => {
          if (running !== currentRun || value.itemId !== stage.itemId) return;
          client.send(create(ClientMessageSchema, { body: { case: "performMarginReport", value } }));
        },
      });
      audio.setDucking(0.4);
      // Receiver owns NetEq mute only after aligned setup succeeds.
    }
  };
  const detach = perform.attach(
    (holding) =>
      client.send(
        create(ClientMessageSchema, {
          body: { case: "talkbackHold", value: { holding } },
        }),
      ),
    (enabled) =>
      client.send(
        create(ClientMessageSchema, {
          body: { case: "setTalkbackEnabled", value: { enabled } },
        }),
      ),
  );
  const offAudio = audio?.onChange?.(sync);
  const offWorld = world.store.subscribe(sync);
  const offPlayback = playback.store.subscribe(sync);
  const offMessage = client.onMessage((message) => {
    if (message.body.case !== "performState") return;
    perform.receive(message.body.value);
    sync();
  });
  sync();
  return () => {
    offAudio?.();
    offWorld();
    offPlayback();
    offMessage();
    stop();
    playback.setPerformDelay(null);
    detach();
    perform.reset();
  };
}
