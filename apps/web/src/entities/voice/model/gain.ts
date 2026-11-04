/** Hearing radii from the latest `VoiceAudibleSet` (server config is the only source, ruling R1). */
export type GainRadii = { fullGainRadiusPx: number; leaveRadiusPx: number };

/**
 * Playback gain of one audible participant (`voice.proto` VoiceAudibleSet): 1 in the same room, otherwise
 * `clamp((leave - d) / (leave - full), 0, 1)` for the feet distance `d` in world pixels. `null` distance (no
 * known position on this floor) is silent outside a room.
 */
export function distanceGain(distance: number | null, radii: GainRadii, sameRoom: boolean): number {
  if (sameRoom) return 1;
  if (distance === null) return 0;
  const { fullGainRadiusPx: full, leaveRadiusPx: leave } = radii;
  if (distance <= full) return 1;
  if (distance >= leave) return 0;
  return Math.min(1, Math.max(0, (leave - distance) / (leave - full)));
}
