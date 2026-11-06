type Viewport = EventTarget & { readonly height: number; readonly offsetTop: number; readonly scale: number };

/** Move only floating chrome: the map's layout viewport and camera stay stable.
 * Android resizes-content already reduces layoutHeight, giving zero occlusion.
 * Injected capabilities also let tests simulate Safari's keyboard and focus pan.
 */
export function attachPhoneViewport({ viewport, events, layoutHeight, editing, requestFrame, cancelFrame, write }: {
  viewport: Viewport | null;
  events: EventTarget;
  layoutHeight: () => number;
  editing: () => boolean;
  requestFrame: (callback: FrameRequestCallback) => number;
  cancelFrame: (id: number) => void;
  write: (bottom: number) => void;
}): () => void {
  if (!viewport) return () => {};
  let frame: number | undefined;
  let previous: number | undefined;
  const update = () => {
    frame = undefined;
    // Pinch zoom and toolbar changes must not masquerade as a keyboard.
    const bottom = editing() && viewport.scale === 1
      ? Math.max(0, Math.round(layoutHeight() - viewport.height - viewport.offsetTop)) : 0;
    if (bottom === previous) return;
    previous = bottom;
    write(bottom);
  };
  const schedule = () => { frame ??= requestFrame(update); };
  viewport.addEventListener("resize", schedule);
  viewport.addEventListener("scroll", schedule);
  events.addEventListener("focusin", schedule);
  events.addEventListener("focusout", schedule);
  schedule();
  return () => {
    if (frame !== undefined) cancelFrame(frame);
    viewport.removeEventListener("resize", schedule);
    viewport.removeEventListener("scroll", schedule);
    events.removeEventListener("focusin", schedule);
    events.removeEventListener("focusout", schedule);
  };
}
