import { describe, expect, it } from "vitest";

import { barLevels, createSilenceWatch, SILENT_FRAMES_BEFORE_FALLBACK } from "./visualizer";

describe("barLevels", () => {
  it("averages the frequency bins into N bars of 0..1", () => {
    const bins = new Uint8Array([255, 255, 0, 0, 51, 51, 102, 102]);
    expect(barLevels(bins, 4)).toEqual([1, 0, 0.2, 0.4]);
  });

  it("gives zero bars for no bins", () => {
    expect(barLevels(new Uint8Array(0), 3)).toEqual([0, 0, 0]);
  });
});

describe("createSilenceWatch (CORS-blocked analyser reads zeros)", () => {
  it("falls back after a run of all-zero frames while playing, and recovers on sound", () => {
    const watch = createSilenceWatch();
    const zero = new Uint8Array(8);
    for (let i = 0; i < SILENT_FRAMES_BEFORE_FALLBACK - 1; i += 1) expect(watch.frame(zero, true)).toBe(false);
    expect(watch.frame(zero, true)).toBe(true);
    expect(watch.frame(new Uint8Array([0, 9]), true)).toBe(false);
  });

  it("does not count frames while not playing (a paused or waiting song is silent on purpose)", () => {
    const watch = createSilenceWatch();
    const zero = new Uint8Array(8);
    for (let i = 0; i < SILENT_FRAMES_BEFORE_FALLBACK * 2; i += 1) expect(watch.frame(zero, false)).toBe(false);
  });
});
