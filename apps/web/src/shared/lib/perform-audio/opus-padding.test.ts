import { describe, expect, it } from "vitest";

import { read, stamp } from "./opus-padding";

// 20 ms CELT frames; packing headers cover all four RFC 6716 codes.
const packets = [
  [0xf8, 1, 2],
  [0xf9, 1, 2, 3, 4],
  [0xfa, 1, 1, 2, 3],
  [0xfb, 2, 1, 2, 3, 4],
  [0xfb, 0x82, 1, 1, 2, 3],
  [0xfb, 0x42, 5, 1, 2, 3, 4, 0, 0, 0, 0, 0],
  [0xfb, 0xc2, 0, 1, 1, 2, 3],
];

describe("Opus song-position padding", () => {
  it.each(packets)("round trips packing %j without mutating the input", (...bytes) => {
    const input = new Uint8Array(bytes);
    const before = input.slice();
    for (const sample of [0, 1, 0x12345678, 0xffffffff]) {
      const padded = stamp(input, sample);
      expect(read(padded)).toBe(sample);
      expect(padded.at(0)! & 3).toBe(3);
      expect([...padded.slice(-5)]).toEqual([0x53, sample >>> 24, (sample >>> 16) & 255, (sample >>> 8) & 255, sample & 255]);
      expect(read(stamp(padded, 9))).toBe(9);
    }
    expect(input).toEqual(before);
  });

  it.each(packets)("returns null without a trailer: %j", (...bytes) => {
    expect(read(new Uint8Array(bytes))).toBeNull();
  });

  it("handles multi-byte frame lengths and padding counts", () => {
    const input = new Uint8Array([0xfa, 252, 0, ...new Uint8Array(252), ...new Uint8Array(300)]);
    expect(read(stamp(input, 48000))).toBe(48000);
    const padded = new Uint8Array([0xfb, 0x41, 255, 10, 7, ...new Uint8Array(264)]);
    expect(read(stamp(padded, 48000))).toBe(48000);
  });

  it("allows the 1275-byte per-frame boundary", () => {
    expect(read(stamp(new Uint8Array([0xf8, ...new Uint8Array(1275)]), 0xffffffff))).toBe(0xffffffff);
  });

  it.each([
    [], [0xf9, 1], [0xfa], [0xfa, 252], [0xfa, 10, 1], [0xfb], [0xfb, 0],
    [0xfb, 49], [0xfb, 7], [0xfb, 0x41, 255], [0xfb, 0x41, 5, 1],
    [0xfb, 0x82], [0xfb, 0x82, 10, 1], [0xf8, ...new Uint8Array(1276)],
  ])("rejects malformed framing", (...bytes) => {
    const input = new Uint8Array(bytes);
    expect(() => stamp(input, 0)).toThrow();
    expect(read(input)).toBeNull();
  });

  it.each([-1, 0x100000000, 1.5, NaN, Infinity])("rejects invalid sample %s", (sample) => {
    expect(() => stamp(new Uint8Array([0xf8, 1]), sample)).toThrow();
  });
});
