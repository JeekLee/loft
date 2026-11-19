import type { MapModel, Rect } from './map-format';

export const EASEL_IMAGE = { kind: 'image', url: '/assets/art/props/easel/studio-easel.png', width: 32, height: 32 } as const;
/** One tile right of the door centre, feet on the door's floor line; ART anchor (16,32). */
export function easelPlacements(map: MapModel, floor: number, enabled: boolean) {
  if (!enabled || floor < 2) return [];
  return map.doors.flatMap(door => door.target.startsWith('studio:') && door.slot !== null ? [{
    slot: door.slot,
    x: door.rect.x + door.rect.width + map.tile / 2,
    y: door.rect.y,
  }] : []);
}
export function withEasels(map: MapModel, floor: number, enabled: boolean): MapModel {
  return { ...map, easels: easelPlacements(map, floor, enabled).map(p => ({ slot: p.slot,
    rect: { x: p.x - map.tile / 2, y: p.y, width: map.tile, height: map.tile } satisfies Rect,
  })) };
}
