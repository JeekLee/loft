import type { Rect } from "./map-format";
import { markerPulse } from "./quest-marker";

type Corner = "top-left" | "top-right" | "bottom-left" | "bottom-right";
/** The badge's centre overlaps the sprite frame corner; its dimensions remain screen pixels. */
export function notificationAnchor(bounds: Rect, zoom: number, corner: Corner = "top-left") {
  return {
    x: bounds.x + (corner.endsWith("right") ? bounds.width : 0),
    y: bounds.y + (corner.startsWith("bottom") ? bounds.height : 0),
    scale: 1 / zoom,
  };
}
type Target = {
  getBounds(): Rect;
  depth: number;
  once(event: "destroy", callback: () => void): unknown;
  off(event: "destroy", callback: () => void): unknown;
};
type Visual = {
  setPosition(x: number, y: number): unknown;
  setScale(scale: number): unknown;
  setDepth(depth: number): unknown;
  setVisible(visible: boolean): unknown;
  setAlpha(alpha: number): unknown;
  destroy(): void;
};
/** Renderer-neutral lifecycle: Phaser supplies the visual and tween; no independent frame loop. */
export function attachNotificationBadge(target: Target, options: {
  anchor?: Corner;
  /** Optional visible-content bounds for textures with transparent margins. */
  bounds?: () => Rect;
  visible: boolean | (() => boolean);
  visual: Visual;
  startPulse: (pulse: { alpha: number; duration: number }) => { destroy(): void };
}) {
  let disposed = false;
  let state = "";
  let tween: { destroy(): void } | null = null;
  const visual = options.visual;
  const destroy = () => {
    if (disposed) return;
    disposed = true;
    tween?.destroy();
    tween = null;
    target.off("destroy", destroy);
    visual.destroy();
  };
  target.once("destroy", destroy);
  visual.setVisible(false);
  return {
    destroy,
    isPulsing: () => tween !== null,
    update(zoom: number, reducedMotion: boolean) {
      if (disposed) return;
      const visible = typeof options.visible === "function" ? options.visible() : options.visible;
      const anchor = notificationAnchor(options.bounds?.() ?? target.getBounds(), zoom, options.anchor);
      visual.setPosition(anchor.x, anchor.y);
      visual.setScale(anchor.scale);
      visual.setDepth(target.depth + 0.1);
      visual.setVisible(visible);
      const pulse = markerPulse(visible, reducedMotion);
      const nextState = `${visible}:${pulse.animate}`;
      if (nextState === state) return;
      state = nextState;
      tween?.destroy();
      tween = null;
      visual.setAlpha(pulse.animate ? pulse.alpha : 1);
      if (pulse.animate) tween = options.startPulse({ alpha: 1, duration: pulse.duration });
    },
  };
}
