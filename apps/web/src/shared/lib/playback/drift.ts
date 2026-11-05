/** Ruling R7: how often the position error is measured. */
export const DRIFT_CHECK_INTERVAL_MS = 1000;
/** Ruling R7: |actual − expected| above this is corrected with a seek. */
export const DRIFT_THRESHOLD_MS = 200;
/**
 * Ruling R38: when the clock offset estimate moves, the position is checked at once with this finer threshold. The
 * periodic 200 ms check alone would keep a page that started with a bad first estimate (up to RTT/2, KI-037) off by
 * up to 200 ms for the whole song.
 */
export const REALIGN_THRESHOLD_MS = 50;
/** Ruling R7: no measuring this long after a seek (a seek buffers; measuring then would seek again and again). */
export const DRIFT_QUIET_AFTER_SEEK_MS = 3000;

export type DriftCorrectorOptions = {
  now: () => number;
  /** Where the player should be (ms), or `null` when there is nothing to compare (idle, before the start). */
  expectedMs: () => number | null;
  /** Where the player is (ms), or `null` when it is not playing. */
  actualMs: () => number | null;
  seek: (ms: number) => void;
  /** Called after each correction with the error it fixed (actual − expected, ms). */
  onCorrected?: (errorMs: number) => void;
};

export type DriftCorrector = {
  /** Starts the 1 s check (idempotent). */
  start(): void;
  stop(): void;
  /** Measures now, ignoring the quiet period (tab visible again). */
  checkNow(): void;
  /** A seek happened elsewhere (a new song, a reload): start the quiet period. */
  noteSeek(): void;
  /** The clock offset estimate moved (ruling R38): measures now with the 50 ms threshold, ignoring the quiet period. */
  realign(): void;
};

/**
 * Periodic drift correction (plan "웹 동기화"): error = actual − expected position, measured every second; above
 * 200 ms the player seeks to the expected position, then stays quiet for 3 s. A tab that becomes visible again is
 * measured at once (`checkNow`). Time is the injected `now`; the interval is a plain `setInterval` (fake timers in tests).
 */
export function createDriftCorrector(options: DriftCorrectorOptions): DriftCorrector {
  let timer: ReturnType<typeof setInterval> | null = null;
  let quietUntil = Number.NEGATIVE_INFINITY;

  const measure = (force: boolean, threshold = DRIFT_THRESHOLD_MS) => {
    if (!force && options.now() < quietUntil) return;
    const expected = options.expectedMs();
    const actual = options.actualMs();
    if (expected === null || actual === null) return;
    const error = actual - expected;
    if (Math.abs(error) <= threshold) return;
    options.seek(expected);
    quietUntil = options.now() + DRIFT_QUIET_AFTER_SEEK_MS;
    options.onCorrected?.(error);
  };

  return {
    start() {
      if (timer !== null) return;
      timer = setInterval(() => measure(false), DRIFT_CHECK_INTERVAL_MS);
    },
    stop() {
      if (timer !== null) clearInterval(timer);
      timer = null;
    },
    checkNow: () => measure(true),
    noteSeek() {
      quietUntil = options.now() + DRIFT_QUIET_AFTER_SEEK_MS;
    },
    realign: () => measure(true, REALIGN_THRESHOLD_MS),
  };
}
