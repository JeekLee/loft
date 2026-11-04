import { recordClientEvent } from "@/shared/lib/telemetry";

/** Ruling R13: the app's one AudioContext runs at 48 kHz (M6 perform sync assumes it). */
export const SHARED_SAMPLE_RATE = 48_000;

export type SharedAudio = {
  /** The shared context, created on first use (48 kHz, or the default rate where 48 kHz throws). */
  context(): AudioContext;
  /** One master gain into the destination; every player connects into it. */
  master(): GainNode;
  /** False while a context exists and the browser keeps it suspended (no user gesture yet). */
  isRunning(): boolean;
  /** `AudioContext.resume()` — call inside a user gesture. */
  resume(): Promise<void>;
};

export type SharedAudioOptions = {
  create?: (options?: AudioContextOptions) => AudioContext;
  log?: (name: string, data: Record<string, unknown>) => void;
};

/**
 * The app-wide audio graph root (plan Global Constraints, ruling R13): one `AudioContext` at 48 kHz with a master
 * gain. If the browser refuses a 48 kHz context it falls back to the default rate and records that once.
 */
export function createSharedAudio(options: SharedAudioOptions = {}): SharedAudio {
  const create = options.create ?? ((opts?: AudioContextOptions) => new AudioContext(opts));
  const log = options.log ?? recordClientEvent;
  let ctx: AudioContext | null = null;
  let gain: GainNode | null = null;

  const context = () => {
    if (ctx !== null) return ctx;
    try {
      ctx = create({ sampleRate: SHARED_SAMPLE_RATE });
    } catch (error) {
      log("audio_context_rate_fallback", { wanted: SHARED_SAMPLE_RATE, reason: String(error) });
      ctx = create();
    }
    return ctx;
  };

  return {
    context,
    master() {
      if (gain === null) {
        const c = context();
        gain = c.createGain();
        gain.connect(c.destination);
      }
      return gain;
    },
    isRunning: () => ctx === null || ctx.state === "running",
    async resume() {
      await context().resume();
    },
  };
}

/** The app's shared audio (created lazily: importing this never touches Web Audio). */
export const sharedAudio: SharedAudio = createSharedAudio();
