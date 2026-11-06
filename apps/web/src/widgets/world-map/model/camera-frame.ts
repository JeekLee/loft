import { type Insets, zeroInsets } from "@/shared/lib/geometry";
/**
 * M8 A6: fit integer zoom 2..4 on the full canvas width and vertical safe height.
 * A fitting axis uses a centred map-sized viewport; an overflowing axis follows.
 * Horizontal panel avoidance is a follow offset, independent of viewport and zoom.
 * Top/bottom shell insets still protect HUD, notices and controls.
 */
export const MIN_ZOOM = 2;
export const MAX_ZOOM = 4;

export type CameraFrame = {
  zoom: number;
  /** The camera viewport in canvas pixels. */
  viewport: { x: number; y: number; width: number; height: number };
  /** Axes on which the map is larger than the view: the camera follows the avatar there. */
  follow: { x: boolean; y: boolean };
};

export function frameCamera(view: { viewW: number; viewH: number }, map: { mapW: number; mapH: number }, insets: Insets = zeroInsets): CameraFrame {
  const safeW = Math.max(0, view.viewW);
  const safeH = Math.max(0, view.viewH - insets.top - insets.bottom);
  const fit = Math.floor(Math.min(safeW / map.mapW, safeH / map.mapH));
  const zoom = Number.isFinite(fit) ? Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, fit)) : MAX_ZOOM;
  const axis = (viewPx: number, mapPx: number) => {
    const size = mapPx * zoom;
    return size <= viewPx
      ? { offset: Math.floor((viewPx - size) / 2), size, follow: false }
      : { offset: 0, size: viewPx, follow: true };
  };
  const x = axis(safeW, map.mapW);
  const y = axis(safeH, map.mapH);
  return {
    zoom,
    viewport: { x: x.offset, y: insets.top + y.offset, width: x.size, height: y.size },
    follow: { x: x.follow, y: y.follow },
  };
}

/** Follow offset in world pixels. Preserve the normal centre until the full 32px avatar
 * would meet the panel; then move the view without changing viewport or zoom. */
export function horizontalFollowOffset(frame: CameraFrame, mapW: number, avatarX: number, safeRight: number): number {
  const halfView = frame.viewport.width / (2 * frame.zoom);
  const normalCentre = frame.follow.x ? Math.max(halfView, Math.min(mapW - halfView, avatarX)) : mapW / 2;
  const visibleRight = (safeRight - frame.viewport.x - frame.viewport.width / 2) / frame.zoom;
  return avatarX - Math.max(normalCentre, avatarX + 16 - visibleRight);
}

/** Align post-clamp scroll in screen pixels; worldOrigin is getWorldPoint(0, 0). */
export function pixelAlignedScroll(worldOrigin: { x: number; y: number }, scroll: { x: number; y: number }, zoom: number) {
  const x = worldOrigin.x * zoom;
  const y = worldOrigin.y * zoom;
  return { x: scroll.x - (x - Math.round(x)) / zoom, y: scroll.y - (y - Math.round(y)) / zoom };
}
