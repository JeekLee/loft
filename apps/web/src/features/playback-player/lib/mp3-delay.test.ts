import { expect, it, vi } from "vitest";

import { clientEnv } from "@/shared/config/client-env";
import { measureDecoderOffset } from "@/shared/lib/codec-delay";

vi.mock("@/shared/lib/codec-delay", () => ({ measureDecoderOffset: vi.fn() }));
vi.mock("./mp3-frames", () => ({ splitMp3: () => [{ data: new Uint8Array([1]) }] }));

it("finishes session calibration before playback imports can establish an anchor, then reuses exact 529 offsets", async () => {
  vi.spyOn(clientEnv, "features", "get").mockReturnValue({ ...clientEnv.features, perform: true });
  vi.stubGlobal("AudioDecoder", function () {});
  const fetch = vi.fn(async () => ({ ok: true, arrayBuffer: async () => new ArrayBuffer(1) }));
  vi.stubGlobal("fetch", fetch);
  let finish!: (offset: number) => void;
  const calibration = new Promise<number>(resolve => { finish = resolve; });
  vi.mocked(measureDecoderOffset).mockReturnValue(calibration);
  let imported = false;
  const loading = import("./mp3-delay").then(module => { imported = true; return module; });
  await vi.waitFor(() => expect(measureDecoderOffset).toHaveBeenCalledTimes(2), { timeout: 200 });
  expect(imported).toBe(false);
  finish(1105);
  const module = await loading;
  expect(await module.mp3DecoderDelay(48000)).toBe(529);
  expect(await module.mp3DecoderDelay(44100)).toBe(529);
  expect(fetch).toHaveBeenCalledTimes(2);
  expect(measureDecoderOffset).toHaveBeenCalledTimes(2);
});

it("does not block application startup on an unsupported calibration and retries the requested rate", async () => {
  vi.resetModules();
  const { clientEnv: freshEnv } = await import("@/shared/config/client-env");
  vi.spyOn(freshEnv, "features", "get").mockReturnValue({ ...freshEnv.features, perform: true });
  vi.stubGlobal("AudioDecoder", function () {});
  vi.stubGlobal("fetch", vi.fn(async () => ({ ok: true, arrayBuffer: async () => new ArrayBuffer(1) })));
  vi.mocked(measureDecoderOffset).mockReset().mockRejectedValueOnce(new Error("codec unavailable")).mockResolvedValue(1105);
  const module = await import("./mp3-delay");
  expect(await module.mp3DecoderDelay(44100)).toBe(529);
  expect(measureDecoderOffset).toHaveBeenCalledTimes(3);
});
