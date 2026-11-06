import { useClockOffset } from "@/entities/connection";
import type { NowPlaying } from "@/entities/playback";
import { useTimelinePosition } from "@/shared/lib/playback";
export { POSITION_TICK_MS } from "@/shared/lib/playback";
/** Timeline presentation is shared with the hall bar; a blocked player still shows the room position. */
export function useSongPosition(song: NowPlaying | null, now: () => number) {
  return useTimelinePosition(song, now, useClockOffset());
}
