import { expect, it, vi } from "vitest";

import { createEncodedAudioRegistry } from "./encoded-audio";

function endpoint() {
  let input!: ReadableStreamDefaultController<RTCEncodedAudioFrame>;
  const output: RTCEncodedAudioFrame[] = [];
  const readable = new ReadableStream<RTCEncodedAudioFrame>({ start: (c) => { input = c; } });
  const writable = new WritableStream<RTCEncodedAudioFrame>({ write: (frame) => { output.push(frame); } });
  return { createEncodedStreams: vi.fn(() => ({ readable, writable })), output, push: (frame: RTCEncodedAudioFrame) => input.enqueue(frame) };
}
const frame = (value: number) => ({ data: new Uint8Array([value]).buffer, timestamp: 42, getMetadata: () => ({ rtpTimestamp: 12 }) }) as RTCEncodedAudioFrame;

it("installs once per sender, swaps hooks live and leaves pass-through after release", async () => {
  const registry = createEncodedAudioRegistry();
  const pipelines = registry.createScope();
  const sender = endpoint();
  pipelines.attachSender(sender, "voice");
  pipelines.attachSender(sender, "voice");
  expect(sender.createEncodedStreams).toHaveBeenCalledTimes(1);
  const original = frame(1);
  sender.push(original);
  await vi.waitFor(() => expect(sender.output).toEqual([original]));
  registry.setSenderTransform("voice", (f) => { f.data = new Uint8Array([2]).buffer; });
  sender.push(frame(1));
  await vi.waitFor(() => expect(new Uint8Array(sender.output[1]!.data)[0]).toBe(2));
  registry.setSenderTransform("voice", null);
  sender.push(frame(3));
  await vi.waitFor(() => expect(new Uint8Array(sender.output[2]!.data)[0]).toBe(3));
  pipelines.releaseSender(sender);
  registry.setSenderTransform("voice", vi.fn(() => { throw new Error("must not run"); }));
  sender.push(frame(4));
  await vi.waitFor(() => expect(sender.output).toHaveLength(4));
  registry.dispose();
});

it("receiver taps get a copy; changing/removing a tap never changes NetEq frames", async () => {
  vi.stubGlobal("RTCEncodedAudioFrame", class {
    data: ArrayBuffer;
    constructor(original: RTCEncodedAudioFrame) { this.data = original.data.slice(0); }
  });
  const registry = createEncodedAudioRegistry();
  const pipelines = registry.createScope();
  const receiver = endpoint();
  pipelines.attachReceiver(receiver, "alice", "perform");
  pipelines.attachReceiver(receiver, "alice", "perform");
  const tap = vi.fn((f: RTCEncodedAudioFrame) => { new Uint8Array(f.data)[0] = 99; });
  registry.setReceiverTap("alice", "perform", tap);
  const original = frame(7);
  receiver.push(original);
  await vi.waitFor(() => expect(tap).toHaveBeenCalledOnce());
  expect(receiver.output[0]).toBe(original);
  expect(new Uint8Array(original.data)[0]).toBe(7);
  expect(receiver.createEncodedStreams).toHaveBeenCalledOnce();
  pipelines.releaseReceiver(receiver);
  receiver.push(frame(8));
  await vi.waitFor(() => expect(receiver.output).toHaveLength(2));
  expect(tap).toHaveBeenCalledOnce();
  // The SDK may reuse a receiver after unsubscribe / track replacement.
  pipelines.attachReceiver(receiver, "bob", "perform");
  const bob = vi.fn();
  registry.setReceiverTap("bob", "perform", bob);
  receiver.push(frame(9));
  await vi.waitFor(() => expect(bob).toHaveBeenCalledOnce());
  registry.setReceiverTap("bob", "perform", null);
  receiver.push(frame(10));
  await vi.waitFor(() => expect(receiver.output).toHaveLength(4));
  expect(bob).toHaveBeenCalledOnce();
  expect(receiver.createEncodedStreams).toHaveBeenCalledOnce();
  registry.dispose();
});

it("new endpoints after reconnect get transforms; hook exceptions cannot kill voice", async () => {
  const registry = createEncodedAudioRegistry();
  const pipelines = registry.createScope();
  registry.setSenderTransform("perform", () => { throw new Error("bad hook"); });
  const first = endpoint();
  const second = endpoint();
  pipelines.attachSender(first, "perform");
  pipelines.attachSender(second, "perform");
  first.push(frame(1));
  second.push(frame(2));
  await vi.waitFor(() => expect(first.output.length + second.output.length).toBe(2));
  registry.dispose();
  await vi.waitFor(() => expect(first.createEncodedStreams.mock.results[0]!.value.readable.locked).toBe(false));
});

it("does not let an aborted endpoint entry block reinstall or let old cleanup remove a new pipeline", async () => {
  const registry = createEncodedAudioRegistry();
  const pipelines = registry.createScope();
  const streams: ReturnType<typeof endpoint>[] = [];
  const sender = { createEncodedStreams: vi.fn(() => {
    const next = endpoint();
    streams.push(next);
    return next.createEncodedStreams();
  }) };
  const hook = vi.fn();
  registry.setSenderTransform("perform", hook);
  pipelines.attachSender(sender, "perform");
  pipelines.disconnect();
  // Reinstall before the first pipeline's asynchronous finally has run.
  pipelines.attachSender(sender, "perform");
  pipelines.attachSender(sender, "perform");
  expect(sender.createEncodedStreams).toHaveBeenCalledTimes(2);
  streams[1]!.push(frame(8));
  await vi.waitFor(() => expect(streams[1]!.output).toHaveLength(1));
  expect(hook).toHaveBeenCalledOnce();
  registry.dispose();
  await vi.waitFor(() => expect(streams[1]!.createEncodedStreams.mock.results[0]!.value.readable.locked).toBe(false));
});
