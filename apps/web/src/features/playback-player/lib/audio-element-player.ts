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
  const { audio } = options;
  const shared = options.output === "shared-context";
  const createElement = options.createElement ?? (() => new Audio());
  const listeners = new Set<(event: PlayerEvent) => void>();
  let element: HTMLAudioElement | null = null;
  let graph: Graph | null = null;
  let volume = 1;
  let loaded = false;
  let blocked = false;
  /** Bumped by load/stop: a play() promise for an older source is ignored. */
  let generation = 0;

  const emit = (event: PlayerEvent) => listeners.forEach((listener) => listener(event));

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
      emit("unplayable");
    });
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
      loaded = true;
      blocked = false;
      el.src = src;
      // Before metadata this sets the default playback start position.
      el.currentTime = startMs / 1000;
    },
    play() {
      const el = ensure();
      const mine = generation;
      const resumed = shared ? audio.resume() : Promise.resolve();
      Promise.all([resumed, el.play()]).then(
        () => {
          if (mine !== generation) return;
          blocked = shared && !audio.isRunning();
          emit(blocked ? "blocked" : "playing");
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
    seek(ms) {
      if (element) element.currentTime = ms / 1000;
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
      generation += 1;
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
