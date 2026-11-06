import { describe, expect, it, vi } from "vitest";
import { attachPhoneViewport } from "./phone-viewport";

function setup(viewportPresent = true) {
  const viewport = Object.assign(new EventTarget(), { height: 844, offsetTop: 0, scale: 1 });
  const events = new EventTarget();
  let layoutHeight = 844, editing = false;
  const frames = new Map<number, FrameRequestCallback>();
  let id = 0;
  const write = vi.fn();
  const cancelFrame = vi.fn((id: number) => { frames.delete(id); });
  const dispose = attachPhoneViewport({
    viewport: viewportPresent ? viewport : null, events,
    layoutHeight: () => layoutHeight, editing: () => editing,
    requestFrame: callback => { frames.set(++id, callback); return id; }, cancelFrame, write,
  });
  const flush = () => { const pending = [...frames.values()]; frames.clear(); pending.forEach(callback => callback(0)); };
  return { viewport, events, frames, write, dispose, cancelFrame, flush,
    edit: () => { editing = true; events.dispatchEvent(new Event("focusin")); },
    blur: () => { editing = false; events.dispatchEvent(new Event("focusout")); },
    layout: (height: number) => { layoutHeight = height; },
  };
}

describe("phone visual viewport", () => {
  it("batches resize/scroll and accounts for Safari's focus pan", () => {
    const f = setup();
    f.edit(); f.viewport.height = 480; f.viewport.offsetTop = 60;
    for (let i = 0; i < 20; i++) { f.viewport.dispatchEvent(new Event("resize")); f.viewport.dispatchEvent(new Event("scroll")); }
    expect(f.frames.size).toBe(1);
    f.flush();
    expect(f.write).toHaveBeenLastCalledWith(304);
    expect(f.write).toHaveBeenCalledTimes(1);
    f.viewport.dispatchEvent(new Event("scroll")); f.flush();
    expect(f.write).toHaveBeenCalledTimes(1);
    f.viewport.offsetTop = 100;
    f.viewport.dispatchEvent(new Event("scroll")); f.flush();
    expect(f.write).toHaveBeenLastCalledWith(264);
    f.dispose();
  });
  it("does not double-offset Android's resized layout viewport", () => {
    const f = setup(); f.edit(); f.layout(480); f.viewport.height = 480;
    f.viewport.dispatchEvent(new Event("resize")); f.flush();
    expect(f.write).toHaveBeenLastCalledWith(0);
    f.dispose();
  });
  it("ignores browser chrome without an editor, pinch zoom and negative occlusion", () => {
    const f = setup(); f.viewport.height = 700; f.flush();
    expect(f.write).toHaveBeenLastCalledWith(0);
    f.edit(); f.viewport.scale = 2; f.flush();
    expect(f.write).toHaveBeenLastCalledWith(0);
    f.viewport.scale = 1; f.viewport.height = 900; f.viewport.dispatchEvent(new Event("resize")); f.flush();
    expect(f.write).toHaveBeenLastCalledWith(0);
    f.dispose();
  });
  it("clears on blur and removes listeners and pending work on disposal", () => {
    const f = setup(); f.edit(); f.viewport.height = 480; f.flush();
    expect(f.write).toHaveBeenLastCalledWith(364);
    f.blur(); f.flush(); expect(f.write).toHaveBeenLastCalledWith(0);
    f.edit(); f.dispose(); expect(f.cancelFrame).toHaveBeenCalled();
    f.viewport.dispatchEvent(new Event("resize")); f.events.dispatchEvent(new Event("focusin"));
    expect(f.frames.size).toBe(0);
  });
  it("is a no-op without visualViewport", () => {
    const f = setup(false); f.edit(); f.flush();
    expect(f.write).not.toHaveBeenCalled(); f.dispose();
  });
});
