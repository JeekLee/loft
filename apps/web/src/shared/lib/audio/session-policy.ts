/** Keep the browser's capture-aware routing until the iPhone checklist establishes a better policy.
 * One switch for that device experiment; `playback` must never be forced while capture is live.
 */
export const AUDIO_SESSION_POLICY: "auto" | "play-and-record" = "auto";

type SessionNavigator = { audioSession?: { type: string } };

export function configureAudioSession(
  target: SessionNavigator = typeof navigator === "undefined" ? {} : navigator as SessionNavigator,
  policy: "auto" | "play-and-record" = AUDIO_SESSION_POLICY,
): void {
  // Leaving auto alone also avoids resetting the route when a remote participant joins.
  if (policy === "auto" || !target.audioSession) return;
  try { target.audioSession.type = policy; } catch { /* Experimental API: browser routing remains the fallback. */ }
}
