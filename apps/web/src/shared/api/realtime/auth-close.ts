/** Dormant J2 transport policy. PR 4 invokes this before ordinary reconnect handling. */
export const AUTH_EXPIRED = 4410;
export const AUTH_HARD_CLOSE = 4401;
export function authClosePolicy(code: number) {
  if (code === AUTH_EXPIRED) return { reconnect: true, refresh: true, keepVoice: true, keepMic: true } as const;
  if (code === AUTH_HARD_CLOSE) return { reconnect: false, refresh: false, keepVoice: false, keepMic: false } as const;
  return undefined; // Preserve existing 4409, watchdog, and backoff handling.
}
