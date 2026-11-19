import { NeonSign } from "@loft/protocol";
import type { MapModel } from "./map-format";

/** Door-local dimensions, in map pixels: the sign fits the door and has no unlit backing. */
export function neonLayout(map: MapModel, slots: Readonly<Record<number, { studioId: string }>>, neons: Readonly<Record<string, NeonSign>>) {
  return map.doors.flatMap(door => {
    const publicNumber = /^public-studio:([12])$/.exec(door.target)?.[1];
    const studioId = publicNumber ? `public-${publicNumber}` : door.slot !== null ? slots[door.slot]?.studioId : undefined;
    if (!studioId) return [];
    const sign = neons[studioId];
    if (sign !== NeonSign.LIVE && sign !== NeonSign.LISTEN) return [];
    const prop = door.slot !== null ? map.props.find(p => p.slot === door.slot) : map.props.find(p => p.name === `public-studio-door-${publicNumber}`);
    const rect = prop ?? door.rect;
    return [{ studioId, text: sign === NeonSign.LIVE ? "LIVE" : "LISTEN", x: rect.x + rect.width / 2, y: rect.y - 2, width: rect.width, height: 7 }];
  });
}

/** One dim render frame; each sign draws a fresh independent 8–20s deadline. No timers survive scene changes. */
export function createNeonFlicker({ now, random }: { now: () => number; random: () => number }) {
  const deadlines = new Map<string, number>();
  const next = () => now() + 8000 + random() * 12000;
  return {
    alpha(id: string, reducedMotion: boolean) {
      if (reducedMotion) { deadlines.delete(id); return 1; }
      const deadline = deadlines.get(id);
      if (deadline === undefined) { deadlines.set(id, next()); return 1; }
      if (now() < deadline) return 1;
      deadlines.set(id, next());
      return 0.25;
    },
    retain(ids: readonly string[]) {
      const keep = new Set(ids);
      for (const id of deadlines.keys()) if (!keep.has(id)) deadlines.delete(id);
    },
  };
}
