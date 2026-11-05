import type { PerformMarginReport } from "@loft/protocol";

import type { EncodedAudioHooks } from "@/entities/voice";
import { clientEnv } from "@/shared/config/client-env";
import { keepAudioClockAlive, sharedAudio, type SharedAudio, type SongAnchor } from "@/shared/lib/audio";
import { read } from "@/shared/lib/perform-audio/opus-padding";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { PerformCleanupError, type CleanupFailure } from "../model/cleanup";
import { createMarginWindow, createReorderQueue } from "../model/receiver-state";
import { unwrapRtp } from "../model/timing";
import { attachPerformDebug } from "./debug";
import { decodePacket, opusDecoder, packetSamples, type Decoder } from "./codec";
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
};
const modules = new WeakMap<AudioContext, Promise<void>>();
const reportTimes = new WeakMap<EncodedAudioHooks, number>();

export function startPerformReceiver(options: PerformReceiverOptions) {
  const audio = options.audio ?? sharedAudio, now = options.now ?? (() => performance.now());
  const margins = createMarginWindow(now());
  let attached = false, muted = false;
  let stopped = false, ring: AudioWorkletNode | null = null, decoder: Decoder | null = null;
  let offAnchor: (() => void) | undefined, offClock: (() => void) | undefined, offAudibility: (() => void) | undefined;
  let output: GainNode | null = null;
  let timer: ReturnType<typeof setInterval> | undefined;
  let source: number | undefined;
  let reference: number | null = null, untagged = 0, decoded = 0;
  const metadata = new Map<number, number>();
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
      queue.clear(); metadata.clear();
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
    stop(); recordClientEvent("perform_receiver_failed"); options.onError?.(error);
  };
  const queue = createReorderQueue((packet) => {
    if (!decoder || stopped) return;
    // Timestamp-keyed metadata remains correct even when decoder output is asynchronous.
    const timestamp = Math.round(packet.rtp / 48000 * 1e6);
    if (metadata.size >= 128) { fail(new Error("PRF-decode: backlog")); return; }
    metadata.set(timestamp, packet.sample);
    try { decodePacket(decoder, packet.data, packet.rtp); } catch (error) { fail(error); }
  });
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
      await loaded;
      if (stopped) return false;
      ring = new AudioWorkletNode(ctx, "loft-perform-ring", { numberOfInputs: 0, numberOfOutputs: 1, outputChannelCount: [1] });
      output = ctx.createGain(); ring.connect(output).connect(audio.master()); offClock = keepAudioClockAlive(ctx);
      let audible = options.audibility.current(); output.gain.value = audible ? 1 : 0;
      offAudibility = options.audibility.subscribe(() => {
        const next = options.audibility.current();
        if (next === audible) return;
        audible = next; if (output) output.gain.value = audible ? 1 : 0;
        if (!audible) ring?.port.postMessage({ type: "clear" });
      });
      ring.port.onmessage = ({ data }: MessageEvent<{ marginMs: number; chunks: number }>) => {
        if (!stopped) margins.add(data.marginMs, data.chunks);
      };
      offAnchor = options.anchor.onMove((deltaMs) => ring?.port.postMessage({ type: "move", frames: Math.round(deltaMs * 48) }));
      const installDecoder = () => { decoder = opusDecoder((data) => {
        try {
          const sample = metadata.get(data.timestamp); metadata.delete(data.timestamp);
          if (stopped || !options.audibility.current()) return;
          if (sample === undefined) return;
          const pcm = new Float32Array(data.numberOfFrames);
          data.copyTo(pcm, { planeIndex: 0, format: "f32-planar" });
          ring?.port.postMessage({ type: "chunk", target: Math.round(options.anchor.ctxTimeAt(sample / 48) * 48000), pcm }, [pcm.buffer]);
          decoded++;
        } finally { data.close(); }
      }, fail); };
      installDecoder();
      attached = true;
      options.hooks.setReceiverTap(options.performerIdentity, "perform", (frame) => {
        if (stopped) return;
        const data = new Uint8Array(frame.data).slice();
        const sample = read(data);
        // A-N1: never infer a position from older frames if the SFU stripped a stamp.
        if (sample === null) { untagged++; return; }
        const md = frame.getMetadata();
        if (source !== undefined && md.synchronizationSource !== undefined && source !== md.synchronizationSource) {
          queue.clear(); metadata.clear(); reference = null;
          if (decoder?.state !== "closed") decoder?.close();
          installDecoder();
        }
        source = md.synchronizationSource ?? source;
        const rtpValue = md.rtpTimestamp;
        if (rtpValue === undefined) return;
        const rtp = unwrapRtp(rtpValue, reference); reference = Math.max(reference ?? rtp, rtp);
        const duration = packetSamples(data);
        if (duration === 0) return;
        queue.push({ rtp, sample, data, duration }, now()); queue.pump(now());
      });
      muted = true; options.setNetEqMuted(true);
      timer = setInterval(() => {
        queue.pump(now());
        const time = now();
        if (time - (reportTimes.get(options.hooks) ?? -Infinity) < 4000) return;
        const report = margins.poll(time);
        if (report && !stopped) {
          reportTimes.set(options.hooks, time);
          options.sendReport({ itemId: options.itemId, ...report });
        }
      }, 5);
      return true;
    } catch (error) { fail(error); return false; }
  })();
  const stats = () => ({ ...margins.stats(), untagged, decoded, reorderWaitMs: queue.waitMs(), stopped });
  if (clientEnv.features.perform && !stopped) offDebug = attachPerformDebug("receiver", stats);
  return { ready, stop, stats };
}
