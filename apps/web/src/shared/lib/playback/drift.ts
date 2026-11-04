/** Ruling R7: how often the position error is measured. */
export const DRIFT_CHECK_INTERVAL_MS = 1000;
/** Ruling R7: |actual − expected| above this is corrected with a seek. */
export const DRIFT_THRESHOLD_MS = 200;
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
};

/**
 * Periodic drift correction (plan "웹 동기화"): error = actual − expected position, measured every second; above
 * 200 ms the player seeks to the expected position, then stays quiet for 3 s. A tab that becomes visible again is
 * measured at once (`checkNow`). Time is the injected `now`; the interval is a plain `setInterval` (fake timers in tests).
 */
export function createDriftCorrector(options: DriftCorrectorOptions): DriftCorrector {
  let timer: ReturnType<typeof setInterval> | null = null;
  let quietUntil = Number.NEGATIVE_INFINITY;

  const measure = (force: boolean) => {
    if (!force && options.now() < quietUntil) return;
    const expected = options.expectedMs();
    const actual = options.actualMs();
    if (expected === null || actual === null) return;
    const error = actual - expected;
    if (Math.abs(error) <= DRIFT_THRESHOLD_MS) return;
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
  };
}
