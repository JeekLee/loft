import type { AudioTrackPlayer, NowPlaying, PlaybackMedia, PlayerEvent } from "@/entities/playback";
import { createSongAnchor, keepAudioClockAlive, type ManagedSongAnchor, outputClock, type SharedAudio, type SongAnchor } from "@/shared/lib/audio";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { createAudioDecoder } from "@/shared/lib/webcodecs";

import { mp3DecoderDelay, MP3_DECODER_DELAY_SAMPLES } from "./mp3-delay";
import { splitMp3, type Mp3Frame } from "./mp3-frames";

export { MP3_DECODER_DELAY_SAMPLES } from "./mp3-delay";
export function trimDecodedChunk(start: number, frames: number, delay: number, songSamples: number) {
  const from = Math.max(start, delay);
  const to = Math.min(start + frames, delay + songSamples);
  return { offset: from - start, length: Math.max(0, to - from), songSample: Math.max(0, from - delay) };
}

// Audio WebCodecs is not yet in TypeScript's DOM library. Keep the browser adapter's surface local and injectable.
export type DecodedAudio = {
  numberOfFrames: number; numberOfChannels: number; sampleRate: number; timestamp?: number;
  copyTo(destination: Float32Array, options: { planeIndex: number; format: "f32-planar" }): void;
  close(): void;
};
export type Mp3Decoder = {
  /** Where decoding runs: "worker", or "main" after the recorded fallback (M21 P3). */
  readonly thread?: string;
  configure(config: { codec: string; sampleRate: number; numberOfChannels: number }): void;
  decode(chunk: unknown): void;
  flush(): Promise<void>;
  close(): void;
};
export type Mp3Codecs = {
  create(init: { output(data: DecodedAudio): void; error(error: unknown): void }): Mp3Decoder;
  chunk(data: Uint8Array, timestamp: number): unknown;
};
type Packet = { data: Uint8Array; timestamp: number };
/**
 * The browser decoder runs in a dedicated worker (M21 P3, ADR-0017; shared/lib/webcodecs), falling back to this
 * thread only where a worker has no AudioDecoder: on a busy main thread a main-thread decoder falls below real time.
 */
function browserCodecs(): Mp3Codecs {
  return {
    create: (init) => {
      const decoder = createAudioDecoder(init);
      return { get thread() { return decoder.thread; }, configure: (config) => decoder.configure(config), decode: (chunk) => { const { data, timestamp } = chunk as Packet; decoder.decode(data, timestamp); },
        flush: () => decoder.flush(), close: () => decoder.close() };
    },
    chunk: (data, timestamp): Packet => ({ data, timestamp }),
  };
}

export type PreciseMp3Player = AudioTrackPlayer & {
  prepare(np: NowPlaying, media: PlaybackMedia, delayMs?: number): void;
  anchor(): SongAnchor | null;
  prepareAnchor(np: NowPlaying, delayMs: number): SongAnchor | null;
  isAudible(): boolean;
  onAudibilityChange(cb: (audible: boolean) => void): () => void;
  usingFallback(): boolean;
  decoderThread(): string | null;
  alignmentAvailable(): boolean;
  onAlignmentChange(cb: (available: boolean) => void): () => void;
  refreshAnchor(reason?: "visible"): void;
  setDelay(delayMs: number): void;
};

/** Compressed file in memory (≤20 MB), decoded PCM only three seconds ahead. No second song clock. */
export function createPreciseMp3Player(options: {
  audio: SharedAudio; fallback: AudioTrackPlayer;
  now: () => number; performanceNow: () => number; clockOffset: () => number | null;
  codecs?: () => Mp3Codecs;
  decoderDelay?: (sampleRate: number) => Promise<number>;
  fetchBytes?: (url: string, signal: AbortSignal) => Promise<ArrayBuffer>;
}): PreciseMp3Player {
  const { audio, fallback } = options;
  const events = new Set<(event: PlayerEvent, positionMs?: number) => void>();
  const audibilityListeners = new Set<(audible: boolean) => void>();
  let audible = false;
  const setAudible = (value: boolean) => {
    if (audible === value) return;
    audible = value; audibilityListeners.forEach(cb => cb(value));
  };
  const alignmentListeners = new Set<(available: boolean) => void>();
  let anchor: ManagedSongAnchor | null = null;
  const anchors = new Map<string, ManagedSongAnchor>();
  let calibrated = !!options.codecs && !options.decoderDelay;
  let preparation: { np: NowPlaying; delayMs: number } | null = null;
  const prepareAnchor = (np: NowPlaying, delayMs: number) => {
    if (!calibrated) return null;
    const key = `${np.item.itemId}@${np.startedAtServerMs}`;
    let mapping = anchors.get(key);
    if (!mapping) {
      mapping = createSongAnchor({ context: outputClock(audio.context(), options.performanceNow), now: options.now, performanceNow: options.performanceNow,
        clockOffset: options.clockOffset, startedAtServerMs: np.startedAtServerMs, delayMs });
      anchors.set(key, mapping);
      // Only an outgoing and an incoming song can own aligned audio simultaneously.
      for (const [oldKey, old] of anchors) if (anchors.size > 2 && old !== anchor && oldKey !== key) anchors.delete(oldKey);
    }
    return mapping;
  };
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
  let decoderEpoch = 0;
  let expectedDurationMs = 0;
  let fallbackMode = false;
  let playing = false;
  let frames: Mp3Frame[] = [];
  let nextFrame = 0;
  let decodedSample = 0;
  let decodedOutputFrames = 0;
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
    if (playing && audio.isRunning() && anchor!.songPosAt(ctx.currentTime) >= 0) setAudible(true);
  };
  const realignDecoder = () => {
    if (fallbackMode || frames.length === 0) return;
    clearSources();
    pending = [];
    const epoch = ++decoderEpoch;
    try {
      const mine = generation;
      try { decoder?.close(); } catch { /* an errored decoder may already be closed */ }
      const targetSample = Math.max(0, anchor!.songPosAt(audio.context().currentTime)) / 1000 * rate + delay;
      let targetFrame = 0;
      while (targetFrame + 1 < frames.length && frames[targetFrame + 1]!.sample <= targetSample) targetFrame++;
      // Layer III main_data_begin reaches 511 bytes; twelve earlier frames also prime the synthesis filter.
      nextFrame = Math.max(0, targetFrame - 12);
      decodedSample = frames[nextFrame]!.sample;
      decodedOutputFrames = 0;
      decoder = codecs.create({
        output(data) {
          try {
            if (mine !== generation || epoch !== decoderEpoch || fallbackMode) return;
            decodedOutputFrames += data.numberOfFrames;
            const start = data.timestamp === undefined ? decodedSample : Math.round(data.timestamp * rate / 1e6);
            const part = trimDecodedChunk(start, data.numberOfFrames, delay, songSamples);
            decodedSample = start + data.numberOfFrames;
            if (part.length === 0 || (part.songSample + part.length) / data.sampleRate * 1000 <= anchor!.songPosAt(audio.context().currentTime)) return;
            const buffer = audio.context().createBuffer(data.numberOfChannels, part.length, data.sampleRate);
            for (let channel = 0; channel < data.numberOfChannels; channel++) {
              const plane = new Float32Array(data.numberOfFrames);
              data.copyTo(plane, { planeIndex: channel, format: "f32-planar" });
              buffer.copyToChannel(plane.subarray(part.offset, part.offset + part.length), channel);
            }
            const songMs = part.songSample / data.sampleRate * 1000;
            if (playing) schedule(buffer, songMs); else pending.push({ buffer, songMs });
          } catch (error) { if (mine === generation && epoch === decoderEpoch) fail(error); }
          finally { data.close(); }
        },
        error(error) { if (mine === generation && epoch === decoderEpoch) fail(error); },
      });
      decoder.configure({ codec: "mp3", sampleRate: rate, numberOfChannels: (frames[0]!.data[3]! >> 6) === 3 ? 1 : 2 });
      if (!fallbackMode) aligned(true);
    } catch (error) { fail(error); }
  };
  const pump = () => {
    if (!playing || fallbackMode || !decoder || !anchor) return;
    anchor.refresh();
    if (scheduled.size > 0 && audio.isRunning() && anchor.songPosAt(audio.context().currentTime) >= 0) setAudible(true);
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
        const epoch = decoderEpoch;
        void decoder.flush().then(() => {
          if (mine === generation && epoch === decoderEpoch && (decodedOutputFrames === 0 || decodedSample < frames.at(-1)!.sample + frames.at(-1)!.samples)) {
            fail(new Error("MP3 decoder returned a short stream"));
          }
        }).catch((error: unknown) => { if (mine === generation && epoch === decoderEpoch) fail(error); });
      }
    } catch (error) { fail(error); }
  };
  const startFallbackAtDeadline = () => {
    if (fallbackStart !== null) clearTimeout(fallbackStart);
    fallbackStart = null;
    if (!playing || !fallbackMode || (!anchor && !preparation)) return;
    // Recheck the authoritative output clock on every attempt, including after gesture resume.
    const position = anchor ? anchor.songPosAt(audio.context().currentTime)
      : options.now() + (options.clockOffset() ?? 0) - preparation!.np.startedAtServerMs - preparation!.delayMs;
    if (position < 0) {
      fallbackStart = setTimeout(() => {
        fallbackStart = null;
        startFallbackAtDeadline();
      }, -position);
      return;
    }
    fallback.seek(position);
    fallback.play();
  };
  const fail = (error: unknown) => {
    if (fallbackMode) return;
    fallbackMode = true;
    setAudible(false);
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
      startFallbackAtDeadline();
    }
  };
  const stop = () => {
    generation++;
    decoderEpoch++;
    playing = false;
    setAudible(false);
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
    anchor = null; preparation = null;
    aligned(false);
  };
  const offFallback = fallback.onEvent((event, position) => {
    if (!fallbackMode) return;
    if (event === "playing") setAudible(true);
    else if (event !== "seeked") setAudible(false);
    events.forEach(cb => cb(event, position));
  });
  const establishAnchor = () => {
    if (!preparation) return;
    calibrated = true;
    stopKeepAlive = keepAudioClockAlive(audio.context());
    anchor = prepareAnchor(preparation.np, preparation.delayMs)!;
    anchor.setDelay(preparation.delayMs);
    offMove = anchor.onMove(() => {
      if (fallbackMode) { startFallbackAtDeadline(); return; }
      if (decoder) { realignDecoder(); pump(); }
    });
  };
  return {
    prepareAnchor,
    prepare(np, value, delayMs = np.delayMs) {
      stop();
      media = value;
      expectedDurationMs = np.item.durationMs;
      fallbackMode = false;
      preparation = { np, delayMs };
      // Injected adapters have no native probe; native anchors are established in
      // load only after the bounded cached calibration has settled.
      if (options.codecs && !options.decoderDelay) establishAnchor();
    },
    load(src) {
      if (!preparation || !media) throw new Error("prepare must precede load");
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
      void fetchBytes(src, controller.signal).then(async (bytes) => {
        if (mine !== generation) return;
        frames = splitMp3(new Uint8Array(bytes));
        rate = frames[0]!.sampleRate;
        if (frames.some((frame) => frame.sampleRate !== rate)) throw new Error("MP3 sample rate changed");
        const decoderDelay = options.decoderDelay ? await options.decoderDelay(rate) : options.codecs ? MP3_DECODER_DELAY_SAMPLES : await mp3DecoderDelay(rate);
        if (mine !== generation) return;
        if (!anchor) establishAnchor();
        delay = (media!.encoderDelaySamples ?? 576) + decoderDelay;
        const last = frames.at(-1)!;
        songSamples = last.sample + last.samples - (media!.encoderDelaySamples ?? 576) - (media!.encoderPaddingSamples ?? 0);
        const encodedDurationMs = (last.sample + last.samples) / rate * 1000;
        if (songSamples <= 0 || encodedDurationMs + 1 < expectedDurationMs) {
          throw new Error("MP3 is shorter than the authoritative item");
        }
        codecs = (options.codecs ?? browserCodecs)();
        realignDecoder();
        if (fallbackMode) return;
        timer = setInterval(pump, 100);
        pump();
      }).catch((error: unknown) => { if (mine === generation) fail(error); });
    },
    play() {
      playing = true;
      const mine = generation;
      const resumed = audio.resume();
      if (fallbackMode) startFallbackAtDeadline();
      // Chromium may keep resume() pending, rather than rejecting it, until the next user gesture.
      void Promise.resolve().then(() => {
        if (mine === generation && !audio.isRunning()) emit("blocked");
      });
      void resumed.then(() => {
        if (mine !== generation) return;
        anchor?.refresh();
        if (!audio.isRunning()) { emit("blocked"); return; }
        if (fallbackMode) { startFallbackAtDeadline(); return; }
        pump(); emit("playing");
      }, () => { if (mine === generation) emit("blocked"); });
    },
    seek(ms) {
      if (fallbackMode) { fallback.seek(ms); return; }
      // R15: seek rebuilds around the authoritative anchor, never an independent song position.
      const before = decoderEpoch;
      anchor?.refresh();
      if (decoderEpoch === before && decoder) realignDecoder();
      pump();
    },
    positionMs: () => fallbackMode ? fallback.positionMs() : playing && audio.isRunning() && anchor ? anchor.songPosAt(audio.context().currentTime) : null,
    setVolume(value) { volume = value; if (gain) gain.gain.value = value; fallback.setVolume(value); },
    stop,
    analyser: () => fallbackMode ? fallback.analyser() : analyser,
    onEvent(cb) { events.add(cb); return () => { events.delete(cb); }; },
    anchor: () => anchor,
    isAudible: () => audible,
    onAudibilityChange(cb) { audibilityListeners.add(cb); return () => { audibilityListeners.delete(cb); }; },
    usingFallback: () => fallbackMode,
    decoderThread: () => decoder?.thread ?? null,
    alignmentAvailable: () => anchor !== null && decoder !== null && !fallbackMode,
    onAlignmentChange(cb) { alignmentListeners.add(cb); return () => { alignmentListeners.delete(cb); }; },
    refreshAnchor: (reason) => {
      for (const mapping of anchors.values()) {
        if (reason === "visible") mapping.visibilityChanged(true); else mapping.refresh();
      }
    },
    setDelay: (delayMs) => { if (preparation) preparation.delayMs = delayMs; anchor?.setDelay(delayMs); },
    dispose() { stop(); offFallback(); gain?.disconnect(); analyser?.disconnect(); fallback.dispose(); events.clear(); alignmentListeners.clear(); audibilityListeners.clear(); },
  };
}
