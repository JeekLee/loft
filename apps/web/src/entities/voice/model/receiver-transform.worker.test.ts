import { readFileSync } from "node:fs";
import vm from "node:vm";

import { expect, it, vi } from "vitest";

it("worker forwards original frames while transferring only routed copies, and releases keep pass-through", async () => {
  const self: { onrtctransform?: (event: object) => void } = {};
  const port = { postMessage: vi.fn(), onmessage: (_event: { data: object }) => { void _event; } };
  let input!: ReadableStreamDefaultController<RTCEncodedAudioFrame>;
  const output: RTCEncodedAudioFrame[] = [];
  const readable = new ReadableStream<RTCEncodedAudioFrame>({ start(c) { input = c; } });
  const writable = new WritableStream<RTCEncodedAudioFrame>({ write(frame) { output.push(frame); } });
  vm.runInNewContext(readFileSync(new URL("./receiver-transform.worker.js", import.meta.url), "utf8"), { self, TransformStream });
  self.onrtctransform!({ transformer: { readable, writable, options: { port, enabled: true } } });
  const original = { data: new Uint8Array([1, 2, 83, 0, 0, 0, 3]).buffer, timestamp: 42, getMetadata: () => ({ rtpTimestamp: 9 }) } as RTCEncodedAudioFrame;
  input.enqueue(original);
  await vi.waitFor(() => expect(output).toEqual([original]));
  const copy = port.postMessage.mock.calls[0]![0];
  expect(copy.data).not.toBe(original.data);
  expect(new Uint8Array(copy.data)).toEqual(new Uint8Array(original.data));
  expect(copy.metadata.rtpTimestamp).toBe(9);
  new Uint8Array(copy.data)[0] = 99;
  expect(new Uint8Array(original.data)[0]).toBe(1);
  port.onmessage({ data: { type: "route", generation: 1, enabled: false } });
  input.enqueue(original);
  await vi.waitFor(() => expect(output).toHaveLength(2));
  expect(port.postMessage).toHaveBeenCalledOnce();
  port.onmessage({ data: { type: "route", generation: 2, enabled: true } });
  input.enqueue(original);
  await vi.waitFor(() => expect(output).toHaveLength(3));
  expect(port.postMessage.mock.calls[1]![0].generation).toBe(2);
  input.close();
});

it("copies payload before the native writable takes ownership of its ArrayBuffer", () => {
  const self: { onrtctransform?: (event: object) => void } = {};
  const port = { postMessage: vi.fn(), onmessage: null };
  let transform!: (frame: RTCEncodedAudioFrame, controller: { enqueue(frame: RTCEncodedAudioFrame): void }) => void;
  // Model the native writeEncodedData handoff, which transfers the frame's buffer.
  class Stream {
    constructor(callbacks: { transform: typeof transform }) { transform = callbacks.transform; }
  }
  const readable = { pipeThrough: () => ({ pipeTo: async () => {} }) };
  vm.runInNewContext(readFileSync(new URL("./receiver-transform.worker.js", import.meta.url), "utf8"), { self, TransformStream: Stream });
  self.onrtctransform!({ transformer: { readable, writable: {}, options: { port, enabled: true } } });
  const frame = { data: new Uint8Array([1, 2, 83, 0, 0, 0, 3]).buffer, timestamp: 42, getMetadata: () => ({ rtpTimestamp: 9 }) } as RTCEncodedAudioFrame;
  const enqueue = vi.fn((original: RTCEncodedAudioFrame) => structuredClone(original.data, { transfer: [original.data] }));
  transform(frame, { enqueue });
  expect(enqueue).toHaveBeenCalledExactlyOnceWith(frame);
  expect(port.postMessage.mock.calls[0]![0].type).toBe("frame");
  expect([...new Uint8Array(port.postMessage.mock.calls[0]![0].data)]).toEqual([1, 2, 83, 0, 0, 0, 3]);
});
