/** Structural metadata returned by the SoundCloud widget in admission and playback. */
export type SCSound = {
  id?: number; title?: string; permalink_url?: string; artwork_url?: string | null;
  user?: { username?: string }; policy?: string; duration?: number; full_duration?: number;
};
/** R22: tolerate up to 1 s of encoder/rounding differences even when full_duration is present. */
export const soundCloudSnippet = (sound: SCSound) => sound.policy === "SNIP"
  || (typeof sound.duration === "number" && typeof sound.full_duration === "number" && sound.full_duration - sound.duration > 1000);
