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
    case "standing":
      return DEPTH.sorted + prop.bottom;
  }
}

/**
 * A seated avatar is drawn just above the seat prop under its seat point (M2a: "a seated avatar is drawn just
 * above its seat prop"); with no prop there, just above the seat cell's foot line.
 */
export function seatedDepth(map: Pick<MapModel, "props" | "tile">, seat: MapSeat): number {
  let under: MapProp | null = null;
  for (const p of map.props) {
    if (p.kind !== "standing") continue;
    if (seat.x < p.x || seat.x >= p.x + p.width || seat.y < p.y || seat.y >= p.bottom) continue;
    if (!under || p.bottom > under.bottom) under = p;
  }
  if (under) return propDepth(under) + 0.5;
  return avatarDepth((Math.floor(seat.y / map.tile) + 1) * map.tile) + 0.5;
}

export const labelDepth = (feetY: number) => DEPTH.labels + feetY;
