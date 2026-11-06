import { describe, expect, it } from "vitest";
import source from "./ring-worklet.js?raw";

type Ring = { port: { onmessage: (event: { data: object }) => void; postMessage: (v: unknown) => void }; process(i: unknown[], o: Float32Array[][]): boolean };
function harness(startFrame = 0) {
  let frame = startFrame;
  let Processor: new () => Ring;
  const messages: { marginMs: number }[] = [];
  class Base { port = { onmessage: (event: unknown) => { void event; }, postMessage: (v: { marginMs: number }) => messages.push(v) }; }
  new Function("AudioWorkletProcessor", "registerProcessor", "clock", source.replaceAll("currentFrame", "clock.frame"))(
    Base, (_: string, C: new () => Ring) => { Processor = C; }, { get frame() { return frame; } });
  const ring = new Processor!();
  return { messages, send: (data: object) => ring.port.onmessage({ data }), render(at: number, n = 128) {
    frame = at; const out = new Float32Array(n); const alive = ring.process([], [[out]]); return { out, alive };
  } };
}
describe("actual perform ring processor", () => {
  it("starts on an already-running shared context and clears queued audio on a hearing gate close", () => {
    const h = harness(48000 * 60);
    h.send({ type: "chunk", target: 48000 * 60 + 128, pcm: new Float32Array(960).fill(0.5) });
    expect(h.render(48000 * 60 + 128).out[0]).toBe(0.5);
    h.send({ type: "clear" });
    expect(h.render(48000 * 60 + 256).out.every((x) => x === 0)).toBe(true);
  });
  it("places a stamped chunk, clips elapsed samples and reports actual render margin", () => {
    const h = harness(); h.render(960);
    h.send({ type: "chunk", target: 1000, pcm: new Float32Array(960).fill(0.5) });
    expect(h.messages[0]!.marginMs).toBeCloseTo(-88 / 48);
    expect(h.render(1088).out[0]).toBe(0.5);
  });
  it("re-places buffered chunks on signed anchor moves including backwards", () => {
    const h = harness();
    h.send({ type: "chunk", target: 4800, pcm: new Float32Array(960).fill(0.5) });
    h.send({ type: "move", frames: 1920 });
    expect(h.render(4800).out[0]).toBe(0);
    expect(h.render(6720).out[0]).toBe(0.5);
    h.send({ type: "move", frames: -1920 });
    expect(h.render(6848).out[0]).toBeLessThan(0.5);
  });
  it("fades holes to zero over 20 ms, bounds future writes, and terminates on stop", () => {
    const h = harness(); h.send({ type: "chunk", target: 0, pcm: new Float32Array(960).fill(0.5) });
    h.render(0, 960);
    const hole = h.render(960, 960).out;
    expect(hole[0]).toBeCloseTo(0.5); expect(hole[959]).toBeLessThan(0.001);
    expect(h.render(1920).out.every((x) => x === 0)).toBe(true);
    h.send({ type: "chunk", target: 1e9, pcm: new Float32Array(960).fill(1) });
    expect(h.render(2048).out.every((x) => x === 0)).toBe(true);
    h.send({ type: "stop" }); expect(h.render(2176).alive).toBe(false);
  });
});

it("moves pending PCM backwards into an exact future interval and removes the old slot", () => {
  const h = harness();
  h.send({ type: "chunk", target: 5000, pcm: new Float32Array([0.1, 0.2, 0.3, 0.4]) });
  h.send({ type: "move", frames: -1000 });
  const out = h.render(3999, 6).out;
  expect([...out]).toEqual([0, ...new Float32Array([0.1, 0.2, 0.3, 0.4]), 0]);
  expect(h.render(5000).out.every((sample) => sample === 0)).toBe(true);
});
it("re-places already-rendered history after signed moves while the render clock stays monotonic", () => {
  const h = harness(); const pcm = new Float32Array(960).fill(0.2); pcm[0] = 0.7;
  h.send({ type: "chunk", target: 1000, pcm });
  expect(h.render(1000, 960).out).toEqual(pcm); // history has actually sounded, render cursor 1960
  h.send({ type: "move", frames: 1920 }); // retained history moves to 2920
  h.send({ type: "move", frames: -480 }); // now restored at 2440, still ahead of the cursor
  h.render(1960, 479);
  const out = h.render(2439, 962).out;
  expect(out[0]).not.toBeCloseTo(0.7);
  expect(out.slice(1, 961)).toEqual(pcm);
  expect(out[961]).toBeCloseTo(0.7); // the next frame is concealment, repeating the chunk's first sample
});
it("acknowledges only future scheduled PCM and actual tagged output, excluding late chunks and concealment", () => {
  const h = harness(48000);
  h.send({ type: "chunk", target: 0, pcm: new Float32Array(960) });
  expect(h.messages).not.toContainEqual(expect.objectContaining({ type: "scheduled" }));
  h.render(48000); expect(h.messages).not.toContainEqual({ type: "played" });
  h.send({ type: "chunk", target: 48128, pcm: new Float32Array(960) });
  expect(h.messages).toContainEqual({ type: "scheduled", frames: 960 });
  expect(h.messages).not.toContainEqual({ type: "played" });
  h.render(48128); expect(h.messages).toContainEqual({ type: "played" });
  h.send({ type: "clear" }); const count = h.messages.length;
  h.render(50000); expect(h.messages).toHaveLength(count);
});
