type Point = { x: number; y: number };
type Sprite = { userId: string; bounds: Point & { width: number; height: number } };
/** Avatars must be in actual rendered back-to-front order, including equal-depth display-list ties. */
export function routePersonClick({ enabled, selfUserId, avatars, point, door = false, onPerson, walk }: {
  door?: boolean; enabled: boolean; selfUserId: string | null; avatars: Sprite[]; point: Point;
  onPerson: (userId: string) => void; walk: (point: Point) => void;
}) {
  // A door keeps its explicit click action even when someone stands in front of it.
  const hit = enabled && !door ? avatars.findLast(({ bounds: b }) => point.x >= b.x && point.x <= b.x + b.width && point.y >= b.y && point.y <= b.y + b.height) : undefined;
  if (hit && hit.userId !== selfUserId) onPerson(hit.userId);
  else walk(point);
}
