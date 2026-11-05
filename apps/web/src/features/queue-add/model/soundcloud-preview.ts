import { useLayoutEffect, useState } from "react";

/** Structural port injected by the app/admin composition, keeping features independent. */
export type SoundCloudPreviewSound = { title?: string; artwork_url?: string | null; policy?: string; duration?: number; full_duration?: number };
export type SoundCloudPreviewWidget = {
  bind(event: string, cb: () => void): void; unbind(event: string): void;
  pause(): void; getDuration(cb: (ms: number) => void): void;
  getCurrentSound(cb: (sound: SoundCloudPreviewSound) => void): void;
};
export type LoadSoundCloudPreviewApi = () => Promise<{
  Widget: ((frame: HTMLIFrameElement) => SoundCloudPreviewWidget) & { Events: { READY: string; ERROR: string } };
}>;
export type SoundCloudPreview = { kind: "idle" | "measuring" | "failed" | "invalid" | "snippet" | "badDuration" }
  | { kind: "ready"; durationMs: number; sound: SoundCloudPreviewSound };

export function useSoundCloudPreview(url: string | null, element: HTMLElement | null, loadApi: LoadSoundCloudPreviewApi): SoundCloudPreview {
  const [result, setResult] = useState<{ url: string | null; state: SoundCloudPreview }>({ url: null, state: { kind: "idle" } });
  useLayoutEffect(() => {
    if (!url || !element) return;
    let cancelled = false;
    let widget: SoundCloudPreviewWidget | null = null;
    let events: { READY: string; ERROR: string } | null = null;
    let done = false;
    const frame = document.createElement("iframe");
    frame.title = "SoundCloud"; frame.tabIndex = -1; frame.setAttribute("aria-hidden", "true");
    frame.src = `https://w.soundcloud.com/player/?url=${encodeURIComponent(url)}&auto_play=false&visual=false&single_active=false`;
    element.append(frame);
    const finish = (state: SoundCloudPreview) => {
      if (cancelled || done) return;
      done = true; clearTimeout(timer); setResult({ url, state });
    };
    const timer = setTimeout(() => finish({ kind: "failed" }), 10000);
    setResult({ url, state: { kind: "measuring" } });
    loadApi().then((api) => {
      if (cancelled) return;
      widget = api.Widget(frame); events = api.Widget.Events;
      const w = widget;
      w.bind(events.ERROR, () => finish({ kind: "invalid" }));
      w.bind(events.READY, () => {
        w.pause();
        w.getCurrentSound((sound) => {
          if (cancelled || done) return;
          if (sound.policy === "SNIP" || typeof sound.duration === "number" && typeof sound.full_duration === "number" && sound.full_duration - sound.duration > 1000) {
            finish({ kind: "snippet" }); return;
          }
          w.getDuration((duration) => finish(!Number.isFinite(duration) || duration < 1000 || duration > 1200000
            ? { kind: "badDuration" } : { kind: "ready", durationMs: Math.round(duration), sound }));
        });
      });
    }, () => finish({ kind: "failed" }));
    return () => {
      cancelled = true; clearTimeout(timer);
      // Layout cleanup runs before React detaches the iframe. The real SDK dereferences contentWindow in unbind.
      if (events) for (const event of [events.READY, events.ERROR]) {
        try { widget?.unbind(event); } catch { /* A removed frame has no postMessage target; local callbacks are already cleared. */ }
      }
      if (frame.contentWindow) widget?.pause();
      frame.remove();
    };
  }, [url, element, loadApi]);
  return result.url === url ? result.state : { kind: url ? "measuring" : "idle" };
}
