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

/** Both the accompaniment and voice ring retain this same mapping; readings never silently move it. */
export function createSongAnchor(options: {
  context: Pick<AudioContext, "getOutputTimestamp">;
  now: () => number;
  performanceNow: () => number;
  clockOffset: () => number | null;
  startedAtServerMs: number;
  delayMs: number;
}): ManagedSongAnchor {
  const listeners = new Set<(deltaMs: number) => void>();
  let delayMs = options.delayMs;
  const measure = () => {
    const stamp = options.context.getOutputTimestamp();
    const serverAtStamp = options.now() + (options.clockOffset() ?? 0) + stamp.performanceTime! - options.performanceNow();
    return stamp.contextTime! + (options.startedAtServerMs + delayMs - serverAtStamp) / 1000;
  };
  let zero = measure();
  const refresh = () => {
    const next = measure();
    const deltaMs = (next - zero) * 1000;
    if (Math.abs(deltaMs) <= 20) return;
    zero = next;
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
    visibilityChanged(visible) { if (visible) refresh(); },
  };
}
