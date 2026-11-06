import { ClientMessageSchema, create, type PerformMarginReport } from "@loft/protocol";

import type { ListenerAlignment, Perform, PerformSongAnchor } from "@/entities/perform";
import type { NowPlaying, PlaybackSession } from "@/entities/playback";
import type { World } from "@/entities/world";
import type { SocketClient } from "@/shared/api/realtime";

import { isTouchPrimary } from "@/shared/lib/media";
import { detectBrowserSupport } from "@/shared/lib/browser-support";
import { t } from "@/shared/lib/i18n";
import { showToast } from "@/shared/ui/toast";

/** F5/F7/F6 ports. Sender owns replacing/restoring the M3 mic; stop must cancel pending start. */
export type PerformReceiverRun = { stop(): void; drain(): void };
export type PerformAudioPorts = {
  /** Lookup the player's shared anchor; null while unavailable or after precise playback falls back. */
  anchor(nowPlaying: NowPlaying, performer: boolean): PerformSongAnchor | null;
  /** Adapters notify SFU readiness, failed starts and anchor/fallback changes independently of PlaybackState. */
  onChange?(listener: () => void): () => void;
  /** True only while the performer track is subscribed and intentionally audible. */
  listenerAudible?(identity: string): boolean;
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
      onAlignment?(status: ListenerAlignment): void;
    }): PerformReceiverRun | void;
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
  type Run = { key: string; performerId: string; self: boolean; anchor: PerformSongAnchor; np: NowPlaying; studioId: string; receiver?: PerformReceiverRun | void };
  let running: Run | null = null;
  let alignmentItem: string | null = null;
  const draining = new Map<Run, ReturnType<typeof setTimeout>>();
  let startup: { key: string; timer: ReturnType<typeof setTimeout> } | null = null;
  const cancelStartup = () => { if (startup) clearTimeout(startup.timer); startup = null; };
  const watchStartup = () => {
    const state = perform.store.getState(), stage = state.active;
    const self = world.store.getState().selfUserId;
    const key = stage && stage.performerUserId !== self && audio?.listenerAudible?.(stage.performerUserId)
      && state.listenerAlignment === "pending" ? `${alignmentItem}:${stage.performerUserId}` : null;
    if (startup?.key === key) return;
    cancelStartup();
    if (key) startup = { key, timer: setTimeout(() => {
      if (perform.store.getState().listenerAlignment === "pending") perform.store.setState({ listenerAlignment: "fallback" });
      startup = null;
    }, 3000) };
  };
  const finish = (run: Run) => {
    if (run.self) audio?.sender?.stop();
    else {
      if (run.receiver) run.receiver.stop(); else audio?.receiver?.stop();
      if (!running || running === run || running.self) audio?.setDucking(null);
      if (!running || running === run || running.performerId !== run.performerId) audio?.setGainOverride(run.performerId, null);
    }
  };
  const cancelDrains = () => {
    for (const [run, timer] of draining) { clearTimeout(timer); finish(run); }
    draining.clear();
  };
  const announced = new Set<string>();
  const blocked = new Set<string>();
  const stop = () => {
    if (!running) return;
    finish(running);
    running = null;
  };
  const sync = () => {
    const w = world.store.getState();
    const p = playback.store.getState();
    const studioId = w.status === "joined" ? (w.studio?.studioId ?? null) : null;
    perform.setScope(studioId);
    const current = p.state?.channelId === `studio:${studioId}` ? p.state.nowPlaying : null;
    perform.setPlaying(current?.item.itemId ?? null);
    const alignmentKey = current ? `${studioId}:${current.item.itemId}@${current.startedAtServerMs}` : null;
    if (alignmentKey !== alignmentItem) {
      alignmentItem = alignmentKey;
      perform.store.setState({ listenerAlignment: "pending" });
    }
    const next = studioId !== null && p.state?.channelId === `studio:${studioId}` ? p.state.upcoming[0] : undefined;
    if (perform.store.getState().turnItemId !== null && perform.store.getState().turnItemId !== next?.itemId)
      perform.store.setState({ turnItemId: null });
    if (next?.perform && next.addedBy.userId === w.selfUserId && !announced.has(next.itemId)) {
      announced.add(next.itemId);
      perform.store.setState({ turnItemId: next.itemId });
      if (!isTouchPrimary() && detectBrowserSupport(globalThis).perform.supported) audio?.requestMicPermission();
    }
    const stage = perform.store.getState().active;
    const self = stage?.performerUserId === w.selfUserId;
    if ((!stage || self) && perform.store.getState().listenerAlignment !== "pending")
      perform.store.setState({ listenerAlignment: "pending" });
    watchStartup();
    if (stage && !self && p.preciseFallback && perform.store.getState().listenerAlignment !== "fallback")
      perform.store.setState({ listenerAlignment: "fallback" });
    // R24: a song queued on PC can reach its turn after switching to a phone.
    // Keep listening and the server stage; ordinary track end restores the saved spot.
    if (stage && self && (isTouchPrimary() || !detectBrowserSupport(globalThis).perform.supported)) {
      stop();
      if (!blocked.has(stage.itemId)) {
        blocked.add(stage.itemId);
        showToast(t("perform.phoneOnly"), "info");
      }
      return;
    }
    // The adder is the performer when present at item start; classify before the async player load,
    // even when PlaybackState arrives before PerformState. A late-joining absent adder is a listener.
    // Stage loss never changes an already selected mapping.
    if (stage && self) playback.setPerformDelay(0);
    else if (current?.item.perform && current.item.addedBy.userId === w.selfUserId) playback.setPerformDelay(0, true);
    else playback.setPerformDelay(null);
    const key =
      stage && current ? `${stage.itemId}@${current.startedAtServerMs}:${stage.performerUserId}:${self}` : null;
    let anchor = stage && current && audio ? audio.anchor(current, self) : null;
    const presented = p.presentedNowPlaying ?? current;
    if (!studioId || !presented || !audio?.anchor(presented, false) ||
      [...draining.keys()].some((run) => run.studioId !== studioId)) cancelDrains();
    if (key === running?.key && anchor === running?.anchor) return;
    const old = running;
    const remaining = old && !old.self && old.studioId === studioId && audio?.anchor(old.np, false) === old.anchor
      ? playback.naturalTailRemaining?.(old.np) : null;
    if (old && remaining != null && remaining > 0) {
      running = null;
      old.receiver?.drain();
      const expire = () => {
        const left = playback.naturalTailRemaining(old.np, true) ?? 0;
        if (left > 0) { draining.set(old, setTimeout(expire, left)); return; }
        draining.delete(old); finish(old);
      };
      draining.set(old, setTimeout(expire, remaining));
    } else stop();
    anchor = stage && current && audio ? audio.anchor(current, self) : null;
    if ((!self && !detectBrowserSupport(globalThis).performListen.supported) || !stage || !current || !key || !audio || !anchor || (self ? !audio.sender : !audio.receiver)) return; // normal voice on precise-player fallback
    running = { key, performerId: stage.performerUserId, self, anchor, np: current, studioId: studioId! };
    if (self)
      audio.sender!.start({
        itemId: stage.itemId,
        anchor,
        latencyMs: perform.calibration?.getLatency() ?? 0,
      });
    else {
      const currentRun = running;
      currentRun.receiver = audio.receiver!.start({
        itemId: stage.itemId,
        performerId: stage.performerUserId,
        anchor,
        onAlignment: (listenerAlignment) => {
          if (running !== currentRun || playback.store.getState().preciseFallback) return;
          perform.store.setState({ listenerAlignment });
          watchStartup();
        },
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
    cancelStartup();
    offAudio?.();
    offWorld();
    offPlayback();
    offMessage();
    stop();
    cancelDrains();
    playback.setPerformDelay(null);
    detach();
    perform.reset();
  };
}
