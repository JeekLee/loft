import type { AudioTrackPlayer, NowPlaying, PlaybackMedia, PlayerEvent } from "@/entities/playback";
import { createSongAnchor, keepAudioClockAlive, type ManagedSongAnchor, type SharedAudio, type SongAnchor } from "@/shared/lib/audio";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { splitMp3, type Mp3Frame } from "./mp3-frames";

/** Chromium's raw MPEG Layer III synthesis delay; measured by the F5 Chromium click test. */
export const MP3_DECODER_DELAY_SAMPLES = 529;
export function trimDecodedChunk(start: number, frames: number, delay: number, songSamples: number) {
  const from = Math.max(start, delay);
  const to = Math.min(start + frames, delay + songSamples);
  return { offset: from - start, length: Math.max(0, to - from), songSample: Math.max(0, from - delay) };
}

// Audio WebCodecs is not yet in TypeScript's DOM library. Keep the browser adapter's surface local and injectable.
export type DecodedAudio = {
  numberOfFrames: number; numberOfChannels: number; sampleRate: number;
  copyTo(destination: Float32Array, options: { planeIndex: number; format: "f32-planar" }): void;
  close(): void;
};
export type Mp3Decoder = {
  configure(config: { codec: string; sampleRate: number; numberOfChannels: number }): void;
  decode(chunk: unknown): void;
  flush(): Promise<void>;
  close(): void;
};
export type Mp3Codecs = {
  create(init: { output(data: DecodedAudio): void; error(error: unknown): void }): Mp3Decoder;
  chunk(data: Uint8Array, timestamp: number): unknown;
};
function browserCodecs(): Mp3Codecs {
  const api = globalThis as unknown as {
    AudioDecoder?: new (init: { output(data: DecodedAudio): void; error(error: unknown): void }) => Mp3Decoder;
    EncodedAudioChunk: new (init: { type: "key"; data: Uint8Array; timestamp: number }) => unknown;
  };
  if (!api.AudioDecoder) throw new Error("MP3 AudioDecoder unavailable");
  return { create: (init) => new api.AudioDecoder!(init),
    chunk: (data, timestamp) => new api.EncodedAudioChunk({ type: "key", data, timestamp }) };
}

export type PreciseMp3Player = AudioTrackPlayer & {
  prepare(np: NowPlaying, media: PlaybackMedia, delayMs?: number): void;
  anchor(): SongAnchor | null;
  alignmentAvailable(): boolean;
  onAlignmentChange(cb: (available: boolean) => void): () => void;
  refreshAnchor(): void;
  setDelay(delayMs: number): void;
};

/** Compressed file in memory (≤20 MB), decoded PCM only three seconds ahead. No second song clock. */
export function createPreciseMp3Player(options: {
  audio: SharedAudio; fallback: AudioTrackPlayer;
  now: () => number; performanceNow: () => number; clockOffset: () => number | null;
  codecs?: () => Mp3Codecs;
  fetchBytes?: (url: string, signal: AbortSignal) => Promise<ArrayBuffer>;
}): PreciseMp3Player {
  const { audio, fallback } = options;
  const events = new Set<(event: PlayerEvent) => void>();
  const alignmentListeners = new Set<(available: boolean) => void>();
  let anchor: ManagedSongAnchor | null = null;
  let media: PlaybackMedia | null = null;
  let decoder: Mp3Decoder | null = null;
  let controller: AbortController | null = null;
  let timer: ReturnType<typeof setInterval> | null = null;
  let fallbackStart: ReturnType<typeof setTimeout> | null = null;
  let offMove: (() => void) | null = null;
  let stopKeepAlive: (() => void) | null = null;
  let gain: GainNode | null = null;
  let analyser: AnalyserNode | null = null;
  let volume = 1;
  let generation = 0;
  let fallbackMode = false;
  let playing = false;
  let frames: Mp3Frame[] = [];
  let nextFrame = 0;
  let decodedSample = 0;
  let songSamples = 0;
  let delay = 0;
  let rate = 48000;
  let codecs: Mp3Codecs;
  let pending: { buffer: AudioBuffer; songMs: number }[] = [];
  const scheduled = new Set<{ source: AudioBufferSourceNode; buffer: AudioBuffer; songMs: number; when: number }>();
  const emit = (event: PlayerEvent) => events.forEach((cb) => cb(event));
  const aligned = (value: boolean) => alignmentListeners.forEach((cb) => cb(value));
  const clearSources = () => {
    scheduled.forEach(({ source }) => { source.stop(); source.disconnect(); });
    scheduled.clear();
  };
  const schedule = (buffer: AudioBuffer, songMs: number) => {
    const ctx = audio.context();
    const when = anchor!.ctxTimeAt(songMs);
    const offset = Math.max(0, ctx.currentTime - when);
    if (offset >= buffer.duration) return;
    const source = ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(gain!);
    const entry = { source, buffer, songMs, when };
    scheduled.add(entry);
    source.onended = () => { scheduled.delete(entry); source.disconnect(); };
    source.start(Math.max(ctx.currentTime, when), offset);
  };
  const rebaseFuture = () => {
    const ctx = audio.context();
    // Preserve the chunk already sounding. Rebase future chunks together with F7's ring.
    for (const entry of [...scheduled]) {
      if (entry.when <= ctx.currentTime) continue;
      entry.source.stop(); entry.source.disconnect(); scheduled.delete(entry);
      schedule(entry.buffer, entry.songMs);
    }
  };
  const pump = () => {
    if (!playing || fallbackMode || !decoder || !anchor) return;
    anchor.refresh();
    pending.forEach(({ buffer, songMs }) => schedule(buffer, songMs));
    pending = [];
    const aheadMs = anchor.songPosAt(audio.context().currentTime + 3);
    try {
      while (nextFrame < frames.length && (frames[nextFrame]!.sample - delay) / rate * 1000 < aheadMs) {
        const frame = frames[nextFrame++]!;
        decoder.decode(codecs.chunk(frame.data, Math.round(frame.sample / rate * 1e6)));
      }
      if (nextFrame === frames.length) {
        // Flush once, including the decoder's last delayed output.
        nextFrame++;
        const mine = generation;
        void decoder.flush().catch((error: unknown) => { if (mine === generation) fail(error); });
      }
    } catch (error) { fail(error); }
  };
  const fail = (error: unknown) => {
    if (fallbackMode) return;
    fallbackMode = true;
    if (timer) clearInterval(timer);
    timer = null;
    clearSources();
    pending = [];
    try { decoder?.close(); } catch { /* already closed after codec error */ }
    decoder = null;
    aligned(false);
    recordClientEvent("playback_precise_fallback", { reason: String(error) });
    console.warn("Precise MP3 playback failed; using media element", error);
    if (media) {
      fallback.load(media.audioUrl, Math.max(0, anchor?.songPosAt(audio.context().currentTime) ?? 0));
      fallback.setVolume(volume);
      if (playing) {
        const waitMs = Math.max(0, -anchor!.songPosAt(audio.context().currentTime));
        if (waitMs === 0) fallback.play();
        else fallbackStart = setTimeout(() => { fallbackStart = null; fallback.play(); }, waitMs);
      }
    }
  };
  const stop = () => {
    generation++;
    playing = false;
    if (fallbackStart) clearTimeout(fallbackStart);
    fallbackStart = null;
    controller?.abort(); controller = null;
    if (timer) clearInterval(timer);
    timer = null;
    clearSources();
    try { decoder?.close(); } catch { /* codec may already be closed */ }
    decoder = null;
    offMove?.(); offMove = null;
    stopKeepAlive?.(); stopKeepAlive = null;
    frames = []; pending = [];
    fallback.stop();
    anchor = null;
    aligned(false);
  };
  const offFallback = fallback.onEvent((event) => { if (fallbackMode) emit(event); });
  return {
    prepare(np, value, delayMs = np.delayMs) {
      stop();
      media = value;
      fallbackMode = false;
      const ctx = audio.context();
      stopKeepAlive = keepAudioClockAlive(ctx);
      anchor = createSongAnchor({ context: ctx, now: options.now, performanceNow: options.performanceNow,
        clockOffset: options.clockOffset, startedAtServerMs: np.startedAtServerMs, delayMs });
      offMove = anchor.onMove(rebaseFuture);
    },
    load(src) {
      if (!anchor || !media) throw new Error("prepare must precede load");
      const mine = generation;
      gain ??= audio.context().createGain();
      gain.gain.value = volume;
      gain.disconnect(); gain.connect(audio.master());
      analyser ??= audio.context().createAnalyser();
      gain.connect(analyser);
      controller = new AbortController();
      const fetchBytes = options.fetchBytes ?? (async (url, signal) => {
        const response = await fetch(url, { signal });
        if (!response.ok) throw new Error(`MP3 fetch: ${response.status}`);
        const bytes = await response.arrayBuffer();
        if (bytes.byteLength > 20 * 1024 * 1024) throw new Error("MP3 exceeds 20 MB");
        return bytes;
      });
      void fetchBytes(src, controller.signal).then((bytes) => {
        if (mine !== generation) return;
        frames = splitMp3(new Uint8Array(bytes));
        rate = frames[0]!.sampleRate;
        if (frames.some((frame) => frame.sampleRate !== rate)) throw new Error("MP3 sample rate changed");
        delay = (media!.encoderDelaySamples ?? 576) + MP3_DECODER_DELAY_SAMPLES;
        const last = frames.at(-1)!;
        songSamples = last.sample + last.samples - (media!.encoderDelaySamples ?? 576) - (media!.encoderPaddingSamples ?? 0);
        nextFrame = 0; decodedSample = 0;
        codecs = (options.codecs ?? browserCodecs)();
        decoder = codecs.create({
          output(data) {
            try {
              if (mine !== generation || fallbackMode) return;
              const part = trimDecodedChunk(decodedSample, data.numberOfFrames, delay, songSamples);
              decodedSample += data.numberOfFrames;
              if (part.length === 0 || (part.songSample + part.length) / data.sampleRate * 1000 <= anchor!.songPosAt(audio.context().currentTime)) return;
              const buffer = audio.context().createBuffer(data.numberOfChannels, part.length, data.sampleRate);
              for (let channel = 0; channel < data.numberOfChannels; channel++) {
                const plane = new Float32Array(data.numberOfFrames);
                data.copyTo(plane, { planeIndex: channel, format: "f32-planar" });
                buffer.copyToChannel(plane.subarray(part.offset, part.offset + part.length), channel);
              }
              const songMs = part.songSample / data.sampleRate * 1000;
              if (playing) schedule(buffer, songMs); else pending.push({ buffer, songMs });
            } catch (error) { if (mine === generation) fail(error); }
            finally { data.close(); }
          },
          error(error) { if (mine === generation) fail(error); },
        });
        decoder.configure({ codec: "mp3", sampleRate: rate, numberOfChannels: (frames[0]!.data[3]! >> 6) === 3 ? 1 : 2 });
        aligned(true);
        timer = setInterval(pump, 100);
        pump();
      }).catch((error: unknown) => { if (mine === generation) fail(error); });
    },
    play() {
      playing = true;
      if (fallbackMode) { fallback.play(); return; }
      const mine = generation;
      const resumed = audio.resume();
      // Chromium may keep resume() pending, rather than rejecting it, until the next user gesture.
      void Promise.resolve().then(() => {
        if (mine === generation && !audio.isRunning()) emit("blocked");
      });
      void resumed.then(() => {
        if (mine !== generation) return;
        anchor?.refresh();
        if (!audio.isRunning()) { emit("blocked"); return; }
        pump(); emit("playing");
      }, () => { if (mine === generation) emit("blocked"); });
    },
    seek(ms) {
      if (fallbackMode) { fallback.seek(ms); return; }
      // Server timeline remains authoritative. Already-decoded chunks are repositioned, not given another clock.
      anchor?.refresh();
      rebaseFuture();
    },
    positionMs: () => fallbackMode ? fallback.positionMs() : playing && audio.isRunning() && anchor ? anchor.songPosAt(audio.context().currentTime) : null,
    setVolume(value) { volume = value; if (gain) gain.gain.value = value; fallback.setVolume(value); },
    stop,
    analyser: () => fallbackMode ? fallback.analyser() : analyser,
    onEvent(cb) { events.add(cb); return () => { events.delete(cb); }; },
    anchor: () => anchor,
    alignmentAvailable: () => anchor !== null && decoder !== null && !fallbackMode,
    onAlignmentChange(cb) { alignmentListeners.add(cb); return () => { alignmentListeners.delete(cb); }; },
    refreshAnchor: () => anchor?.refresh(),
    setDelay: (delayMs) => anchor?.setDelay(delayMs),
    dispose() { stop(); offFallback(); gain?.disconnect(); analyser?.disconnect(); fallback.dispose(); events.clear(); alignmentListeners.clear(); },
  };
}
