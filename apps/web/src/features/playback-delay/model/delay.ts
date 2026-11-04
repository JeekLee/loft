/** Plan / ruling R6: D is 400–1500 ms in 50 ms steps (PLY-009 outside), default 500 ms; it applies from the next song. */
export const DELAY_MIN_MS = 400;
export const DELAY_MAX_MS = 1500;
export const DELAY_STEP_MS = 50;
export const DEFAULT_DELAY_MS = 500;

export const isValidDelay = (ms: number) =>
  Number.isInteger(ms) && ms >= DELAY_MIN_MS && ms <= DELAY_MAX_MS && ms % DELAY_STEP_MS === 0;

export const snapDelay = (ms: number) =>
  Math.min(DELAY_MAX_MS, Math.max(DELAY_MIN_MS, Math.round(ms / DELAY_STEP_MS) * DELAY_STEP_MS));

/** `0.5`, `0.55`, `1` (seconds, for "{{seconds}}초"). */
export const formatDelaySeconds = (ms: number) => String(Math.round(ms / 10) / 100);
