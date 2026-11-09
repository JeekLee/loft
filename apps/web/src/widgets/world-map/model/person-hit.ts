import type { MapController } from "./map-controller";

type Point = { x: number; y: number };
type Sprite = { userId: string; bounds: Point & { width: number; height: number } };
/** Avatars must be in actual rendered back-to-front order, including equal-depth display-list ties. */
export function routePersonClick({ enabled, selfUserId, avatars, point, controller, onPerson, walk }: {
  controller: Pick<MapController, "interactionAt"> | null; enabled: boolean; selfUserId: string | null; avatars: Sprite[]; point: Point;
  onPerson: (userId: string) => void; walk: (point: Point) => void;
}) {
  // Preserve every controller interaction; it owns eligibility, feature rules and approach paths.
  const hit = enabled && !controller?.interactionAt(point) ? avatars.findLast(({ bounds: b }) => point.x >= b.x && point.x <= b.x + b.width && point.y >= b.y && point.y <= b.y + b.height) : undefined;
  if (hit && hit.userId !== selfUserId) onPerson(hit.userId);
  else walk(point);
}
