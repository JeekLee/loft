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
