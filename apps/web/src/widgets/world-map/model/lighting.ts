import type { Rect } from "./map-format";

/** Shared map night tint opacity. Locally emissive filled plates are excluded. */
export const NIGHT_ALPHA = 0.42;

/** Positive mask rectangles outside emissive surfaces, supported by WebGL AND Canvas.
 * Horizontal sweep bands avoid inverted stencil masks (unsupported by Phaser Canvas).
 */
export function litMapRegions(width: number, height: number, cutouts: readonly Rect[]): Rect[] {
  const ys = [...new Set([0, height, ...cutouts.flatMap(r => [r.y, r.y + r.height])])].sort((a, b) => a - b);
  const regions: Rect[] = [];
  for (let i = 1; i < ys.length; i++) {
    const y = ys[i - 1]!, bottom = ys[i]!;
    let x = 0;
    const holes = cutouts.filter(r => r.y < bottom && r.y + r.height > y).sort((a, b) => a.x - b.x);
    for (const hole of holes) {
      if (hole.x > x) regions.push({ x, y, width: hole.x - x, height: bottom - y });
      x = Math.max(x, hole.x + hole.width);
    }
    if (x < width) regions.push({ x, y, width: width - x, height: bottom - y });
  }
  return regions;
}

/** Match the original plate's one-pixel chamfer exactly. */
export function plateLightCutouts(rect: Rect): Rect[] {
  return [
    { x: rect.x + 1, y: rect.y, width: rect.width - 2, height: 1 },
    { x: rect.x, y: rect.y + 1, width: rect.width, height: rect.height - 2 },
    { x: rect.x + 1, y: rect.y + rect.height - 1, width: rect.width - 2, height: 1 },
  ];
}
