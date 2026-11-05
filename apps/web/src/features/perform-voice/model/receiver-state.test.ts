import { describe, expect, it } from "vitest";
import { createMarginWindow, createReorderQueue } from "./receiver-state";

describe("reordering", () => {
  it("holds startup and gaps, learns reordered depth with a 120 ms cap, drops duplicates", () => {
    const emitted: number[] = [];
    const q = createReorderQueue((p) => emitted.push(p.rtp));
    const packet = (rtp: number) => ({ rtp, sample: rtp, data: new Uint8Array([0]), duration: 960 });
    q.push(packet(960), 0); q.push(packet(0), 10);
    q.pump(39); expect(emitted).toEqual([]);
    q.pump(40); expect(emitted).toEqual([0, 960]);
    q.push(packet(2880), 50); q.pump(80); expect(emitted).toHaveLength(2);
    q.push(packet(1920), 85); q.pump(85); expect(emitted).toEqual([0, 960, 1920, 2880]);
    q.push(packet(0), 90); expect(q.waitMs()).toBe(40);
    q.push(packet(19200), 100); q.push(packet(9600), 101); expect(q.waitMs()).toBe(120);
  });
  it("learns reordered packets that arrived after the previous wait expired", () => {
    const q = createReorderQueue(() => {});
    const p = (rtp: number) => ({ rtp, sample: rtp, duration: 960, data: new Uint8Array() });
    q.push(p(0), 0); q.pump(40); q.push(p(4800), 50); q.pump(90);
    q.push(p(960), 100); expect(q.waitMs()).toBe(100);
  });
  it("skips missing data after the wait without moving the song position", () => {
    const out: number[] = [];
    const q = createReorderQueue((p) => out.push(p.sample));
    q.push({ rtp: 0, sample: 1000, duration: 960, data: new Uint8Array() }, 0); q.pump(40);
    q.push({ rtp: 1920, sample: 2920, duration: 960, data: new Uint8Array() }, 50);
    q.pump(89); expect(out).toEqual([1000]); q.pump(90); expect(out).toEqual([1000, 2920]);
  });
});
describe("margin reporting (R20)", () => {
  it("sends the first unhealthy report immediately, without a previous report to throttle", () => {
    const w = createMarginWindow(100); w.add(50); expect(w.poll(101)?.p01MarginMs).toBe(50);
  });
  it("computes min/p01 and windows, sends at 5 s with early poor-margin reports >=4 s apart", () => {
    const w = createMarginWindow(0);
    for (let i = 0; i < 100; i++) w.add(200 + i);
    expect(w.poll(4999)).toBeNull();
    expect(w.poll(5000)).toEqual({ chunks: 100, lateChunks: 0, minMarginMs: 200, p01MarginMs: 200 });
    w.add(-10); expect(w.poll(8000)).toBeNull();
    expect(w.poll(9000)).toEqual({ chunks: 1, lateChunks: 1, minMarginMs: -10, p01MarginMs: -10 });
    expect(w.poll(14000)).toBeNull();
  });
});
