import { afterEach, beforeEach, expect, it, vi } from "vitest";

import { measureDecoderOffset } from "@/shared/lib/codec-delay";

vi.mock("@/shared/lib/codec-delay", () => ({ measureDecoderOffset: vi.fn() }));
vi.mock("./mp3-frames", () => ({ splitMp3: () => [{ data: new Uint8Array([1]) }] }));
const response = () => ({ ok: true, arrayBuffer: async () => new ArrayBuffer(1) });
beforeEach(async () => {
  vi.resetModules();
  const { clientEnv } = await import("@/shared/config/client-env");
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  vi.stubGlobal("AudioDecoder", function () {});
  vi.mocked(measureDecoderOffset).mockReset().mockResolvedValue(1105);
});
afterEach(() => vi.useRealTimers());
it("imports immediately while the startup fetch is pending and prewarms only 48k", async () => {
  let release!: (value: ReturnType<typeof response>) => void;
  const pending = new Promise<ReturnType<typeof response>>(resolve => { release = resolve; });
  const fetch = vi.fn(() => pending);
  vi.stubGlobal("fetch", fetch);
  const loading = import("./mp3-delay");
  const ready = await Promise.race([loading.then(() => true), new Promise<boolean>(resolve => setTimeout(() => resolve(false), 100))]);
  release(response());
  const module = await loading;
  await module.mp3DecoderDelay(48000);
  expect(ready).toBe(true);
  expect(fetch).toHaveBeenCalledTimes(1);
});
it("aborts pending fetch after 2s, returns 529 and ignores its late result after a retry", async () => {
  vi.useFakeTimers();
  let late!: (value: ReturnType<typeof response>) => void;
  const fetch = vi.fn(() => new Promise<ReturnType<typeof response>>(resolve => { late = resolve; }));
  vi.stubGlobal("fetch", fetch);
  const module = await import("./mp3-delay");
  const result = module.mp3DecoderDelay(48000); let settled = false;
  void result.then(() => { settled = true; });
  await vi.advanceTimersByTimeAsync(1999); expect(settled).toBe(false);
  await vi.advanceTimersByTimeAsync(1); expect(await result).toBe(529);
  expect((fetch.mock.calls[0] as unknown as [string, RequestInit])[1].signal!.aborted).toBe(true);
  fetch.mockImplementation(async () => response());
  vi.mocked(measureDecoderOffset).mockResolvedValue(1109);
  expect(await module.mp3DecoderDelay(48000)).toBe(533);
  late(response()); await Promise.resolve();
  expect(await module.mp3DecoderDelay(48000)).toBe(533);
  expect(fetch).toHaveBeenCalledTimes(2);
});
it("bounds a pending decoder flush and never lets its late completion replace the retry", async () => {
  vi.useFakeTimers(); vi.stubGlobal("fetch", vi.fn(async () => response()));
  let late!: (value: number) => void;
  vi.mocked(measureDecoderOffset).mockImplementationOnce(() => new Promise(resolve => { late = resolve; }));
  const module = await import("./mp3-delay"), first = module.mp3DecoderDelay(48000);
  await vi.advanceTimersByTimeAsync(2000); expect(await first).toBe(529);
  vi.mocked(measureDecoderOffset).mockResolvedValue(1107);
  expect(await module.mp3DecoderDelay(48000)).toBe(531);
  late(1200); await Promise.resolve();
  expect(await module.mp3DecoderDelay(48000)).toBe(531);
});
it("evicts a rejection for retry, caches success, and probes 44.1k only when requested", async () => {
  let reject!: (error: Error) => void;
  const fetch = vi.fn(() => new Promise<ReturnType<typeof response>>((_resolve, fail) => { reject = fail; }));
  vi.stubGlobal("fetch", fetch);
  const module = await import("./mp3-delay"), first = module.mp3DecoderDelay(48000);
  reject(new Error("offline")); expect(await first).toBe(529);
  fetch.mockImplementation(async () => response());
  const retry = module.mp3DecoderDelay(48000); expect(await retry).toBe(529);
  expect(module.mp3DecoderDelay(48000)).toBe(retry);
  expect(fetch).toHaveBeenCalledTimes(2);
  expect(await module.mp3DecoderDelay(44100)).toBe(529); expect(fetch).toHaveBeenCalledTimes(3);
});

it("bounds a pending response body as well as fetch and decoder flush", async () => {
  vi.useFakeTimers();
  const fetch = vi.fn(async () => ({ ok: true, arrayBuffer: () => new Promise<ArrayBuffer>(() => {}) }));
  vi.stubGlobal("fetch", fetch);
  const module = await import("./mp3-delay"), result = module.mp3DecoderDelay(48000);
  await vi.advanceTimersByTimeAsync(2000); expect(await result).toBe(529);
  expect((fetch.mock.calls[0] as unknown as [string, RequestInit])[1].signal!.aborted).toBe(true);
  expect(measureDecoderOffset).not.toHaveBeenCalled();
});

it("closes native decoder resources when a probe is aborted during flush", async () => {
  const { measureDecoderOffset: nativeMeasure } = await vi.importActual<typeof import("@/shared/lib/codec-delay")>("@/shared/lib/codec-delay");
  let closed = false, rejectFlush!: (error: Error) => void;
  const close = vi.fn(() => { closed = true; rejectFlush(new Error("probe aborted")); });
  vi.stubGlobal("AudioDecoder", class {
    configure() {} decode() {}
    flush() { return new Promise<void>((_resolve, reject) => { rejectFlush = reject; }); }
    close = close;
  });
  vi.stubGlobal("EncodedAudioChunk", class { constructor(value: object) { return value; } });
  const controller = new AbortController();
  const result = nativeMeasure("mp3", 48000, [new Uint8Array([1])], 2304, controller.signal);
  controller.abort();
  await expect(result).rejects.toThrow("probe aborted"); expect(closed).toBe(true);
  expect(close).toHaveBeenCalled();
});
