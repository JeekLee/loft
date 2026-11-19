import { expect, it } from 'vitest';
import { easelPlacements, withEasels } from './easels';
import { availableInteraction, hitTarget } from './interaction';
import { loadTestMap } from './testing/maps';
const map = await loadTestMap('floor-template');
const ctx = { occupied: new Set<string>(), seatedOn: null };
it('places one non-colliding easel right of each 2F+ door, never on 1F or flag off', () => {
  expect(easelPlacements(map, 1, true)).toEqual([]);
  expect(easelPlacements(map, 2, false)).toEqual([]);
  const placements = easelPlacements(map, 2, true);
  expect(placements).toHaveLength(map.doors.filter(d => d.target.startsWith('studio:')).length);
  for (const p of placements) {
    const door = map.doors.find(d => d.slot === p.slot)!;
    expect(p.x).toBe(door.rect.x + door.rect.width + map.tile / 2);
    expect(p.y).toBe(door.rect.y);
  }
  expect(withEasels(map, 2, true).collision).toBe(map.collision);
});
it('selects the nearest easel, keeps door E and resolves an equal distance in favour of the door', () => {
  const decorated = withEasels(map, 2, true);
  const p = easelPlacements(map, 2, true)[0]!;
  const door = map.doors.find(d => d.slot === p.slot)!;
  expect(availableInteraction(decorated, { x: door.rect.x + door.rect.width / 2, y: door.rect.y + 8 }, ctx)).toEqual({ kind: 'door', target: door.target });
  expect(availableInteraction(decorated, { x: p.x, y: p.y + 8 }, ctx)).toEqual({ kind: 'easel', slot: p.slot });
  expect(hitTarget(decorated, { x: p.x, y: p.y - 16 })).toEqual({ kind: 'easel', slot: p.slot });
  // At the shared edge only the easel remains in reach under the server door-cell rule.
  expect(availableInteraction(decorated, { x: door.rect.x + door.rect.width, y: door.rect.y + 8 }, ctx)).toEqual({ kind: 'easel', slot: p.slot });
  // Equal rectangle distance in the door cell: the door retains stable priority.
  const tied = { ...decorated, easels: [{ slot: p.slot, rect: { ...door.rect } }] };
  expect(availableInteraction(tied, { x: door.rect.x + 24, y: door.rect.y + 8 }, ctx)).toEqual({ kind: 'door', target: door.target });
});
