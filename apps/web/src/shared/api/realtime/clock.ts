/** One Ping/Pong round trip, all values in epoch ms. */
export type ClockSample = {
  clientSentAt: number;
  serverNow: number;
  clientReceivedAt: number;
};

/** Samples outside `0..MAX_RTT_MS` (e.g. a tab that slept mid round trip) are discarded. */
const MAX_RTT_MS = 5000;

/**
 * Estimates `serverClock - clientClock` in ms from the valid sample with the
 * smallest RTT: `serverNow - (clientSentAt + rtt / 2)`.
 * Returns `null` when no sample has an RTT in `0..5000`.
 * Keeping only the most recent samples (8) is the caller's job.
 */
export function estimateClockOffset(samples: readonly ClockSample[]): number | null {
  let best: { sample: ClockSample; rtt: number } | null = null;
  for (const sample of samples) {
    const rtt = sample.clientReceivedAt - sample.clientSentAt;
    if (!(rtt >= 0 && rtt <= MAX_RTT_MS)) continue;
    if (best === null || rtt < best.rtt) best = { sample, rtt };
  }
  if (best === null) return null;
  return best.sample.serverNow - (best.sample.clientSentAt + best.rtt / 2);
}
