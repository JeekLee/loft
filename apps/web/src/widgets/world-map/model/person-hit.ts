type Point = { x: number; y: number };
type Sprite = { userId: string; bounds: Point & { width: number; height: number }; depth: number };
/** Route the rendered sprite hit, rather than a stale server position or the name label. */
export function routePersonClick({ enabled, selfUserId, avatars, point, onPerson, walk }: {
  enabled: boolean; selfUserId: string | null; avatars: Sprite[]; point: Point;
  onPerson: (userId: string) => void; walk: (point: Point) => void;
}) {
  const hit = enabled ? avatars.filter(({ bounds: b }) => point.x >= b.x && point.x <= b.x + b.width && point.y >= b.y && point.y <= b.y + b.height).sort((a, b) => b.depth - a.depth)[0] : undefined;
  if (hit && hit.userId !== selfUserId) onPerson(hit.userId);
  else walk(point);
}
