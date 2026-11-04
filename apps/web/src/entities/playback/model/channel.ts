import type { ChannelId } from "./types";

/** The hall channel: floor 1 outside the studios (ruling R11). */
export const HALL_CHANNEL: ChannelId = "hall";

export const studioChannel = (studioId: string): ChannelId => `studio:${studioId}`;

type PlaceView = {
  status: string;
  floor: { number: number } | null;
  studio: { studioId: string } | null;
};

/**
 * The playback channel of where I am (plan P7): inside a studio room = `studio:<id>`, floor 1 outside the rooms =
 * `hall`, any other place (2nd floor and up hallways) = none. Before the first join and after a refused join = none;
 * while the socket reconnects the place (and the music, on the local clock) stays.
 */
export function channelOf(place: PlaceView): ChannelId | null {
  if (place.status === "idle" || place.status === "rejected") return null;
  if (place.studio) return studioChannel(place.studio.studioId);
  if (place.floor?.number === 1) return HALL_CHANNEL;
  return null;
}
