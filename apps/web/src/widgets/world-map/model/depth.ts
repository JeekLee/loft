import type { MapModel, MapProp, MapSeat } from "./map-format";

/**
 * Draw order. Avatars and standing props share one band sorted by their foot line (avatar feet y, prop bottom
 * edge: props are anchored bottom-left so the bottom edge is where their footprint meets the floor). M2a's
 * binding layer order: tile layers, underlay props, wall-mounted / ceiling props, y-sorted props + avatars,
 * the additive light layer, the night tint, the frame shade (M2b), then name tags and bubbles (readable above everything).
 */
export const DEPTH = {
  floor: 0,
  walls: 1,
  underlay: 2,
  wall: 3,
  shadow: 4,
  sorted: 1_000,
  light: 100_000,
  night: 100_001,
  /** Soft shade along the map frame (M2b), over the tint, under the labels. */
  vignette: 100_002,
  labels: 200_000,
  /** Interaction text stays above y-sorted names, bubbles and emotes across the entire map. */
  prompt: 300_000,
} as const;

export const avatarDepth = (feetY: number) => DEPTH.sorted + feetY;

export function propDepth(prop: MapProp): number {
  switch (prop.kind) {
    case "underlay":
      return DEPTH.underlay;
    case "wall":
      return DEPTH.wall;
    case "standing": {
      // The backrest is nearest the viewer for an up-facing sitter. Other
      // facings put the seat lip / near arm in front. Keep both below
      // the foot line so a standing avatar at exactly that y stays in front.
      const nearer = prop.partFacing === "up" ? prop.seatPart === "back" : prop.seatPart === "front";
      return avatarDepth(prop.bottom) + (prop.seatPart ? (nearer ? -0.25 : -0.75) : 0);
    }
  }
}

/** Seat ownership is explicit; overlapping rugs, desks and props never choose the depth. */
export function seatedDepth(map: Pick<MapModel, "props" | "tile">, seat: MapSeat): number {
  const owner = map.props.find((p) => p.id === seat.seatOf && p.kind === "standing");
  if (owner) return avatarDepth(owner.bottom) + (owner.seatPart === "back" ? -0.5 : 0.5);
  return avatarDepth((Math.floor(seat.y / map.tile) + 1) * map.tile) + 0.5;
}

export const labelDepth = (feetY: number) => DEPTH.labels + feetY;
