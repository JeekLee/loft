import type { PlaybackSession } from "@/entities/playback";
import type { Voice } from "@/entities/voice";
import { IS_PRODUCTION_BUILD } from "@/shared/config/client-env";
import { sharedAudio } from "@/shared/lib/audio";
import { read } from "@/shared/lib/perform-audio/opus-padding";

type Trace = (type: string, data: Record<string, unknown>) => void;
/** Optional test observer; never touches packet bytes, permissions, clocks or production builds. */
export function installPerformTrace(playback: PlaybackSession, voice: Voice | null) {
  if (IS_PRODUCTION_BUILD) return () => {};
  const trace = (globalThis as { __loftTraceEvent?: Trace }).__loftTraceEvent;
  if (!trace || !voice) return () => {};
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
    offVoice(); offPlayback(); offMove?.();
    if (registry.setReceiverTap === tap) registry.setReceiverTap = originalTap;
    if (voice.acquireMicLease === lease) voice.acquireMicLease = originalLease;
  };
}
