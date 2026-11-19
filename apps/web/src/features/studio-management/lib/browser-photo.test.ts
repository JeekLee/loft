// @vitest-environment jsdom
import { afterEach, expect, it, vi } from "vitest";
import { readLocalPhoto } from "./browser-photo";
afterEach(() => vi.unstubAllGlobals());
const png = (width: number, height: number) => {
  const b = new Uint8Array(24);
  b.set([137, 80, 78, 71, 13, 10, 26, 10]);
  b.set([73, 72, 68, 82], 12);
  const v = new DataView(b.buffer);
  v.setUint32(16, width);
  v.setUint32(20, height);
  return b;
};
it("rejects an oversized PNG header before invoking the full decoder", async () => {
  const decoder = vi.fn();
  vi.stubGlobal("createImageBitmap", decoder);
  await expect(
    readLocalPhoto({ type: "image/png", size: 24, arrayBuffer: async () => png(9000, 1).buffer } as File),
  ).rejects.toThrow("dimensions");
  expect(decoder).not.toHaveBeenCalled();
});
it("rejects type and byte-size before reading any input bytes", async () => {
  const arrayBuffer = vi.fn();
  await expect(
    readLocalPhoto({ type: "image/gif", size: 1, arrayBuffer } as unknown as File),
  ).rejects.toThrow("type");
  await expect(
    readLocalPhoto({ type: "image/jpeg", size: 5242881, arrayBuffer } as unknown as File),
  ).rejects.toThrow("size");
  expect(arrayBuffer).not.toHaveBeenCalled();
});
it("closes the bitmap even if its actual dimensions exceed the header", async () => {
  const close = vi.fn();
  vi.stubGlobal(
    "createImageBitmap",
    vi.fn(async () => ({ width: 8193, height: 10, close })),
  );
  await expect(
    readLocalPhoto({ type: "image/png", size: 24, arrayBuffer: async () => png(1, 1).buffer } as File),
  ).rejects.toThrow("dimensions");
  expect(close).toHaveBeenCalledOnce();
});
it("renders a 96×96 opaque PNG canvas without palette quantisation", async () => {
  const { renderPhoto, photoPng } = await import("./browser-photo");
  const putImageData = vi.fn();
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({ putImageData } as unknown as CanvasRenderingContext2D);
  vi.stubGlobal("ImageData", class {
    constructor(public data: Uint8ClampedArray, public width: number, public height: number) {}
  });
  const canvas = renderPhoto({ data: { data: new Uint8ClampedArray([13, 71, 123, 255]), width: 1, height: 1 } as ImageData, url: "blob:local", dispose: vi.fn() }, 1, 0, 0);
  expect([canvas.width, canvas.height]).toEqual([96, 96]);
  const pixels = putImageData.mock.calls[0]![0] as ImageData;
  expect([...pixels.data.slice(0, 4)]).toEqual([13, 71, 123, 255]);
  const toBlob = vi.spyOn(canvas, "toBlob").mockImplementation((callback, type) => callback(new Blob(["png"], { type })));
  expect((await photoPng(canvas)).type).toBe("image/png");
  expect(toBlob).toHaveBeenCalledWith(expect.any(Function), "image/png");
  vi.restoreAllMocks();
});
