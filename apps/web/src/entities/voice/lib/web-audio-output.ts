import { configureAudioSession } from "@/shared/lib/audio";

import type { AudioOutput } from "../model/ports";

type Chain = {
  track: MediaStreamTrack;
  /** Chrome plays a remote WebRTC stream into Web Audio only while a media element also holds it (muted here). */
  element: HTMLAudioElement;
  source: MediaStreamAudioSourceNode;
  gain: GainNode;
  analyser: AnalyserNode | null;
  samples: Float32Array<ArrayBuffer> | null;
};

export type WebAudioOutputOptions = {
  /** Analyser per participant for the e2e hook (`window.__loftVoice`); off in production. */
  analysers: boolean;
  createContext?: () => AudioContext;
  /**
   * M5 (R13): the app's shared 48 kHz context (`sharedAudio.context()`), used instead of creating one. It belongs to
   * the app, so `dispose()` never closes it.
   */
  sharedContext?: () => AudioContext;
  /** App output bus; browser composition injects sharedAudio.master() (TD-028). */
  destination?: () => AudioNode;
  createElement?: () => HTMLAudioElement;
};

/**
 * Remote voice playback (plan V6 4): one shared `AudioContext`, per participant
 * `MediaStreamSource(original track) → GainNode → injected output bus` (+ an `AnalyserNode` tap for the e2e hook, taken
 * before the gain: "received" audio). The original `MediaStreamTrack` is used as is, never replaced or wrapped.
 * The context is created lazily; while the browser keeps it suspended (no user gesture yet) `canPlayback()` is false.
 */
export function createWebAudioOutput(options: WebAudioOutputOptions): AudioOutput {
  const shared = options.sharedContext !== undefined;
  const createContext = options.sharedContext ?? options.createContext ?? (() => new AudioContext());
  const createElement = options.createElement ?? (() => new Audio());
  const chains = new Map<string, Chain>();
  const listeners = new Set<() => void>();
  let context: AudioContext | null = null;

  const notify = () => listeners.forEach((listener) => listener());
  const ensureContext = () => {
    if (context === null) {
      configureAudioSession();
      context = createContext();
      context.addEventListener("statechange", notify);
      notify();
    }
    return context;
  };

  const detach = (identity: string) => {
    const chain = chains.get(identity);
    if (!chain) return;
    chains.delete(identity);
    chain.source.disconnect();
    chain.gain.disconnect();
    chain.analyser?.disconnect();
    chain.element.srcObject = null;
  };

  return {
    attach(identity, track) {
      if (chains.get(identity)?.track === track) return;
      detach(identity);
      const ctx = ensureContext();
      const stream = new MediaStream([track]);
      const element = createElement();
      element.muted = true;
      element.srcObject = stream;
      void element.play().catch(() => {});
      const source = ctx.createMediaStreamSource(stream);
      const gain = ctx.createGain();
      gain.gain.value = 0;
      source.connect(gain).connect(options.destination?.() ?? ctx.destination);
      let analyser: AnalyserNode | null = null;
      let samples: Float32Array<ArrayBuffer> | null = null;
      if (options.analysers) {
        analyser = ctx.createAnalyser();
        analyser.fftSize = 1024;
        samples = new Float32Array(analyser.fftSize);
        source.connect(analyser);
      }
      chains.set(identity, { track, element, source, gain, analyser, samples });
    },
    detach,
    setGain(identity, value) {
      const chain = chains.get(identity);
      if (!chain || context === null) return;
      // A short ramp: no clicks when someone walks across a gain step at 10 Hz.
      chain.gain.gain.setTargetAtTime(value, context.currentTime, 0.05);
    },
    canPlayback: () => context === null || context.state === "running",
    onPlaybackChange(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    async resume() {
      await ensureContext().resume();
      notify();
    },
    rms(identity) {
      const chain = chains.get(identity);
      if (!chain?.analyser || !chain.samples) return null;
      chain.analyser.getFloatTimeDomainData(chain.samples);
      let sum = 0;
      for (const sample of chain.samples) sum += sample * sample;
      return Math.sqrt(sum / chain.samples.length);
    },
    dispose() {
      for (const identity of [...chains.keys()]) detach(identity);
      if (context !== null) {
        context.removeEventListener("statechange", notify);
        if (!shared) void context.close().catch(() => {});
        context = null;
      }
      listeners.clear();
    },
  };
}
