type Rect = { left: number; top: number; right: number; bottom: number };
const GAP = 16;
const clamp = (value: number, min: number, max: number) => Math.max(min, Math.min(value, Math.max(min, max)));

/**
 * R22: the avatar popover sits beside the click point (right, or flipped left when there is no room), its top a
 * little above the pointer, and is clamped into the visible map viewport.
 */
export function placePopover(anchor: { x: number; y: number }, size: { width: number; height: number }, bounds: Rect): { left: number; top: number } {
  const right = anchor.x + GAP;
  const left = right + size.width <= bounds.right ? right : anchor.x - GAP - size.width;
  return {
    left: clamp(left, bounds.left, bounds.right - size.width),
    top: clamp(anchor.y - GAP, bounds.top, bounds.bottom - size.height),
  };
}

/** The visible map: the map canvas, minus a floating side panel that covers its right part (desktop shell). */
export function mapViewport(doc: Document = document): Rect {
  const view = { left: 0, top: 0, right: doc.defaultView?.innerWidth ?? 0, bottom: doc.defaultView?.innerHeight ?? 0 };
  const map = doc.querySelector("[data-world-map-canvas]")?.getBoundingClientRect();
  const bounds = map && map.width > 0 ? { left: Math.max(view.left, map.left), top: Math.max(view.top, map.top), right: Math.min(view.right, map.right), bottom: Math.min(view.bottom, map.bottom) } : view;
  const panel = doc.querySelector("[data-shell-panel]")?.getBoundingClientRect();
  if (panel && panel.width > 0 && panel.left > (bounds.left + bounds.right) / 2 && panel.left < bounds.right) bounds.right = panel.left;
  return bounds;
}
