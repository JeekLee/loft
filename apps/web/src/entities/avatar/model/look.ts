import type { AvatarDirection, AvatarManifest } from "./manifest";

/** One option per axis, chosen by `random()` in [0, 1) (injected: tests pass a fixed source). */
export function randomLook(manifest: AvatarManifest, random: () => number): Record<string, string> {
  const look: Record<string, string> = {};
  for (const axis of manifest.axes) {
    const index = Math.min(axis.options.length - 1, Math.floor(random() * axis.options.length));
    const option = axis.options[index];
    if (option) look[axis.id] = option.id;
  }
  return look;
}

/** Turning order of the preview: facing the viewer, then clockwise (down → left → up → right). */
const TURN: readonly AvatarDirection[] = ["down", "left", "up", "right"];

/** The next direction to show after a "rotate" press (only directions the manifest draws). */
export function nextDirection(manifest: AvatarManifest, current: AvatarDirection): AvatarDirection {
  const order = TURN.filter((d) => manifest.directions.includes(d));
  const index = order.indexOf(current);
  return order[(index + 1) % order.length] ?? current;
}
