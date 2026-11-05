/// <reference types="node" />
import vm from "node:vm";

import { expect, it } from "vitest";

import { PERFORM_CAPTURE_PROCESSOR } from "./perform-test-hooks";

it("terminates the real final-mix recording worklet after stop", () => {
  type Processor = { port: { onmessage(event: { data: { type: string } }): void }; process(input: Float32Array[][]): boolean };
  let ProcessorClass: new () => Processor;
  vm.runInNewContext(PERFORM_CAPTURE_PROCESSOR, {
    currentFrame: 128,
    AudioWorkletProcessor: class { port = { postMessage() {}, onmessage: null }; },
    registerProcessor: (_name: string, ctor: new () => Processor) => { ProcessorClass = ctor; },
  });
  const recorder = new ProcessorClass!();
  expect(recorder.process([[new Float32Array(128)]])).toBe(true);
  recorder.port.onmessage({ data: { type: "stop" } });
  expect(recorder.process([[new Float32Array(128)]])).toBe(false);
});
