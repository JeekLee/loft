import type { Point, Rect } from "./map-format";

/** Text dimensions are screen pixels; viewport and anchor are map pixels. */
export function layoutPrompt(anchor: Point, size: { width: number; height: number }, viewport: Rect, zoom: number): Point {
  const margin = 4 / zoom;
  const width = size.width / zoom;
  const height = size.height / zoom;
  const clamp = (value: number, min: number, max: number) => Math.max(min, Math.min(value, Math.max(min, max)));
  return {
    x: clamp(anchor.x - width / 2, viewport.x + margin, viewport.x + viewport.width - width - margin),
    y: clamp(anchor.y, viewport.y + margin, viewport.y + viewport.height - height - margin),
  };
}
