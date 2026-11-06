import { describe, expect, it, vi } from "vitest";
import { attachNotificationBadge, notificationAnchor } from "./notification-badge";

const bounds = { x: 160, y: 66, width: 32, height: 32 };
describe("notification badge sprite anchors", () => {
  for (const zoom of [2, 3, 4]) it(`uses the rendered object's corners at zoom ${zoom}`, () => {
    expect(notificationAnchor(bounds, zoom)).toEqual({ x: 160, y: 66, scale: 1 / zoom });
    expect(notificationAnchor(bounds, zoom, "top-right")).toEqual({ x: 192, y: 66, scale: 1 / zoom });
    expect(notificationAnchor(bounds, zoom, "bottom-left")).toEqual({ x: 160, y: 98, scale: 1 / zoom });
    expect(notificationAnchor(bounds, zoom, "bottom-right")).toEqual({ x: 192, y: 98, scale: 1 / zoom });
  });
});
function setup(visible: boolean | (() => boolean) = true, contentBounds?: () => typeof bounds) {
  let onDestroy = () => {};
  const target = { depth: 3, getBounds: () => bounds, once: vi.fn((_event: "destroy", callback: () => void) => { onDestroy = callback; }), off: vi.fn() };
  const visual = { setPosition: vi.fn(), setScale: vi.fn(), setDepth: vi.fn(), setVisible: vi.fn(), setAlpha: vi.fn(), destroy: vi.fn() };
  const stop = vi.fn();
  const startPulse = vi.fn(() => ({ destroy: stop }));
  const badge = attachNotificationBadge(target, { visible, visual, startPulse, bounds: contentBounds });
  return { badge, target, visual, startPulse, stop, destroyTarget: () => onDestroy() };
}
it("reads visibility, keeps screen size and follows the sprite just above its depth", () => {
  let visible = true;
  const { badge, visual, startPulse, stop } = setup(() => visible);
  badge.update(3, false);
  expect(visual.setPosition).toHaveBeenLastCalledWith(160, 66);
  expect(visual.setScale).toHaveBeenLastCalledWith(1 / 3);
  expect(visual.setDepth).toHaveBeenLastCalledWith(3.1);
  expect(visual.setVisible).toHaveBeenLastCalledWith(true);
  expect(startPulse).toHaveBeenCalledWith({ alpha: 1, duration: 700 });
  badge.update(3, false);
  expect(startPulse).toHaveBeenCalledTimes(1);
  visible = false;
  badge.update(2, false);
  expect(stop).toHaveBeenCalledTimes(1);
  expect(visual.setVisible).toHaveBeenLastCalledWith(false);
  visible = true;
  badge.update(4, false);
  expect(startPulse).toHaveBeenCalledTimes(2);
});
it("is fully bright and static under reduced motion, including live changes", () => {
  const { badge, visual, startPulse, stop } = setup();
  badge.update(2, true);
  expect(visual.setAlpha).toHaveBeenLastCalledWith(1);
  expect(startPulse).not.toHaveBeenCalled();
  badge.update(2, false);
  expect(visual.setAlpha).toHaveBeenLastCalledWith(0.72);
  expect(startPulse).toHaveBeenCalledTimes(1);
  badge.update(2, true);
  expect(stop).toHaveBeenCalledTimes(1);
  expect(visual.setAlpha).toHaveBeenLastCalledWith(1);
});
it("stays hidden for a boolean false source", () => {
  const { badge, visual, startPulse } = setup(false);
  badge.update(2, false);
  expect(visual.setVisible).toHaveBeenLastCalledWith(false);
  expect(startPulse).not.toHaveBeenCalled();
});
for (const reason of ["target", "map/scene"]) it(`destroys the visual/tween once on ${reason} disposal and ignores later updates`, () => {
  const { badge, visual, stop, target, destroyTarget } = setup();
  badge.update(2, false);
  if (reason === "target") destroyTarget(); else badge.destroy();
  badge.destroy();
  badge.update(4, false);
  expect(stop).toHaveBeenCalledTimes(1);
  expect(visual.destroy).toHaveBeenCalledTimes(1);
  expect(target.off).toHaveBeenCalledWith("destroy", badge.destroy);
  expect(visual.setPosition).toHaveBeenCalledTimes(1);
});
it("uses visible-content bounds when a sprite texture has transparent margins", () => {
  const { badge, visual } = setup(true, () => ({ x: 160, y: 37, width: 32, height: 26 }));
  badge.update(4, false);
  expect(visual.setPosition).toHaveBeenLastCalledWith(160, 37);
  badge.destroy();
});
