import type { Point, Rect } from "./map-format";

/** Text dimensions are screen pixels; viewport and feet anchor are map pixels. The gap is always 8 screen pixels. */
export function layoutPrompt(anchor: Point, size: { width: number; height: number }, viewport: Rect, zoom: number): Point {
  const margin = 4 / zoom;
  const width = size.width / zoom;
  const height = size.height / zoom;
  const clamp = (value: number, min: number, max: number) => Math.max(min, Math.min(value, Math.max(min, max)));
  return {
    x: clamp(anchor.x - width / 2, viewport.x + margin, viewport.x + viewport.width - width - margin),
    y: clamp(anchor.y + 8 / zoom, viewport.y + margin, viewport.y + viewport.height - height - margin),
  };
}


/** Phaser's advance width and sample-font ascent do not necessarily contain the actual glyph ink. */
export function promptTextStyle(ink: Pick<TextMetrics, "width" | "actualBoundingBoxLeft" | "actualBoundingBoxRight" | "actualBoundingBoxAscent" | "actualBoundingBoxDescent">) {
  const ascent = Math.ceil(ink.actualBoundingBoxAscent);
  const descent = Math.ceil(ink.actualBoundingBoxDescent);
  return {
    padding: {
      left: 8 + Math.ceil(Math.max(0, ink.actualBoundingBoxLeft)),
      right: 8 + Math.ceil(Math.max(0, ink.actualBoundingBoxRight - ink.width)),
      top: 4,
      bottom: 4,
    },
    metrics: { ascent, descent, fontSize: ascent + descent },
  };
}


/** Move only the prompt, never the camera/canvas, around screen overlays (rectangles in map units). */
export function avoidPromptOverlays(anchor: Point, size: { width: number; height: number }, viewport: Rect, zoom: number, blockers: readonly Rect[]): Point {
  const initial = layoutPrompt(anchor, size, viewport, zoom);
  const width = size.width / zoom;
  const height = size.height / zoom;
  const gap = 4 / zoom;
  const xs = [initial.x, ...blockers.flatMap(b => [b.x - width - gap, b.x + b.width + gap])];
  const ys = [initial.y, ...blockers.flatMap(b => [b.y - height - gap, b.y + b.height + gap])];
  const candidates = xs.flatMap(x => ys.map(y => ({ x, y }))).filter(p =>
    p.x >= viewport.x + gap && p.y >= viewport.y + gap &&
    p.x + width <= viewport.x + viewport.width - gap && p.y + height <= viewport.y + viewport.height - gap &&
    blockers.every(b => p.x + width <= b.x || p.x >= b.x + b.width || p.y + height <= b.y || p.y >= b.y + b.height));
  candidates.sort((a, b) => Math.hypot(a.x - initial.x, a.y - initial.y) - Math.hypot(b.x - initial.x, b.y - initial.y));
  return candidates[0] ?? initial;
}
