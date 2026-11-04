import { describe, expect, it } from "vitest";

import { expectedPositionMs, songPositionMs } from "./position";

describe("songPositionMs (plan: serverNow − startedAt − D)", () => {
  it("is negative before the song starts for this listener", () => {
    expect(songPositionMs(10_000, 11_500, 500)).toBe(-2000);
  });

  it("is 0 exactly D after the server start", () => {
    expect(songPositionMs(12_000, 11_500, 500)).toBe(0);
  });

  it("subtracts the listener delay D (0 for the performer path, M6)", () => {
    expect(songPositionMs(100_000, 10_000, 500)).toBe(89_500);
    expect(songPositionMs(100_000, 10_000, 0)).toBe(90_000);
  });
});

describe("expectedPositionMs (client clock + estimated offset)", () => {
  const nowPlaying = { startedAtServerMs: 10_000, delayMs: 500 };

  it("turns the client clock into server time with the offset (server ahead +300 ms)", () => {
    expect(expectedPositionMs(nowPlaying, 99_700, 300)).toBe(89_500);
  });

  it("server behind (−300 ms)", () => {
    expect(expectedPositionMs(nowPlaying, 100_300, -300)).toBe(89_500);
  });

  it("assumes no offset until the first Pong", () => {
    expect(expectedPositionMs(nowPlaying, 100_000, null)).toBe(89_500);
  });
});
