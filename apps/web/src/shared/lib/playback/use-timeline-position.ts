import { useEffect, useState } from "react";
import { expectedPositionMs } from "./position";

type Timeline = { item: { durationMs: number }; startedAtServerMs: number; delayMs: number };
export const POSITION_TICK_MS = 250;
/** One presentation clock for cards, lyrics, hall and mini player; never drives the audio engine. */
export function useTimelinePosition(song: Timeline | null, now: () => number, offset: number | null) {
  const position = () => song ? Math.min(song.item.durationMs, Math.max(0, expectedPositionMs(song, now(), offset))) : 0;
  const [value, setValue] = useState(position);
  useEffect(() => {
    const update = () => setValue(song ? Math.min(song.item.durationMs, Math.max(0, expectedPositionMs(song, now(), offset))) : 0);
    update();
    if (!song) return;
    const timer = setInterval(update, POSITION_TICK_MS);
    return () => clearInterval(timer);
  }, [song, now, offset]);
  return value;
}
