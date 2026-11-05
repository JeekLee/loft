import { describe, expect, it } from "vitest";

import { analyseBeat, summariseErrors, tone } from "../e2e/live/perform-measurement";

describe("F10 final-mix measurement", () => {
  it("recovers signed delay in a mixed, attenuated signal", () => {
    const pcm = new Float32Array(48000);
    pcm.set(tone(600), 12000);
    const voice = tone(2400);
    for (let i = 0; i < voice.length; i++) pcm[12000 + 720 + i]! += voice[i]! * 0.8;
    const result = analyseBeat(pcm, 48000, 12000, 600, 2400);
    expect(result.kind).toBe("ok");
    expect(result.errorMs).toBeCloseTo(15, 0);
  });
  it("never counts a missing or fragmentary beep as an aligned beat", () => {
    const pcm = new Float32Array(48000);
    pcm.set(tone(600), 12000);
    expect(analyseBeat(pcm, 48000, 12000, 600, 2400).kind).toBe("missing");
    const beep = tone(2400);
    for (let i = 0; i < beep.length; i++) beep[i]! *= 0.4;
    for (let i = 0; i < beep.length; i++) pcm[12000 + i]! += beep[i]!;
    expect(analyseBeat(pcm, 48000, 12000, 600, 2400).kind).toBe("partial");
  });
  it("reports absolute nearest-rank percentiles and refuses empty measurements", () => {
    expect(summariseErrors([-1, 2, -30, 4])).toEqual({ n: 4, p50: 2, p95: 30, max: 30 });
    expect(() => summariseErrors([])).toThrow();
  });
});

it("detects all eight beat identities and both error signs without frequency bias", () => {
  for (let beat = 0; beat < 8; beat++) for (const delay of [-17, 0, 29, 70]) {
    const pcm = new Float32Array(48000), click = tone(500 + beat * 150), beep = tone(2000 + beat * 300);
    pcm.set(click, 16000);
    for (let i = 0; i < beep.length; i++) pcm[16000 + delay * 48 + i]! += beep[i]!;
    const result = analyseBeat(pcm, 48000, 16000, 500 + beat * 150, 2000 + beat * 300);
    expect(result.errorMs).toBeCloseTo(delay, 0);
    expect(result.kind).toBe(delay === 70 ? "late" : "ok");
  }
});
