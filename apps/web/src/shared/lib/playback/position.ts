/**
 * Where a listener should be in the current song, in ms (plan "모델 결정"): `serverNow − startedAt − D`. Negative
 * before the song starts for this listener. The one position formula the web shares: the audience passes the song's
 * listener delay `D`, the performer path (M6) passes `delayMs = 0`.
 */
export function songPositionMs(serverNowMs: number, startedAtServerMs: number, delayMs: number): number {
  return serverNowMs - startedAtServerMs - delayMs;
}

/**
 * `songPositionMs` from the client clock and the estimated `serverClock − clientClock` offset (`estimateClockOffset`;
 * `null` until the first Pong counts as 0).
 */
export function expectedPositionMs(
  nowPlaying: { startedAtServerMs: number; delayMs: number },
  clientNowMs: number,
  clockOffsetMs: number | null,
): number {
  return songPositionMs(clientNowMs + (clockOffsetMs ?? 0), nowPlaying.startedAtServerMs, nowPlaying.delayMs);
}
