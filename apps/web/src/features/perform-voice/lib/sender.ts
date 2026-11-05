import { openMicrophoneStream } from "@/entities/voice";
import { clientEnv } from "@/shared/config/client-env";
import { keepAudioClockAlive, sharedAudio, type SharedAudio, type SongAnchor } from "@/shared/lib/audio";
import { stamp } from "@/shared/lib/perform-audio/opus-padding";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { captureSongSample, findMarker, markerTone, RATE, unwrapRtp } from "../model/timing";
import { attachPerformDebug } from "./debug";
import { decodePacket, opusDecoder, type Decoder } from "./codec";
import type { PerformVoiceTransport } from "./transport";

export type PerformSenderOptions = {
  transport: PerformVoiceTransport; anchor0: SongAnchor; calibratedLatencyMs: number; deviceId?: string | null;
  audio?: SharedAudio;
  /** Inject an unpublished input stream for deterministic graph tests. Ownership transfers to this sender. */
  openMicrophone?: typeof openMicrophoneStream;
  /** Test injection at the captured-mic context boundary (avoids a second synthetic stream loop). */
  createInput?: (context: AudioContext, stream: MediaStream) => AudioNode;
  onError?(error: unknown): void;
};

/** One processed mono track. Before K-lock only unstamped pre-roll flows through ordinary NetEq. */
export function startPerformSender(options: PerformSenderOptions) {
  const audio = options.audio ?? sharedAudio;
  let attached = false;
  let stopped = false, stream: MediaStream | null = null, input: AudioNode | null = null;
  let destination: MediaStreamAudioDestinationNode | null = null, micGain: GainNode | null = null;
  let noise: ConstantSourceNode | null = null, offClock: (() => void) | undefined, offReconnect: (() => void) | undefined;
  let mic: ReturnType<PerformVoiceTransport["suspendMicrophone"]> | undefined;
  const publications = new Set<() => Promise<void>>();
  const pendingPublications = new Set<Promise<void>>();
  let decoder: Decoder | null = null, timeout: ReturnType<typeof setTimeout> | undefined;
  let reference: number | null = null, K: number | null = null, stamped = 0;
  let markerFrames: number[] = [], markers: AudioBufferSourceNode[] = [];
  let history: { rtp: number; pcm: Float32Array<ArrayBuffer> }[] = [];
  let lockedResolve: (value: boolean) => void = () => {};
  const locked = new Promise<boolean>((resolve) => { lockedResolve = resolve; });
  const clearMarkers = () => {
    for (const marker of markers) { try { marker.stop(); } catch { /* Ended. */ } marker.disconnect(); }
    markers = [];
  };
  let offDebug: (() => void) | undefined;
  let cleanupDone: Promise<void> | undefined;
  const stop = () => {
    if (stopped) return cleanupDone ?? Promise.resolve();
    offDebug?.();
    stopped = true; lockedResolve(false);
    if (attached) options.transport.hooks.setSenderTransform("perform", null);
    if (timeout !== undefined) clearTimeout(timeout);
    offReconnect?.(); clearMarkers(); offClock?.();
    if (decoder?.state !== "closed") decoder?.close(); decoder = null; history = [];
    input?.disconnect(); micGain?.disconnect(); noise?.stop(); noise?.disconnect();
    for (const track of stream?.getTracks() ?? []) track.stop(); stream = null;
    for (const track of destination?.stream.getTracks() ?? []) track.stop(); destination?.disconnect();
    // Unpublish completes before the baseline mic is restored, including stop during pending publish.
    cleanupDone = Promise.allSettled([...pendingPublications, ...[...publications].map((cleanup) => cleanup())]).then(() => mic?.restore()).catch((error: unknown) => {
      recordClientEvent("perform_sender_restore_failed");
      options.onError?.(error);
    });
    return cleanupDone;
  };
  const fail = (error: unknown) => { stop(); recordClientEvent("perform_sender_failed"); options.onError?.(error); };
  const resetLock = () => {
    if (stopped || !destination || !micGain) return;
    const ctx = audio.context();
    K = null; reference = null; history = []; markerFrames = []; clearMarkers();
    if (decoder?.state !== "closed") decoder?.close();
    micGain.gain.value = 0; // microphone cannot confuse the calibration markers
    decoder = opusDecoder((data) => {
      try {
        if (stopped || K !== null) return;
        const pcm = new Float32Array(data.numberOfFrames);
        data.copyTo(pcm, { planeIndex: 0, format: "f32-planar" });
        history.push({ rtp: Math.round(data.timestamp * RATE / 1e6), pcm });
        if (history.length > 100) history.shift();
        if (markerFrames.length !== 2 || ctx.currentTime < markerFrames[1]! / RATE + 0.15) return;
        const first = history[0]!.rtp, last = history[history.length - 1]!;
        const end = last.rtp + last.pcm.length;
        if (end - first > RATE * 2) return;
        const joined = new Float32Array(end - first);
        for (const chunk of history) joined.set(chunk.pcm, chunk.rtp - first);
        const found = [1000, 1600].map((frequency) => findMarker(joined, frequency));
        if (!found[0] || !found[1]) return;
        const offsets = found.map((m, i) => first + m!.offset - markerFrames[i]!);
        if (Math.abs(offsets[0]! - offsets[1]!) > 96) return;
        K = Math.round((offsets[0]! + offsets[1]!) / 2);
        micGain!.gain.value = 1;
        if (timeout !== undefined) clearTimeout(timeout);
        history = []; lockedResolve(true);
      } finally { data.close(); }
    }, fail);
    for (const [i, frequency] of [1000, 1600].entries()) {
      const tone = markerTone(frequency), frame = Math.round((ctx.currentTime + 0.15 + i * 0.3) * RATE);
      const buffer = ctx.createBuffer(1, tone.length, RATE); buffer.copyToChannel(tone, 0);
      const source = ctx.createBufferSource(); source.buffer = buffer; source.connect(destination); source.start(frame / RATE);
      markers.push(source); markerFrames.push(frame);
    }
    if (timeout !== undefined) clearTimeout(timeout);
    timeout = setTimeout(() => fail(new Error("PRF-lock: markers not detected")), 5000);
  };
  const ready = (async () => {
    if (!clientEnv.features.perform) { stop(); return false; }
    try {
      if (!Number.isFinite(options.calibratedLatencyMs) || options.calibratedLatencyMs < 0) throw new Error("PRF-latency: invalid calibration");
      const ctx = audio.context();
      if (ctx.sampleRate !== RATE) throw new Error("PRF-audio: 48 kHz required");
      mic = options.transport.suspendMicrophone(); await mic.ready;
      if (stopped) return false;
      const acquired = await (options.openMicrophone ?? openMicrophoneStream)({
        ...(options.deviceId ? { deviceId: { exact: options.deviceId } } : {}),
        echoCancellation: false, noiseSuppression: false, autoGainControl: false,
      });
      if (stopped) { for (const track of acquired.getTracks()) track.stop(); return false; }
      stream = acquired;
      input = options.createInput ? options.createInput(ctx, stream) : ctx.createMediaStreamSource(stream); micGain = ctx.createGain(); micGain.gain.value = 0;
      destination = ctx.createMediaStreamDestination(); destination.channelCount = 1; input.connect(micGain).connect(destination);
      noise = ctx.createConstantSource(); noise.offset.value = 1e-6; noise.connect(destination); noise.start();
      offClock = keepAudioClockAlive(ctx);
      attached = true;
      options.transport.hooks.setSenderTransform("perform", (frame) => {
        if (stopped) return;
        const value = frame.getMetadata().rtpTimestamp;
        if (value === undefined) return;
        const rtp = unwrapRtp(value, reference); reference = rtp;
        const data = new Uint8Array(frame.data).slice();
        if (K === null && decoder) {
          try { decodePacket(decoder, data, rtp); } catch (error) { fail(error); }
        }
        if (K !== null) {
          const sample = captureSongSample(options.anchor0, (rtp - K) / RATE, options.calibratedLatencyMs);
          if (sample !== null) { frame.data = stamp(data, sample).slice().buffer; stamped++; }
        }
      });
      const publish = async () => {
        const cleanup = await options.transport.publishTrack(destination!.stream.getAudioTracks()[0]!);
        if (stopped) { await cleanup(); return; }
        publications.add(cleanup); resetLock();
      };
      const publishing = publish(); pendingPublications.add(publishing);
      await publishing; pendingPublications.delete(publishing);
      if (stopped) return false;
      offReconnect = options.transport.onReconnect?.(() => {
        K = null;
        const reconnecting = publish(); pendingPublications.add(reconnecting);
        void reconnecting.catch(fail).finally(() => pendingPublications.delete(reconnecting));
      });
      return await locked;
    } catch (error) { fail(error); return false; }
  })();
  const stats = () => ({ locked: K !== null, k: K, stamped, stopped });
  if (clientEnv.features.perform && !stopped) offDebug = attachPerformDebug("sender", stats);
  return { ready, stop, stats };
}
