import { type Insets, zeroInsets } from "@/shared/lib/geometry";
/**
 * How the map sits in the unobscured canvas region (M2b R4 / M8 I1). Zero insets reproduce legacy framing.
 * Pure: the engine applies it on every shell measurement, resize and floor
 * change.
 *
 * - zoom = the largest whole number at which the whole map fits on both axes, kept within 2..4 (never fractional,
 *   so pixel art stays crisp; the floor of 2 keeps 32 px avatars readable on a phone where the fit would be 0–1).
 * - Per axis: when the zoomed map fits, the camera viewport is exactly the map, centred in the safe view, and that axis
 *   never scrolls (outside the viewport is the canvas background, the `bg` token: "outside the building"). When it
 *   does not fit, the viewport spans the safe view on that axis and the camera follows the avatar, clamped to the
 *   map so no void shows.
 *
 * The viewport doubles as the clip for everything drawn in the world (lights, night tint): nothing outside it is
 * ever drawn, so no glow spills past the map edge.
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
  const safeW = Math.max(0, view.viewW - insets.left - insets.right);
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
    viewport: { x: insets.left + x.offset, y: insets.top + y.offset, width: x.size, height: y.size },
    follow: { x: x.follow, y: y.follow },
  };
}
