import { describe, expect, it } from "vitest";

import { formatSongTime } from "./time";

describe("formatSongTime (m:ss)", () => {
  it.each([
    [0, "0:00"],
    [999, "0:00"],
    [1000, "0:01"],
    [83_000, "1:23"],
    [225_000, "3:45"],
    [1_200_000, "20:00"],
    [-1500, "0:00"],
    [Number.NaN, "0:00"],
  ])("%d ms → %s", (ms, text) => {
    expect(formatSongTime(ms)).toBe(text);
  });
});
