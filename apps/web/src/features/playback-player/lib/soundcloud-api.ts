/** Minimal public Widget API. All getters are asynchronous postMessage calls (milliseconds). */
import type { SCSound } from "@/shared/lib/soundcloud";
export type { SCSound } from "@/shared/lib/soundcloud";
export type SCWidget = {
  bind(event: string, listener: (data?: { currentPosition: number }) => void): void;
  unbind(event: string): void;
  load(url: string, options: Record<string, unknown>): void;
  play(): void; pause(): void; seekTo(ms: number): void; setVolume(volume: number): void;
  getPosition(cb: (ms: number) => void): void;
  getDuration(cb: (ms: number) => void): void;
  getCurrentSound(cb: (sound: SCSound) => void): void;
};
export type SCNamespace = { Widget: ((iframe: HTMLIFrameElement) => SCWidget) & { Events: Record<"READY" | "PLAY" | "PAUSE" | "SEEK" | "FINISH" | "ERROR" | "PLAY_PROGRESS", string> } };
export const SOUNDCLOUD_API_SRC = "https://w.soundcloud.com/player/api.js";
export const SOUNDCLOUD_API_TIMEOUT_MS = 20000;
let promise: Promise<SCNamespace> | null = null;
export function loadSoundCloudApi(): Promise<SCNamespace> {
  if (promise) return promise;
  promise = new Promise<SCNamespace>((resolve, reject) => {
    const read = () => (window as unknown as { SC?: SCNamespace }).SC;
    const existing = read();
    if (existing) { resolve(existing); return; }
    const script = document.createElement("script");
    script.src = SOUNDCLOUD_API_SRC;
    script.async = true;
    const timer = setTimeout(() => fail(), SOUNDCLOUD_API_TIMEOUT_MS);
    const fail = () => {
      clearTimeout(timer); script.onload = script.onerror = null;
      script.remove();
      reject(new Error("SoundCloud API unavailable"));
    };
    script.onerror = fail;
    script.onload = () => {
      clearTimeout(timer); script.onload = script.onerror = null;
      const api = read();
      if (api) resolve(api); else fail();
    };
    document.head.append(script);
  }).catch((error: unknown) => {
    // Recovery owns retry timing. Share pending/successful loads, but never cache a failure.
    promise = null;
    throw error;
  });
  return promise;
}
export const SOUNDCLOUD_WIDGET_OPTIONS = {
  auto_play: false, visual: false, show_comments: false, show_user: true, show_reposts: false,
  show_teaser: false, hide_related: true, sharing: false, buying: false, download: false, single_active: false,
};
export function soundCloudWidgetUrl(track: string): string {
  const url = new URL("https://w.soundcloud.com/player/");
  url.searchParams.set("url", /^\d+$/u.test(track) ? `https://api.soundcloud.com/tracks/${track}` : track);
  for (const [key, value] of Object.entries(SOUNDCLOUD_WIDGET_OPTIONS)) url.searchParams.set(key, String(value));
  return url.href;
}
