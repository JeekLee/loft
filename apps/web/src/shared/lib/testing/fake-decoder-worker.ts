import { readFileSync } from "node:fs";
import vm from "node:vm";

import { vi } from "vitest";

const source = readFileSync(new URL("../webcodecs/audio-decoder.worker.js", import.meta.url), "utf8");

export type FakeDecoderWorker = { terminate: ReturnType<typeof vi.fn>; terminated: boolean; url: string };
/**
 * Test double for `new Worker(...audio-decoder.worker.js)`: runs the real worker source over the given AudioDecoder
 * (undefined = a worker without WebCodecs). Messages in both directions are delivered asynchronously and in order,
 * like a real worker; nothing is delivered after terminate().
 */
export function stubDecoderWorker(globals: { AudioDecoder?: unknown; EncodedAudioChunk?: unknown } = {}) {
  const workers: FakeDecoderWorker[] = [];
  const live = () => workers.filter((worker) => !worker.terminated).length;
  vi.stubGlobal("Worker", class {
    onmessage: ((e: { data: unknown }) => void) | null = null;
    onerror: ((e: { message: string; preventDefault(): void }) => void) | null = null;
    onmessageerror: (() => void) | null = null;
    terminated = false;
    readonly url: string;
    private readonly scope = {
      onmessage: null as ((e: { data: unknown }) => void) | null,
      postMessage: (data: unknown) => queueMicrotask(() => { if (!this.terminated) this.onmessage?.({ data }); }),
    };
    constructor(url: URL | string) {
      this.url = String(url);
      workers.push(this);
      vm.runInNewContext(source, { self: this.scope, Float32Array, String,
        ...(globals.AudioDecoder ? { AudioDecoder: globals.AudioDecoder, EncodedAudioChunk: globals.EncodedAudioChunk ?? class { constructor(init: object) { return init; } } } : {}) });
    }
    postMessage(data: unknown) { queueMicrotask(() => { if (!this.terminated) this.scope.onmessage?.({ data }); }); }
    terminate = vi.fn(() => { this.terminated = true; });
  });
  return { workers, live };
}
