import { useEffect, useState } from "react";

import { useClockOffset } from "@/entities/connection";
import type { NowPlaying } from "@/entities/playback";
import { expectedPositionMs } from "@/shared/lib/playback";

/** The progress row and lyrics update this often (a song time shows whole seconds; LRC lines need ~¼ s). */
export const POSITION_TICK_MS = 250;

/**
 * Where the song is for this listener (`serverNow − startedAt − D`, the same formula the player follows), clamped to
 * `0..duration`, refreshed every 250 ms while a song is set. The timeline position, not the player's: an unplayable or
 * blocked song still shows where the room is.
 */
export function useSongPosition(nowPlaying: NowPlaying | null, now: () => number): number {
  const offset = useClockOffset();
  const compute = () =>
    nowPlaying === null
      ? 0
      : Math.min(nowPlaying.item.durationMs, Math.max(0, expectedPositionMs(nowPlaying, now(), offset)));
  const [position, setPosition] = useState(compute);

  useEffect(() => {
    setPosition(compute());
    if (nowPlaying === null) return;
    const timer = setInterval(() => setPosition(compute()), POSITION_TICK_MS);
    return () => clearInterval(timer);
    // `compute` reads only these three.
  }, [nowPlaying, now, offset]);

  return position;
}
