import { describe, expect, it } from "vitest";

import { captureSongSample, findMarker, markerTone, unwrapRtp } from "./timing";

describe("perform sender clock lock", () => {
  it("subtracts calibrated round trip from the captured song position", () => {
    expect(captureSongSample({ songPosAt: (t: number) => t * 1000 }, 2, 120)).toBe(90240);
    expect(captureSongSample({ songPosAt: () => 30 }, 0, 120)).toBeNull();
  });
  it("locks synthetic markers in decoded RTP coordinates despite phase and background", () => {
    for (const frequency of [1000, 1600]) {
      const pcm = new Float32Array(48000);
      const tone = markerTone(frequency);
      pcm.set(tone, 12293);
      for (let i = 0; i < pcm.length; i++) pcm[i]! += 0.00001 * Math.sin(i * 0.19);
      expect(Math.abs(findMarker(pcm, frequency)!.offset - 12293)).toBeLessThanOrEqual(2);
    }
    expect(findMarker(new Float32Array(4800), 1000)).toBeNull();
  });
  it("unwraps RTP timestamps in either direction across uint32 wrap", () => {
    expect(unwrapRtp(20, 0xfffffff0)).toBe(0x100000014);
    expect(unwrapRtp(0xfffffff0, 0x100000014)).toBe(0xfffffff0);
  });
});
