import { beforeEach, afterEach, expect, it, vi } from "vitest";

import { createEncodedAudioRegistry } from "./encoded-audio";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
beforeEach(() => { vi.stubGlobal("AudioDecoder", function () {}); vi.stubGlobal("AudioWorkletNode", function () {}); });
afterEach(() => vi.unstubAllGlobals());

it("routes script receiver copies, ignores stale routes, reuses and disconnects its worker", async () => {
  const workers: { terminate: ReturnType<typeof vi.fn> }[] = [];
  vi.stubGlobal("Worker", class { terminate = vi.fn(); constructor() { workers.push(this); } });
  const transforms: { options: { port: MessagePort; generation: number } }[] = [];
  vi.stubGlobal("RTCRtpScriptTransform", class {
    constructor(_worker: unknown, public options: { port: MessagePort; generation: number }) { transforms.push(this); }
  });
  const registry = createEncodedAudioRegistry();
  const scope = registry.createScope();
  const receiver = {};
  const tap = vi.fn();
  registry.setReceiverTap("alice", "perform", tap);
  scope.attachReceiver(receiver, "alice", "perform");
  expect(transforms).toHaveLength(1);
  const port = transforms[0]!.options.port;
  const post = () => port.postMessage({ type: "frame", generation: 0, data: new Uint8Array([1, 2]).buffer, timestamp: 42, metadata: { rtpTimestamp: 12 } });
  post();
  await vi.waitFor(() => expect(tap).toHaveBeenCalledOnce());
  expect(tap.mock.calls[0]![0].getMetadata()).toEqual({ rtpTimestamp: 12 });
  scope.releaseReceiver(receiver);
  post();
  await new Promise(resolve => setTimeout(resolve, 20));
  expect(tap).toHaveBeenCalledOnce();
  scope.attachReceiver(receiver, "bob", "perform");
  expect(transforms).toHaveLength(1);
  post(); // queued from the old subscription, never delivered to Bob
  const bob = vi.fn(); registry.setReceiverTap("bob", "perform", bob);
  await new Promise(resolve => setTimeout(resolve, 20));
  expect(bob).not.toHaveBeenCalled();
  port.postMessage({ type: "frame", generation: 2, data: new Uint8Array([3]).buffer, timestamp: 43, metadata: { rtpTimestamp: 13 } });
  await vi.waitFor(() => expect(bob).toHaveBeenCalledOnce());
  scope.attachReceiver(receiver, "bob", "microphone");
  port.postMessage({ type: "frame", generation: 2, data: new Uint8Array([4]).buffer, timestamp: 44, metadata: {} });
  await new Promise(resolve => setTimeout(resolve, 20));
  expect(bob).toHaveBeenCalledOnce();
  registry.setReceiverTap("bob", "perform", null);
  scope.disconnect();
  expect(workers[0]!.terminate).toHaveBeenCalledOnce();
});

it("worker errors restore the native receiver and notify current and later aligned consumers", async () => {
  const { recordClientEvent } = await import("@/shared/lib/telemetry");
  const workers: { onerror?: () => void; terminate: ReturnType<typeof vi.fn> }[] = [];
  vi.stubGlobal("Worker", class { onerror?: () => void; terminate = vi.fn(); constructor() { workers.push(this); } });
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const registry = createEncodedAudioRegistry(), scope = registry.createScope();
  const receiver: { transform?: unknown } = {};
  const fallback = vi.fn();
  registry.setReceiverTap("alice", "perform", vi.fn(), fallback);
  scope.attachReceiver(receiver, "alice", "perform");
  workers[0]!.onerror!();
  expect(receiver.transform).toBeNull();
  expect(fallback).toHaveBeenCalledOnce();
  expect(recordClientEvent).toHaveBeenCalledWith("voice_encoded_stream_failed");
  expect(workers[0]!.terminate).toHaveBeenCalledOnce();
  const later = vi.fn();
  registry.setReceiverTap("alice", "perform", vi.fn(), later);
  await vi.waitFor(() => expect(later).toHaveBeenCalledOnce());
  scope.attachReceiver(receiver, "alice", "perform");
  expect(workers).toHaveLength(2);
  registry.dispose();
  expect(workers[1]!.terminate).toHaveBeenCalledOnce();
});

it("standard ordinary voice needs no transform and sender encoded streams remain untouched", () => {
  const makeWorker = vi.fn();
  vi.stubGlobal("Worker", makeWorker);
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const registry = createEncodedAudioRegistry(), scope = registry.createScope();
  scope.attachReceiver({}, "alice", "microphone");
  expect(makeWorker).not.toHaveBeenCalled();
  registry.dispose();
});


it("failed worker construction does not escape the SDK callback or prevent native voice", async () => {
  vi.stubGlobal("Worker", class { constructor() { throw new Error("CSP refused worker"); } });
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const registry = createEncodedAudioRegistry(), scope = registry.createScope();
  const receiver = {};
  expect(() => scope.attachReceiver(receiver, "alice", "perform")).not.toThrow();
  const fallback = vi.fn();
  registry.setReceiverTap("alice", "perform", vi.fn(), fallback);
  await vi.waitFor(() => expect(fallback).toHaveBeenCalledOnce());
  registry.dispose();
});


it("a stale room worker failure cannot stop replacement room hooks or poison its later tap", async () => {
  const workers: { onerror?: () => void }[] = [];
  vi.stubGlobal("Worker", class { onerror?: () => void; terminate() {} constructor() { workers.push(this); } });
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const registry = createEncodedAudioRegistry(), old = registry.createScope();
  old.attachReceiver({}, "alice", "perform");
  const replacement = registry.createScope(), fallback = vi.fn();
  registry.setReceiverTap("alice", "perform", vi.fn(), fallback);
  workers[0]!.onerror!();
  expect(fallback).not.toHaveBeenCalled();
  registry.setReceiverTap("alice", "perform", vi.fn(), fallback);
  await new Promise(resolve => setTimeout(resolve, 20));
  expect(fallback).not.toHaveBeenCalled();
  replacement.disconnect(); old.disconnect(); registry.dispose();
});

it("prepares pass-through once before routing, then enables only the mapped perform tap", async () => {
  vi.stubGlobal("Worker", class { terminate() {} });
  const options: { port: MessagePort; enabled: boolean }[] = [];
  vi.stubGlobal("RTCRtpScriptTransform", class {
    constructor(_worker: unknown, value: { port: MessagePort; enabled: boolean }) { options.push(value); }
  });
  const registry = createEncodedAudioRegistry(), scope = registry.createScope(), receiver = {};
  scope.prepareReceiver(receiver); scope.prepareReceiver(receiver);
  expect(options).toHaveLength(1); expect(options[0]!.enabled).toBe(false);
  const tap = vi.fn(); registry.setReceiverTap("alice", "perform", tap);
  scope.attachReceiver(receiver, "alice", "perform");
  expect(options).toHaveLength(1);
  options[0]!.port.postMessage({ type: "frame", generation: 1, data: new Uint8Array([3]).buffer, timestamp: 42, metadata: { rtpTimestamp: 12 } });
  await vi.waitFor(() => expect(tap).toHaveBeenCalledOnce());
  registry.dispose(); options[0]!.port.close();
});

it("an early preparation failure is delivered when the actual perform route becomes known", async () => {
  vi.stubGlobal("Worker", class { constructor() { throw new Error("blocked"); } });
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const registry = createEncodedAudioRegistry(), scope = registry.createScope(), receiver = {};
  scope.prepareReceiver(receiver);
  const fallback = vi.fn(); registry.setReceiverTap("alice", "perform", vi.fn(), fallback);
  scope.attachReceiver(receiver, "alice", "perform");
  expect(fallback).toHaveBeenCalledOnce();
  registry.dispose();
});

it("retires workers and ports on PC replacement and ignores old errors and routes", () => {
  const workers: { onerror?: () => void; terminate: ReturnType<typeof vi.fn> }[] = [];
  const ports: { onmessage: ((e: { data: object }) => void) | null; close: ReturnType<typeof vi.fn>; postMessage: ReturnType<typeof vi.fn> }[] = [];
  vi.stubGlobal("Worker", class { terminate = vi.fn(); constructor() { workers.push(this); } });
  vi.stubGlobal("MessageChannel", class {
    port1 = { onmessage: null, close: vi.fn(), postMessage: vi.fn() }; port2 = {};
    constructor() { ports.push(this.port1); }
  });
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const registry = createEncodedAudioRegistry(), scope = registry.createScope(), failure = vi.fn();
  registry.setReceiverTap("p", "perform", vi.fn(), failure);
  const old = {}, next = {};
  scope.attachReceiver(old, "p", "perform");
  const oldError = workers[0]!.onerror!;
  scope.retireReceivers();
  expect(workers[0]!.terminate).toHaveBeenCalledOnce(); expect(ports[0]!.close).toHaveBeenCalledOnce();
  scope.attachReceiver(next, "p", "perform"); oldError();
  scope.attachReceiver(old, "p", "perform");
  expect(workers).toHaveLength(2); expect(failure).not.toHaveBeenCalled();
  expect(workers[1]!.terminate).not.toHaveBeenCalled();
  scope.disconnect(); registry.dispose();
});

it("clears pending failures when their peer connection generation retires", async () => {
  const workers: { onerror?: () => void; terminate: ReturnType<typeof vi.fn> }[] = [];
  vi.stubGlobal("Worker", class { terminate = vi.fn(); constructor() { workers.push(this); } });
  vi.stubGlobal("RTCRtpScriptTransform", class {});
  const registry = createEncodedAudioRegistry(), scope = registry.createScope();
  const failedEndpoint = {};
  scope.attachReceiver(failedEndpoint, "p", "perform"); workers[0]!.onerror!();
  scope.retireReceivers();
  scope.attachReceiver(failedEndpoint, "p", "perform"); expect(workers).toHaveLength(1);
  const failed = vi.fn(); registry.setReceiverTap("p", "perform", vi.fn(), failed);
  await Promise.resolve(); expect(failed).not.toHaveBeenCalled();
  scope.disconnect(); registry.dispose();
});
