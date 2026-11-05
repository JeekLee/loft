/// <reference types="node" />
import vm from "node:vm";

import { expect, it } from "vitest";

import { PERFORM_CAPTURE_PROCESSOR } from "./perform-test-hooks";

it("terminates the real final-mix recording worklet after stop", () => {
  type Processor = { port: { onmessage(event: { data: { type: string } }): void }; process(input: Float32Array[][]): boolean };
  const recorded: { frame: number; renderFrame: number; sequence: number; pcm: Float32Array }[] = [];
  let ProcessorClass: new () => Processor;
  vm.runInNewContext(PERFORM_CAPTURE_PROCESSOR, {
    currentFrame: 128,
    AudioWorkletProcessor: class { port = { postMessage(message: { frame: number; renderFrame: number; sequence: number; pcm: Float32Array }) { recorded.push(message); }, onmessage: null }; },
    registerProcessor: (_name: string, ctor: new () => Processor) => { ProcessorClass = ctor; },
  });
  const recorder = new ProcessorClass!();
  expect(recorder.process([])).toBe(true);
  expect(recorded[0]?.pcm.length).toBe(128);
  expect(recorded[0]?.pcm.every((sample) => sample === 0)).toBe(true);
  expect(recorder.process([[new Float32Array(128)]])).toBe(true);
  expect(recorded.map((block) => block.sequence)).toEqual([0, 1]);
  expect(recorded.map((block) => block.frame)).toEqual([128, 256]);
  expect(recorded.map((block) => block.renderFrame)).toEqual([128, 128]);
  recorder.port.onmessage({ data: { type: "stop" } });
  expect(recorder.process([[new Float32Array(128)]])).toBe(false);
});
