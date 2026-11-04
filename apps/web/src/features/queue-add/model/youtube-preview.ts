import { useEffect, useState } from "react";

import { recordClientEvent } from "@/shared/lib/telemetry";

/** The part of the YouTube IFrame API the preview uses (`YT.Player` with `videoId`, `getDuration`). */
export type PreviewPlayerOptions = {
  host: string;
  width: string;
  height: string;
  videoId: string;
  playerVars: Record<string, number>;
  events: { onReady: () => void; onError: (event: { data: number }) => void };
};
export type PreviewPlayer = { getDuration(): number; destroy(): void };
export type PreviewApi = { Player: new (element: HTMLElement, options: PreviewPlayerOptions) => PreviewPlayer };
/** Loads the IFrame API once (the app passes `features/playback-player`'s loader). */
export type LoadPreviewApi = () => Promise<PreviewApi>;

/** Privacy-enhanced embeds, like the room's player. */
const YOUTUBE_HOST = "https://www.youtube-nocookie.com";
/** Not found, invalid id, HTML5 error, removed/private, embedding not allowed. */
const UNPLAYABLE_ERRORS: readonly number[] = [2, 5, 100, 101, 150];
const POLL_MS = 250;
/** After this long without a length the dialog lets the person add anyway (a server with an API key measures it). */
export const MEASURE_TIMEOUT_MS = 5000;

export type PreviewState =
  | { kind: "idle" }
  | { kind: "measuring" }
  /** `durationMs` = `null` when YouTube never said (the server decides: PLY-003 without an API key). */
  | { kind: "ready"; durationMs: number | null }
  | { kind: "unplayable" };

/**
 * Cues `videoId` in a visible preview player inside `element` (YouTube plays only in visible players ≥ 200 px; the
 * caller sizes it) and reads its length — the `durationMs` a server without a YouTube Data API key needs (ruling R10).
 * The preview doubles as "is this the right video?". Errors 2/5/100/101/150 → unplayable.
 */
export function useYouTubePreview(videoId: string | null, element: HTMLElement | null, loadApi: LoadPreviewApi): PreviewState {
  const [state, setState] = useState<PreviewState>({ kind: "idle" });

  useEffect(() => {
    if (videoId === null || element === null) {
      setState({ kind: "idle" });
      return;
    }
    setState({ kind: "measuring" });
    let cancelled = false;
    let player: PreviewPlayer | null = null;
    let poll: ReturnType<typeof setInterval> | null = null;
    let timeout: ReturnType<typeof setTimeout> | null = null;
    const host = document.createElement("div");
    const finish = (next: PreviewState) => {
      if (poll !== null) clearInterval(poll);
      if (timeout !== null) clearTimeout(timeout);
      poll = timeout = null;
      if (!cancelled) setState(next);
    };
    const measure = () => {
      const seconds = player?.getDuration() ?? 0;
      if (seconds > 0) finish({ kind: "ready", durationMs: Math.round(seconds * 1000) });
    };
    timeout = setTimeout(() => finish({ kind: "ready", durationMs: null }), MEASURE_TIMEOUT_MS);

    loadApi().then(
      (YT) => {
        if (cancelled) return;
        element.append(host);
        player = new YT.Player(host, {
          host: YOUTUBE_HOST,
          width: "100%",
          height: "100%",
          videoId,
          playerVars: { playsinline: 1, rel: 0 },
          events: {
            onReady: () => {
              if (cancelled) return;
              measure();
              if (poll === null && timeout !== null) poll = setInterval(measure, POLL_MS);
            },
            onError: ({ data }) => {
              recordClientEvent("queue_add_preview_error", { code: data });
              finish(UNPLAYABLE_ERRORS.includes(data) ? { kind: "unplayable" } : { kind: "ready", durationMs: null });
            },
          },
        });
      },
      (error: unknown) => {
        recordClientEvent("queue_add_preview_failed", { reason: String(error) });
        finish({ kind: "ready", durationMs: null });
      },
    );

    return () => {
      cancelled = true;
      if (poll !== null) clearInterval(poll);
      if (timeout !== null) clearTimeout(timeout);
      player?.destroy();
      host.remove();
    };
  }, [videoId, element, loadApi]);

  return state;
}
