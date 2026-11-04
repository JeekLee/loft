/**
 * How the map sits in the canvas (M2b R4, user decision). Pure: the engine applies it on every resize and floor
 * change.
 *
 * - zoom = the largest whole number at which the whole map fits on both axes, kept within 2..4 (never fractional,
 *   so pixel art stays crisp; the floor of 2 keeps 32 px avatars readable on a phone where the fit would be 0–1).
 * - Per axis: when the zoomed map fits, the camera viewport is exactly the map, centred in the view, and that axis
 *   never scrolls (outside the viewport is the canvas background, the `bg` token: "outside the building"). When it
 *   does not fit, the viewport spans the whole view on that axis and the camera follows the avatar, clamped to the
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

export function frameCamera(view: { viewW: number; viewH: number }, map: { mapW: number; mapH: number }): CameraFrame {
  const fit = Math.floor(Math.min(view.viewW / map.mapW, view.viewH / map.mapH));
  const zoom = Number.isFinite(fit) ? Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, fit)) : MAX_ZOOM;
  const axis = (viewPx: number, mapPx: number) => {
    const size = mapPx * zoom;
    return size <= viewPx
      ? { offset: Math.floor((viewPx - size) / 2), size, follow: false }
      : { offset: 0, size: viewPx, follow: true };
  };
  const x = axis(view.viewW, map.mapW);
  const y = axis(view.viewH, map.mapH);
  return {
    zoom,
    viewport: { x: x.offset, y: y.offset, width: x.size, height: y.size },
    follow: { x: x.follow, y: y.follow },
  };
}
