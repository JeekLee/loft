import { useLayoutEffect, useState } from "react";
import { isApiError } from "@/shared/api/http";
import type { ResolvedSoundCloud } from "@/shared/api/playback";

/** Composition supplies the studio or admin endpoint; typing/unmount cancels and invalidates old requests. */
export type ResolveSoundCloud = (input: string, signal?: AbortSignal) => Promise<ResolvedSoundCloud>;
type Resolution = { kind: "idle" | "measuring" | "invalid" | "rateLimited" | "failed" } | { kind: "resolved"; url: string; title: string; artworkUrl: string | null };
export function useResolvedSoundCloud(input: string | null, resolve: ResolveSoundCloud): Resolution {
  const [result, setResult] = useState<{ input: string; resolve: ResolveSoundCloud; state: Resolution } | null>(null);
  useLayoutEffect(() => {
    if (!input) return;
    const controller = new AbortController();
    setResult({ input, resolve, state: { kind: "measuring" } });
    resolve(input, controller.signal).then(track => {
      if (!controller.signal.aborted) setResult({ input, resolve, state: { kind: "resolved", url: track.url, title: track.title, artworkUrl: track.artworkUrl } });
    }, error => {
      if (!controller.signal.aborted) setResult({ input, resolve, state: {
        kind: isApiError(error, 429) ? "rateLimited"
          : isApiError(error) && error.code === "PLY-014" ? "invalid" : "failed",
      } });
    });
    return () => controller.abort();
  }, [input, resolve]);
  if (!input) return { kind: "idle" };
  return result?.input === input && result.resolve === resolve ? result.state : { kind: "measuring" };
}
