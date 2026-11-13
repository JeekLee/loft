import type { PlaybackSession } from "@/entities/playback";
import type { Voice } from "@/entities/voice";
import { IS_PRODUCTION_BUILD } from "@/shared/config/client-env";
import { sharedAudio } from "@/shared/lib/audio";
import { read } from "@/shared/lib/perform-audio/opus-padding";

type Trace = (type: string, data: Record<string, unknown>) => void;

/** One move of the active song anchor (`SongAnchor.onMove`), seen at `ctxTime` (AudioContext seconds). */
export type AnchorMove = { ctxTime: number; deltaMs: number; songBeforeMs: number; songAfterMs: number };
type MoveLogWindow = { __loftAnchorMoves?: AnchorMove[] };
const MOVE_LOG_LIMIT = 200;

/**
 * Dev-only log of anchor moves at `window.__loftAnchorMoves`, always on outside production builds (live e2e judges
 * each perform beat against the anchor in force: a forward re-anchor > 20 ms legitimately skips content, ADR-0017).
 * `songBeforeMs`/`songAfterMs` are the song positions playing at `ctxTime` under the old and the new mapping, so a
 * forward move (song jumps ahead) has `songAfterMs > songBeforeMs`. Observes only: it never moves the anchor.
 */
export function installAnchorMoveLog(playback: Pick<PlaybackSession, "songAnchor" | "store">, ctxTime: () => number = () => sharedAudio.context().currentTime) {
  if (IS_PRODUCTION_BUILD) return () => {};
  const w = globalThis as MoveLogWindow;
  const moves: AnchorMove[] = [];
  w.__loftAnchorMoves = moves;
  let anchor: ReturnType<PlaybackSession["songAnchor"]> = null, offMove: (() => void) | undefined;
  const follow = () => {
    const next = playback.songAnchor();
    if (next === anchor) return;
    offMove?.(); anchor = next;
    offMove = next?.onMove((deltaMs) => {
      const at = ctxTime(), songAfterMs = next.songPosAt(at);
      moves.push({ ctxTime: at, deltaMs, songBeforeMs: songAfterMs + deltaMs, songAfterMs });
      if (moves.length > MOVE_LOG_LIMIT) moves.splice(0, moves.length - MOVE_LOG_LIMIT);
    });
  };
  follow();
  const offStore = playback.store.subscribe(follow);
  return () => {
    offStore(); offMove?.();
    if (w.__loftAnchorMoves === moves) delete w.__loftAnchorMoves;
  };
}

/** Optional test observer; never touches packet bytes, permissions, clocks or production builds. */
export function installPerformTrace(playback: PlaybackSession, voice: Voice | null) {
  if (IS_PRODUCTION_BUILD) return () => {};
  const offMoveLog = installAnchorMoveLog(playback);
  const trace = (globalThis as { __loftTraceEvent?: Trace }).__loftTraceEvent;
  if (!trace || !voice) return offMoveLog;
  const registry = voice.encodedAudio, originalTap = registry.setReceiverTap;
  const tap: typeof originalTap = (identity, name, fn) => originalTap.call(registry, identity, name, fn ? (frame) => {
    trace("encoded", { identity, name, rtp: frame.getMetadata().rtpTimestamp, sample: read(new Uint8Array(frame.data)), bytes: frame.data.byteLength, ctxTime: sharedAudio.context().currentTime });
    fn(frame);
  } : null);
  registry.setReceiverTap = tap;
  const originalLease = voice.acquireMicLease;
  const lease: typeof originalLease = async (owner, mode) => {
    trace("lease-acquire", { owner, mode });
    const handle = await originalLease.call(voice, owner, mode);
    trace("lease-result", { owner, mode, result: handle.result });
    return { ...handle, release: async () => { trace("lease-release", { owner, mode }); await handle.release(); } };
  };
  voice.acquireMicLease = lease;
  let last = "";
  const state = () => {
    const s = voice.store.getState(), value = { status: s.status, mic: s.mic, subscribed: s.subscribed, muted: s.muted };
    const key = JSON.stringify(value);
    if (key !== last) { last = key; trace("voice-state", value); }
  };
  state();
  const offVoice = voice.store.subscribe(state);
  let anchor: ReturnType<PlaybackSession["songAnchor"]> = null, offMove: (() => void) | undefined;
  const timeline = () => {
    const next = playback.songAnchor();
    if (anchor === next) return;
    offMove?.(); anchor = next;
    trace("anchor", { active: !!next, zero: next?.ctxTimeAt(0) });
    offMove = next?.onMove((deltaMs) => trace("anchor-move", { deltaMs, zero: next.ctxTimeAt(0) }));
  };
  timeline();
  const offPlayback = playback.store.subscribe(timeline);
  return () => {
    offMoveLog(); offVoice(); offPlayback(); offMove?.();
    if (registry.setReceiverTap === tap) registry.setReceiverTap = originalTap;
    if (voice.acquireMicLease === lease) voice.acquireMicLease = originalLease;
  };
}
