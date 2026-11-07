/** Structural metadata returned by the SoundCloud widget in admission and playback. */
export type SCSound = {
  id?: number; title?: string; permalink_url?: string; artwork_url?: string | null;
  user?: { username?: string }; policy?: string; duration?: number; full_duration?: number;
};
/** R22: tolerate up to 1 s of encoder/rounding differences even when full_duration is present. */
export const soundCloudSnippet = (sound: SCSound) => sound.policy === "SNIP"
  || (typeof sound.duration === "number" && typeof sound.full_duration === "number" && sound.full_duration - sound.duration > 1000);

/** Stored oEmbed titles have the author before the first separator; old rows retain their fallback. */
export function soundCloudLabels(title: string, fallbackArtist: string) {
  const separator = title.indexOf(" - ");
  return separator < 0 ? { title, artist: fallbackArtist } : { title: title.slice(separator + 3), artist: title.slice(0, separator) };
}

/** Keep a real rendering surface for audio; clipping/opacity only, never display:none or zero dimensions. */
export function hideSoundCloudFrame(frame: HTMLIFrameElement) {
  frame.width = "320"; frame.height = "166"; frame.tabIndex = -1;
  frame.setAttribute("aria-hidden", "true"); frame.setAttribute("inert", "");
  Object.assign(frame.style, { position: "fixed", left: "0px", top: "0px", width: "320px", height: "166px",
    border: "0px", opacity: "0", clipPath: "inset(50%)", pointerEvents: "none", visibility: "visible" });
}
/** Never invent a permalink for legacy ID-only rows; READY supplies the provider permalink. */
export function soundCloudTrackUrl(sourceUrl: string | null | undefined, sourceRef: string) {
  return sourceUrl ?? (/^https:\/\//u.test(sourceRef) ? sourceRef : null);
}

/** Widget URLs are provider data; only its image CDN is admitted as a fallback. */
export const soundCloudArtworkUrl = (sound?: SCSound | null) => sound?.artwork_url && /^https:\/\/i1\.sndcdn\.com\//u.test(sound.artwork_url) ? sound.artwork_url : null;

export * from "./soundcloud-url";
export * from "./soundcloud-preview";
