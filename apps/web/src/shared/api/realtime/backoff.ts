const BASE_DELAY_MS = 500;
const MAX_DELAY_MS = 30_000;

/**
 * Reconnect delay for the given attempt (0-based): exponential with a 30s cap
 * and "equal jitter" — `d = min(30000, 500 * 2 ** attempt)`, result in `[d/2, d]`.
 * `random` must return a value in `[0, 1]` (inject `Math.random` in production).
 */
export function nextReconnectDelay(attempt: number, random: () => number): number {
  const d = Math.min(MAX_DELAY_MS, BASE_DELAY_MS * 2 ** attempt);
  return d / 2 + (random() * d) / 2;
}
