/** One song timeline on this client: maps song position ↔ AudioContext time, including D (listener) or 0 (performer). */
export interface SongAnchor {
  ctxTimeAt(songPosMs: number): number;      // ctx seconds at which this client hears songPosMs
  songPosAt(ctxTime: number): number;        // inverse
  onMove(cb: (deltaMs: number) => void): () => void; // mapping moved (clock re-estimate, seek, drift fix)
}

export type ManagedSongAnchor = SongAnchor & {
  refresh(): void;
  setDelay(delayMs: number): void;
  visibilityChanged(visible: boolean): void;
};

/** ADR-0017: the mapping moves (both directions) only when it is more than this far from the one in force. */
const MOVE_THRESHOLD_MS = 20;
/** Output-clock readings kept, one per distinct output stamp; the median of three rejects a single stale stamp. */
const OUTPUT_WINDOW = 3;

/**
 * Both the accompaniment and voice ring retain this same mapping; readings never silently move it.
 *
 * zero = output part + server part:
 * - output part `contextTime − performanceTime` from `getOutputTimestamp()`. One stamp can be stale: Firefox returns
 *   `{ currentTime − outputLatency, performance.now() }`, so a late graph iteration reads early by the stall (tens of
 *   ms, about 20–65 ms in the M21 P2 live trace) and the next iteration reads normal again. Following that stamp
 *   re-anchors forward and then back, and the forward leg makes the precise-mp3 player skip content. So the output
 *   part is the median of the last three distinct stamps: a one-stamp transient never moves the mapping, a sustained
 *   shift moves it at the next fresh stamp. Two stale stamps in a row (a stall over about one pump) are not filtered.
 *   At creation the window starts from one stamp (there is no mapping yet), so a stale first stamp costs one extra
 *   pump to correct (a single move).
 *   Becoming visible drops the stamps from before the tab was hidden (they say nothing about the output clock now)
 *   and seeds the window with two copies of the output part of the mapping in force. One post-visible stamp, stale or
 *   not, is then outvoted, so a stale first stamp cannot re-anchor forward and back on tab return; a real shift while
 *   hidden moves the mapping once, at the second fresh post-visible stamp (one pump later, about 100 ms).
 * - server part from the injected clocks and the clock-offset estimate. These are not noisy readings, so an offset
 *   re-estimate (`PlaybackSession.clockOffsetChanged`) applies at once.
 */
export function createSongAnchor(options: {
  /** The output clock: `outputClock(context, …)`, never the raw context on Gecko (KI-066). */
  context: { getOutputTimestamp(): Pick<AudioTimestamp, "contextTime" | "performanceTime"> };
  now: () => number;
  performanceNow: () => number;
  clockOffset: () => number | null;
  startedAtServerMs: number;
  delayMs: number;
}): ManagedSongAnchor {
  const listeners = new Set<(deltaMs: number) => void>();
  let delayMs = options.delayMs;
  // Distinct output stamps, oldest first: [contextTime, contextTime − performanceTime / 1000]. Seeds from the mapping
  // in force have contextTime NaN, so no fresh stamp is taken for a repeated read of them.
  const outputs: [number, number][] = [];
  const outputPart = () => {
    const stamp = options.context.getOutputTimestamp();
    const contextTime = stamp.contextTime!, reading = contextTime - stamp.performanceTime! / 1000;
    const last = outputs.at(-1);
    // A repeated read of the same rendered position is the same stamp, not a confirmation.
    if (last && last[0] === contextTime) last[1] = reading;
    else {
      outputs.push([contextTime, reading]);
      while (outputs.length < OUTPUT_WINDOW) outputs.unshift([contextTime, reading]);
      if (outputs.length > OUTPUT_WINDOW) outputs.shift();
    }
    return outputs.map(([, value]) => value).sort((a, b) => a - b)[OUTPUT_WINDOW >> 1]!;
  };
  const measure = () => {
    const serverAtPerformanceZero = options.now() + (options.clockOffset() ?? 0) - options.performanceNow();
    const output = outputPart();
    return { output, zero: output + (options.startedAtServerMs + delayMs - serverAtPerformanceZero) / 1000 };
  };
  const initial = measure();
  let zero = initial.zero;
  // The output part `zero` was built from (changes only when the mapping moves).
  let outputInForce = initial.output;
  const refresh = () => {
    const next = measure();
    const deltaMs = (next.zero - zero) * 1000;
    if (Math.abs(deltaMs) <= MOVE_THRESHOLD_MS) return;
    zero = next.zero;
    outputInForce = next.output;
    listeners.forEach((cb) => cb(deltaMs));
  };
  return {
    ctxTimeAt: (songPosMs) => zero + songPosMs / 1000,
    songPosAt: (ctxTime) => (ctxTime - zero) * 1000,
    onMove(cb) { listeners.add(cb); return () => { listeners.delete(cb); }; },
    refresh,
    setDelay(value) {
      const deltaMs = value - delayMs;
      delayMs = value;
      if (deltaMs === 0) return;
      zero += deltaMs / 1000;
      listeners.forEach((cb) => cb(deltaMs));
    },
    visibilityChanged(visible) {
      if (!visible) return;
      outputs.length = 0;
      for (let k = 1; k < OUTPUT_WINDOW; k++) outputs.push([Number.NaN, outputInForce]);
      refresh();
    },
  };
}
