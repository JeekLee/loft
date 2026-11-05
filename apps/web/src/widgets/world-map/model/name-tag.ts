import { labelDepth } from "./depth";

/** Bottom-anchored name and optional away line, both above the head and the map's night tint. */
export function layoutNameTag(feetY: number, bottom: number, away: boolean, awayLineHeight: number) {
  return {
    nameY: away ? bottom - awayLineHeight - 1 : bottom,
    awayY: away ? bottom : null,
    depth: labelDepth(feetY),
  };
}
