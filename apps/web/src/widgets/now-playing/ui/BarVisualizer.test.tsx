// @vitest-environment jsdom
import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { SILENT_FRAMES_BEFORE_FALLBACK } from "../model/visualizer";
import { BarVisualizer } from "./BarVisualizer";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

/** rAF run by hand, and an analyser whose next frame's bins the test sets. */
function harness() {
  let pending: FrameRequestCallback | null = null;
  vi.stubGlobal("requestAnimationFrame", (cb: FrameRequestCallback) => {
    pending = cb;
    return 1;
  });
  vi.stubGlobal("cancelAnimationFrame", () => {
    pending = null;
  });
  let level = 0;
  const analyser = {
    frequencyBinCount: 32,
    getByteFrequencyData: (bins: Uint8Array) => bins.fill(level),
  } as unknown as AnalyserNode;
  const frames = (count: number, value: number) =>
    act(() => {
      level = value;
      for (let i = 0; i < count; i += 1) pending?.(0);
    });
  return { analyser, frames };
}

const bars = () => [...screen.getByTestId("visualizer").children] as HTMLElement[];

describe("BarVisualizer (review M5)", () => {
  it("clears the live bar heights when it falls back to the decorative animation", () => {
    const { analyser, frames } = harness();
    render(<BarVisualizer analyser={analyser} playing />);
    frames(1, 128);
    expect(screen.getByTestId("visualizer").getAttribute("data-mode")).toBe("live");
    expect(bars()[0]!.style.transform).toMatch(/^scaleY\(0\.5/u);
    frames(SILENT_FRAMES_BEFORE_FALLBACK, 0);
    expect(screen.getByTestId("visualizer").getAttribute("data-mode")).toBe("decorative");
    for (const bar of bars()) expect(bar.style.transform).toBe("");
    frames(1, 255);
    expect(screen.getByTestId("visualizer").getAttribute("data-mode")).toBe("live");
  });
});
