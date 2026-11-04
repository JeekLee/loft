import { describe, expect, it } from "vitest";

import { currentLineIndex, parseLrc } from "./lrc";

describe("parseLrc", () => {
  it("reads [mm:ss.xx] lines, sorted by time, and drops metadata tags and blank lines", () => {
    const text = "[ar:가수]\n[ti:노래]\n[00:12.50]둘째 줄\n[00:01.00]첫 줄\n\n[01:02.345]셋째 줄\n가사 없는 줄";
    expect(parseLrc(text)).toEqual([
      { timeMs: 1000, text: "첫 줄" },
      { timeMs: 12_500, text: "둘째 줄" },
      { timeMs: 62_345, text: "셋째 줄" },
    ]);
  });

  it("repeats a line that carries several time tags and keeps empty timed lines as pauses", () => {
    expect(parseLrc("[00:01][00:05.5]후렴\n[00:03]")).toEqual([
      { timeMs: 1000, text: "후렴" },
      { timeMs: 3000, text: "" },
      { timeMs: 5500, text: "후렴" },
    ]);
  });

  it("applies the [offset:+/-ms] tag (positive = lyrics earlier)", () => {
    expect(parseLrc("[offset:500]\n[00:02.00]a")).toEqual([{ timeMs: 1500, text: "a" }]);
    expect(parseLrc("[offset:-500]\n[00:02.00]a")).toEqual([{ timeMs: 2500, text: "a" }]);
  });

  it("returns an empty list for text without time tags", () => {
    expect(parseLrc("그냥 텍스트\n두 번째")).toEqual([]);
  });
});

describe("currentLineIndex", () => {
  const lines = parseLrc("[00:01]a\n[00:05]b\n[00:09]c");

  it("is -1 before the first line, then the last line whose time has come", () => {
    expect(currentLineIndex(lines, -200)).toBe(-1);
    expect(currentLineIndex(lines, 999)).toBe(-1);
    expect(currentLineIndex(lines, 1000)).toBe(0);
    expect(currentLineIndex(lines, 4999)).toBe(0);
    expect(currentLineIndex(lines, 5000)).toBe(1);
    expect(currentLineIndex(lines, 120_000)).toBe(2);
  });

  it("is -1 for no lines", () => {
    expect(currentLineIndex([], 1000)).toBe(-1);
  });
});
