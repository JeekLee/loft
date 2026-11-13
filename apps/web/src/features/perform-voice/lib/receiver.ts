import type { PerformMarginReport } from "@loft/protocol";

import type { ListenerAlignment } from "@/entities/perform";
import type { EncodedAudioHooks } from "@/entities/voice";
import { clientEnv } from "@/shared/config/client-env";
import { keepAudioClockAlive, sharedAudio, type SharedAudio, type SongAnchor } from "@/shared/lib/audio";
import { opusDecoderAdjustment } from "@/shared/lib/codec-delay";
import { read } from "@/shared/lib/perform-audio/opus-padding";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { PerformCleanupError, type CleanupFailure } from "../model/cleanup";
import { createMarginWindow, createReorderQueue } from "../model/receiver-state";
import { unwrapRtp } from "../model/timing";
import { createAlignedOwnership } from "./aligned-ownership";
import { attachPerformDebug } from "./debug";
import { decodePacket, opusWorkerDecoder, packetSamples, type Decoder } from "./codec";
import ringUrl from "./ring-worklet.js?url";
import type { PerformAudibility } from "./transport";

type Report = Omit<PerformMarginReport, "$typeName">;
export type PerformReceiverOptions = {
  hooks: EncodedAudioHooks; performerIdentity: string; itemId: string; anchor: SongAnchor;
  sendReport(report: Report): void;
  audibility: PerformAudibility;
  /** Ordinary LiveKit output stays connected; gain 0 only while this receiver owns aligned output. */
  setNetEqMuted(muted: boolean): void;
  audio?: SharedAudio;
  now?: () => number;
  onError?(error: unknown): void;
  onAlignment?(status: ListenerAlignment): void;
};
const modules = new WeakMap<AudioContext, Promise<void>>();
const reportTimes = new WeakMap<EncodedAudioHooks, number>();

export function startPerformReceiver(options: PerformReceiverOptions) {
  const audio = options.audio ?? sharedAudio, now = options.now ?? (() => performance.now());
  const margins = createMarginWindow(now());
  let attached = false, muted = false;
  let draining = false;
  let stopped = false, ring: AudioWorkletNode | null = null, decoder: Decoder | null = null;
  let offAnchor: (() => void) | undefined, offClock: (() => void) | undefined;
  let output: GainNode | null = null;
  const ownership = createAlignedOwnership(now, (aligned) => {
    if (output) output.gain.value = aligned && options.audibility.current() ? 1 : 0;
    muted = aligned; options.setNetEqMuted(aligned);
    if (!aligned) ring?.port.postMessage({ type: "clear" });
  }, (name) => recordClientEvent(name), options.onAlignment);
  let source: number | undefined;
  let reference: number | null = null, untagged = 0, decoded = 0;
  const metadata: { timestamp: number; sample: number; tolerance: number }[] = [];
  const drops = { unavailable: 0, stopped: 0, inaudible: 0, unmatched: 0, missingRtp: 0, invalidDuration: 0, backlog: 0, cleared: 0, decodeError: 0, outputError: 0, ringUnavailable: 0, reorder: 0 };
  let decoderResyncs = 0, decoderEpoch = 0;
  const clearMetadata = () => { drops.cleared += metadata.length; metadata.length = 0; };
  let offDebug: (() => void) | undefined;
  const cleanup = new Map<string, () => void>();
  const stop = () => {
    if (!stopped) {
      stopped = true;
      if (offDebug) cleanup.set("debug hook", offDebug);
      if (attached) cleanup.set("receiver hook", () => options.hooks.setReceiverTap(options.performerIdentity, "perform", null));
      if (timer !== undefined) clearInterval(timer);
      if (offAnchor) cleanup.set("anchor hook", offAnchor);
      if (offClock) cleanup.set("audio clock", offClock);
      if (offAudibility) cleanup.set("audibility hook", offAudibility);
      if (output) { const owned = output; cleanup.set("output gain", () => owned.disconnect()); }
      queue.clear(); clearMetadata();
      if (decoder && decoder.state !== "closed") { const owned = decoder; cleanup.set("decoder", () => owned.close()); }
      if (ring) {
        const owned = ring;
        cleanup.set("ring stop", () => owned.port.postMessage({ type: "stop" }));
        cleanup.set("ring disconnect", () => owned.disconnect());
        cleanup.set("ring port", () => { owned.port.onmessage = null; owned.port.close(); });
      }
      if (muted) cleanup.set("NetEq restore", () => options.setNetEqMuted(false));
    }
    const failures: CleanupFailure[] = [];
    for (const [resource, dispose] of cleanup) {
      try { dispose(); cleanup.delete(resource); }
      catch (error) { failures.push({ resource, error }); }
    }
    if (failures.length) {
      recordClientEvent("perform_receiver_cleanup_failed", { resources: failures.map((failure) => failure.resource).join(", ") });
      options.onError?.(new PerformCleanupError(failures));
    }
  };
  const fail = (error: unknown) => {
    stop(); recordClientEvent("perform_receiver_failed"); options.onAlignment?.("fallback"); options.onError?.(error);
  };
  const queue = createReorderQueue((packet) => {
    if (!decoder || stopped) { drops.unavailable++; return; }
    // WebCodecs preserves submission order, but may round output timestamps by a microsecond.
    const timestamp = Math.round(packet.rtp / 48000 * 1e6);
    if (metadata.length >= 128) { drops.backlog++; fail(new Error("PRF-decode: backlog")); return; }
    const entry = { timestamp, sample: packet.sample, tolerance: packet.duration / 48000 * 1e6 / 2 };
    metadata.push(entry);
    try { decodePacket(decoder, packet.data, packet.rtp); } catch (error) { drops.decodeError++; fail(error); }
  }, () => { drops.reorder++; });
  let audible = options.audibility.current();
  ownership.audible(audible);
  const offAudibility = options.audibility.subscribe(() => {
    const next = options.audibility.current();
    if (next === audible) return;
    audible = next; ownership.audible(audible);
    if (!audible) ring?.port.postMessage({ type: "clear" });
  });
  const timer = setInterval(() => {
    ownership.tick();
    if (!attached) return;
    queue.pump(now());
    const time = now();
    if (time - (reportTimes.get(options.hooks) ?? -Infinity) < 4000) return;
    const report = margins.poll(time);
    if (report && !stopped) {
      reportTimes.set(options.hooks, time);
      options.sendReport({ itemId: options.itemId, ...report });
    }
  }, 5);
  const ready = (async () => {
    if (!clientEnv.features.perform) { stop(); return false; }
    try {
      const ctx = audio.context();
      if (ctx.sampleRate !== 48000) throw new Error("PRF-audio: 48 kHz required");
      let loaded = modules.get(ctx);
      if (!loaded) {
        loaded = ctx.audioWorklet.addModule(ringUrl).catch((error: unknown) => { modules.delete(ctx); throw error; });
        modules.set(ctx, loaded);
      }
      const [, adjustment] = await Promise.all([loaded, opusDecoderAdjustment()]);
      if (stopped) return false;
      ring = new AudioWorkletNode(ctx, "loft-perform-ring", { numberOfInputs: 0, numberOfOutputs: 1, outputChannelCount: [1] });
      output = ctx.createGain(); ring.connect(output).connect(audio.master()); offClock = keepAudioClockAlive(ctx);
      output.gain.value = 0;
      ring.port.onmessage = ({ data }: MessageEvent<{ type?: string; frames: number; marginMs: number; chunks: number }>) => {
        if (stopped) return;
        if (data.type === "scheduled") ownership.scheduled(data.frames);
        else if (data.type === "played") ownership.played();
        else margins.add(data.marginMs, data.chunks);
      };
      offAnchor = options.anchor.onMove((deltaMs) => ring?.port.postMessage({ type: "move", frames: Math.round(deltaMs * 48) }));
      const installDecoder = () => { const epoch = ++decoderEpoch; decoder = opusWorkerDecoder((data) => {
        try {
          if (stopped || epoch !== decoderEpoch) { drops.stopped++; return; }
          let index = 0;
          const head = metadata[0];
          if (head && Math.abs(head.timestamp - data.timestamp) > head.tolerance) {
            decoderResyncs++;
            index = metadata.reduce((best, entry, i) => Math.abs(entry.timestamp - data.timestamp) < Math.abs(metadata[best]!.timestamp - data.timestamp) ? i : best, 0);
            console.debug("PRF-decode: metadata resync", { timestamp: data.timestamp, pending: metadata.length, index });
          }
          const entry = metadata.splice(index, 1)[0];
          if (!entry) { drops.unmatched++; return; }
          if (!options.audibility.current()) { drops.inaudible++; return; }
          if (!ring) { drops.ringUnavailable++; return; }
          const sample = entry.sample - adjustment;
          const pcm = new Float32Array(data.numberOfFrames);
          data.copyTo(pcm, { planeIndex: 0, format: "f32-planar" });
          ring?.port.postMessage({ type: "chunk", target: Math.round(options.anchor.ctxTimeAt(sample / 48) * 48000), pcm }, [pcm.buffer]);
          decoded++;
        } catch (error) { drops.outputError++; fail(error); }
        finally { data.close(); }
      }, (error) => { if (epoch === decoderEpoch) { drops.decodeError++; fail(error); } }); };
      installDecoder();
      attached = true;
      options.hooks.setReceiverTap(options.performerIdentity, "perform", (frame) => {
        if (stopped || draining) { drops.stopped++; return; }
        const data = new Uint8Array(frame.data).slice();
        const sample = read(data);
        // A-N1: never infer a position from older frames if the SFU stripped a stamp.
        if (sample === null) { untagged++; return; }
        const md = frame.getMetadata();
        if (source !== undefined && md.synchronizationSource !== undefined && source !== md.synchronizationSource) {
          queue.clear(); clearMetadata(); reference = null;
          if (decoder?.state !== "closed") decoder?.close();
          installDecoder();
        }
        source = md.synchronizationSource ?? source;
        const rtpValue = md.rtpTimestamp;
        if (rtpValue === undefined) { drops.missingRtp++; return; }
        const rtp = unwrapRtp(rtpValue, reference); reference = Math.max(reference ?? rtp, rtp);
        const duration = packetSamples(data);
        if (duration === 0) { drops.invalidDuration++; return; }
        queue.push({ rtp, sample, data, duration }, now()); queue.pump(now());
      }, () => fail(new Error("PRF encoded receiver failed")));
      return true;
    } catch (error) { fail(error); return false; }
  })();
  const stats = () => ({ ...margins.stats(), decoderThread: decoder?.thread ?? null, untagged, decoded, decoderResyncs, pendingMetadata: metadata.length, drops: { ...drops }, dropped: untagged + Object.values(drops).reduce((a, b) => a + b, 0), reorderWaitMs: queue.waitMs(), stopped });
  if (clientEnv.features.perform && !stopped) offDebug = attachPerformDebug("receiver", stats);
  return { ready, stop, stats, drain: () => {
    // Retain the ring/anchor and authorization subscription; only already received frames may drain.
    if (!attached) { stop(); return; }
    draining = true; ownership.drain();
    options.audibility.drain?.();
    if (attached) {
      options.hooks.setReceiverTap(options.performerIdentity, "perform", null);
      attached = false;
    }
  } };
}
