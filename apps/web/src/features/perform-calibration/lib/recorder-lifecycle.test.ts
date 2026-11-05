import { afterEach, describe, expect, it, vi } from "vitest";

import type { SharedAudio } from "@/shared/lib/audio";

import { createCalibrationMeasurement } from "./measurement";
import recorderSource from "./recorder-worklet.js?raw";

type Processor = {
  port: { onmessage: ((event: { data: unknown }) => void) | null; postMessage: ReturnType<typeof vi.fn> };
  process(inputs: Float32Array[][]): boolean;
};

/** Execute the actual worklet module with only the browser's processor/port boundary replaced. */
function loadRecorder() {
  let Recorder!: new () => Processor;
  class ProcessorBase {
    port = { onmessage: null, postMessage: vi.fn() };
  }
  const load = new Function("AudioWorkletProcessor", "currentFrame", "registerProcessor", recorderSource);
  load(ProcessorBase, 0, (name: string, constructor: new () => Processor) => {
    expect(name).toBe("loft-calibration-recorder");
    Recorder = constructor;
  });
  return () => new Recorder();
}

function setup() {
  let construct!: () => Processor;
  const recorders: { processor: Processor; port: { onmessage: ((event: { data: unknown }) => void) | null }; teardown: string[] }[] = [];
  const audioNode = () => ({ connect(target: unknown) { return target; }, disconnect: vi.fn() });
  const track = { stop: vi.fn(), getSettings: () => ({}) };
  vi.stubGlobal("navigator", { mediaDevices: { getUserMedia: vi.fn(async () => ({ getTracks: () => [track], getAudioTracks: () => [track] })) } });
  vi.stubGlobal("AudioWorkletNode", class {
    port: { onmessage: ((event: { data: unknown }) => void) | null; postMessage: (data: unknown) => void; close: () => void };
    constructor() {
      const processor = construct();
      const teardown: string[] = [];
      this.port = {
        onmessage: null,
        postMessage: (data) => { teardown.push("stop"); processor.port.onmessage?.({ data }); },
        close: () => { teardown.push("close"); },
      };
      processor.port.postMessage.mockImplementation((data: unknown) => this.port.onmessage?.({ data }));
      recorders.push({ processor, port: this.port, teardown });
    }
    connect(target: unknown) { return target; }
    disconnect() {}
  });
  const clicks: { buffer: { data: Float32Array } | null; when: number }[] = [];
  const ctx = {
    sampleRate: 48_000, currentTime: 0,
    audioWorklet: { addModule: vi.fn(async () => { construct = loadRecorder(); }) },
    createMediaStreamSource: audioNode,
    createGain: () => ({ ...audioNode(), gain: { value: 1 } }),
    createConstantSource: () => ({ ...audioNode(), offset: { value: 0 }, start() {}, stop() {} }),
    createBuffer: () => ({ data: new Float32Array(), copyToChannel(data: Float32Array<ArrayBuffer>) { this.data = data; } }),
    createBufferSource: () => {
      const click = { ...audioNode(), buffer: null as { data: Float32Array } | null, when: 0,
        start(when: number) { this.when = when; }, stop() {} };
      clicks.push(click);
      return click;
    },
  };
  const audio = { context: () => ctx, master: audioNode, resume: async () => {} } as unknown as SharedAudio;
  return { audio, ctx, clicks, recorders, track };
}

afterEach(() => { vi.unstubAllGlobals(); });

function expectStopped(recorder: ReturnType<typeof setup>["recorders"][number]) {
  expect(recorder.teardown).toEqual(["stop", "close"]);
  const sent = recorder.processor.port.postMessage.mock.calls.length;
  expect(recorder.processor.process([])).toBe(false);
  expect(recorder.processor.process([[new Float32Array(128)]])).toBe(false);
  expect(recorder.processor.port.postMessage).toHaveBeenCalledTimes(sent);
}

describe("loaded calibration processor lifecycle", () => {
  it("stops before any input and never reactivates", () => {
    const processor = loadRecorder()();
    expect(processor.port.onmessage).toBeTypeOf("function");
    processor.port.onmessage?.({ data: { type: "stop" } });
    expect(processor.process([])).toBe(false);
    expect(processor.process([[new Float32Array(128)]])).toBe(false);
    expect(processor.port.postMessage).not.toHaveBeenCalled();
  });

  it("normal successful completion sends stop before closing the port", async () => {
    const { audio, recorders, clicks, track } = setup();
    const measured = createCalibrationMeasurement({}, audio).measure(new AbortController().signal);
    await vi.waitFor(() => expect(clicks).toHaveLength(8));
    const samples = new Float32Array(48_000 * 5.8);
    for (const click of clicks) {
      samples.set(click.buffer!.data, Math.round((click.when + 0.037) * 48_000));
    }
    expect(recorders[0]!.processor.process([[samples]])).toBe(true);
    expect(await measured).toBeCloseTo(37, 0);
    expectStopped(recorders[0]!);
    expect(track.stop).toHaveBeenCalledTimes(1);
  });

  it("cancellation and a retry terminate both constructed processors on the shared context", async () => {
    const { audio, ctx, recorders, clicks, track } = setup();
    const controller = new AbortController();
    const first = createCalibrationMeasurement({}, audio).measure(controller.signal);
    const rejected = expect(first).rejects.toMatchObject({ name: "AbortError" });
    await vi.waitFor(() => expect(clicks).toHaveLength(8));
    controller.abort();
    await rejected;
    expectStopped(recorders[0]!);

    const retry = createCalibrationMeasurement({}, audio).measure(new AbortController().signal);
    await vi.waitFor(() => expect(clicks).toHaveLength(16));
    recorders[1]!.processor.process([[new Float32Array(48_000 * 5.8)]]);
    expect(await retry).toBeNull();
    expectStopped(recorders[1]!);
    expect(ctx.audioWorklet.addModule).toHaveBeenCalledTimes(1);
    expect(track.stop).toHaveBeenCalledTimes(2);
  });
});
