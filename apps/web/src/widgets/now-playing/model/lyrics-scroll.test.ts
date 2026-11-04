import { describe, expect, it } from "vitest";

import { textLyricsScrollTop } from "./lyrics-scroll";

describe("textLyricsScrollTop (text lyrics scroll slowly with the song)", () => {
  it("maps the song's progress onto the scrollable height", () => {
    expect(textLyricsScrollTop(0, 200_000, 1000, 200)).toBe(0);
    expect(textLyricsScrollTop(100_000, 200_000, 1000, 200)).toBe(400);
    expect(textLyricsScrollTop(200_000, 200_000, 1000, 200)).toBe(800);
  });

  it("clamps before the start, after the end, and when nothing overflows", () => {
    expect(textLyricsScrollTop(-500, 200_000, 1000, 200)).toBe(0);
    expect(textLyricsScrollTop(300_000, 200_000, 1000, 200)).toBe(800);
    expect(textLyricsScrollTop(100_000, 200_000, 150, 200)).toBe(0);
    expect(textLyricsScrollTop(100_000, 0, 1000, 200)).toBe(0);
  });
});
