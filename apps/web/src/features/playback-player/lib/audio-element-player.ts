import type { AudioTrackPlayer, PlayerEvent } from "@/entities/playback";
import type { SharedAudio } from "@/shared/lib/audio";
import { recordClientEvent } from "@/shared/lib/telemetry";

export type AudioElementPlayerOptions = {
  audio: SharedAudio;
  output?: "element" | "shared-context";
  createElement?: () => HTMLAudioElement;
};

type Graph = { source: MediaElementAudioSourceNode; gain: GainNode; analyser: AnalyserNode };

/** Output is chosen before element creation: a MediaElementSource cannot be detached to restore native output.
 * Normal playback uses native media for Android background playback; perform fallback keeps the shared graph.
 */
export function createAudioElementPlayer(options: AudioElementPlayerOptions): AudioTrackPlayer {
  if (options.output !== "shared-context") return createNativePlayer(options);
  return createSingleElementPlayer(options);
}

function createSingleElementPlayer(options: AudioElementPlayerOptions, ownsOutput = () => true): AudioTrackPlayer {
  const { audio } = options;
  const shared = options.output === "shared-context";
  const createElement = options.createElement ?? (() => new Audio());
  const listeners = new Set<(event: PlayerEvent, positionMs?: number) => void>();
  let element: HTMLAudioElement | null = null;
  let graph: Graph | null = null;
  let volume = 1;
  let loaded = false;
  let blocked = false;
  let wanted = false;
  let waitingTimer: ReturnType<typeof setTimeout> | null = null;
  const clearWaiting = () => { if (waitingTimer !== null) clearTimeout(waitingTimer); waitingTimer = null; };
  /** Bumped by load/stop: a play() promise for an older source is ignored. */
  let generation = 0;

  const emit = (event: PlayerEvent, positionMs?: number) => listeners.forEach((listener) => positionMs === undefined ? listener(event) : listener(event, positionMs));

  const ensure = (): HTMLAudioElement => {
    if (element !== null) return element;
    const el = createElement();
    el.crossOrigin = "anonymous";
    el.preload = "auto";
    el.setAttribute("playsinline", "");
    if (!shared) { el.volume = volume; el.muted = volume === 0; }
    el.addEventListener("error", () => {
      if (!loaded) return;
      recordClientEvent("playback_audio_error", {});
      emit(el.error?.code === 2 ? "transient" : "unplayable");
    });
    el.addEventListener("pause", () => { if (ownsOutput() && wanted && loaded && el.paused && !el.ended) { clearWaiting(); emit("interrupted"); } });
    el.addEventListener("stalled", () => { if (ownsOutput() && wanted && loaded) { clearWaiting(); emit("interrupted"); } });
    el.addEventListener("waiting", () => {
      if (!ownsOutput() || !wanted || !loaded || waitingTimer !== null) return;
      const mine = generation;
      waitingTimer = setTimeout(() => { waitingTimer = null; if (mine === generation && ownsOutput() && wanted && loaded) emit("interrupted"); }, 3000);
    });
    el.addEventListener("playing", clearWaiting);
    el.addEventListener("canplay", clearWaiting);
    if (shared) {
      const ctx = audio.context();
      const source = ctx.createMediaElementSource(el);
      const gain = ctx.createGain();
      gain.gain.value = volume;
      const analyser = ctx.createAnalyser();
      source.connect(gain);
      gain.connect(audio.master());
      source.connect(analyser);
      graph = { source, gain, analyser };
    }
    element = el;
    return el;
  };

  return {
    load(src, startMs) {
      const el = ensure();
      generation += 1;
      wanted = false; clearWaiting();
      loaded = true;
      blocked = false;
      const mine = generation;
      el.onended = () => { if (mine === generation && loaded) emit("ended", el.currentTime * 1000); };
      el.src = src;
      // Before metadata this sets the default playback start position.
      el.currentTime = startMs / 1000;
    },
    play() {
      wanted = true;
      const el = ensure();
      const mine = generation;
      const resumed = shared ? audio.resume() : Promise.resolve();
      Promise.all([resumed, el.play()]).then(
        () => {
          if (mine !== generation || !ownsOutput() || !wanted) return;
          blocked = shared && !audio.isRunning();
          emit(blocked ? "blocked" : "playing", el.currentTime * 1000);
        },
        (error: unknown) => {
          if (mine !== generation) return;
          const name = error instanceof DOMException ? error.name : "";
          if (name === "AbortError") return;
          if (name === "NotAllowedError") {
            blocked = true;
            emit("blocked");
            return;
          }
          recordClientEvent("playback_audio_play_failed", { reason: String(error) });
          emit("unplayable");
        },
      );
    },
    pause() {
      wanted = false; clearWaiting();
      generation++;
      if (!element) return;
      const mine = generation;
      element.onended = () => { if (mine === generation && loaded) emit("ended"); };
      element.pause();
    },
    seek(ms) {
      if (element) element.currentTime = ms / 1000;
      emit("seeked", ms);
    },
    positionMs() {
      if (element === null || element.paused || blocked || !loaded) return null;
      return element.currentTime * 1000;
    },
    setVolume(value) {
      volume = value;
      if (graph) graph.gain.gain.value = value;
      if (!shared && element) { element.volume = value; element.muted = value === 0; }
    },
    stop() {
      wanted = false; clearWaiting();
      generation += 1;
      if (element) element.onended = null;
      loaded = false;
      blocked = false;
      if (element === null) return;
      element.pause();
      element.removeAttribute("src");
      element.load();
    },
    analyser: () => graph?.analyser ?? null,
    onEvent(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    dispose() {
      this.stop();
      graph?.source.disconnect();
      graph?.gain.disconnect();
      graph?.analyser.disconnect();
      graph = null;
      element = null;
      listeners.clear();
    },
  };
}

/** Two native item elements alternate. Loading the idle slot never pauses the outgoing natural tail. */
function createNativePlayer(options: AudioElementPlayerOptions): AudioTrackPlayer {
  const listeners = new Set<(event: PlayerEvent, positionMs?: number) => void>();
  const slots: { player: AudioTrackPlayer; src: string | null }[] = [];
  // The requested owner changes BEFORE play(): iOS can synchronously pause the previous source.
  // Outgoing slots may finish naturally on browsers that allow overlap, but no longer recover.
  let owner: number | null = null;
  let current = 0;
  let loaded = false;
  let preserveTail = false;
  let volume = 1;
  let loop: HTMLAudioElement | null = null;
  let keeping = false;
  let loopUrl: string | null = null;
  let loopGeneration = 0;
  const slot = (index: number) => {
    if (!slots[index]) {
      const player = createSingleElementPlayer(options, () => owner === index);
      player.setVolume(volume);
      player.onEvent((event, positionMs) => {
        if (index !== current || !loaded) return;
        // URL refresh replaces the same song only once its replacement is audible.
        if (event === "playing" && !preserveTail) {
          slots.forEach((other, i) => { if (i !== current) { other.player.stop(); other.src = null; } });
        }
        listeners.forEach(cb => positionMs === undefined ? cb(event) : cb(event, positionMs));
      });
      slots[index] = { player, src: null };
    }
    return slots[index]!;
  };
  const idle = () => loaded ? 1 - current : current;
  const keepAlive = (enabled: boolean) => {
    if (!enabled) { loopGeneration++; keeping = false; loop?.pause(); return; }
    if (keeping) return;
    owner = null;
    keeping = true;
    const mine = ++loopGeneration;
    if (!loop) {
      loop = (options.createElement ?? (() => new Audio()))();
      loop.loop = true;
      loop.preload = "auto";
      loop.setAttribute("playsinline", "");
      // PCM WAV: one second of real zero-valued mono samples. No mute/zero-volume or Web Audio graph.
      const bytes = new Uint8Array(44 + 16000);
      const view = new DataView(bytes.buffer);
      const tag = (at: number, value: string) => [...value].forEach((c, i) => { bytes[at + i] = c.charCodeAt(0); });
      tag(0, "RIFF"); view.setUint32(4, bytes.length - 8, true); tag(8, "WAVE"); tag(12, "fmt ");
      view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true);
      view.setUint32(24, 8000, true); view.setUint32(28, 16000, true); view.setUint16(32, 2, true); view.setUint16(34, 16, true);
      tag(36, "data"); view.setUint32(40, 16000, true);
      loopUrl = URL.createObjectURL(new Blob([bytes], { type: "audio/wav" }));
      loop.src = loopUrl;
    }
    void loop.play().catch(() => { if (mine === loopGeneration) keeping = false; });
  };
  return {
    prepareNext(src) {
      const next = slot(idle());
      if (next.src !== src) { next.player.load(src, 0); next.src = src; }
    },
    load(src, startMs, preserveOutgoing = false) {
      preserveTail = preserveOutgoing;
      const nextIndex = idle();
      const next = slot(nextIndex);
      if (next.src === src) next.player.seek(startMs);
      else { next.player.load(src, startMs); next.src = src; }
      current = nextIndex; loaded = true;
    },
    play() { owner = current; slot(current).player.play(); },
    pause: () => slot(current).player.pause?.(),
    seek: ms => slot(current).player.seek(ms),
    positionMs: () => loaded ? slot(current).player.positionMs() : null,
    setVolume(value) { volume = value; slots.forEach(s => s.player.setVolume(value)); },
    keepAlive,
    stop() { owner = null; loaded = false; slots.forEach(s => { s.player.stop(); s.src = null; }); },
    analyser: () => null,
    onEvent(cb) { listeners.add(cb); return () => listeners.delete(cb); },
    dispose() {
      keepAlive(false);
      loop?.removeAttribute("src"); loop?.load(); loop = null;
      if (loopUrl) URL.revokeObjectURL(loopUrl); loopUrl = null;
      slots.forEach(s => s.player.dispose()); slots.length = 0; loaded = false; listeners.clear();
    },
  };
}
