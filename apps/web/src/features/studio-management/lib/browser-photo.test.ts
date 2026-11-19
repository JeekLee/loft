// @vitest-environment jsdom
import { afterEach, expect, it, vi } from "vitest";
import { readLocalPhoto } from "./browser-photo";
afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); });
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
  const canvas = renderPhoto({ data: { data: new Uint8ClampedArray([13, 71, 123, 255]), width: 1, height: 1 } as ImageData, working: document.createElement("canvas"), url: "blob:local", dispose: vi.fn() }, 1, 0, 0);
  expect([canvas.width, canvas.height]).toEqual([96, 96]);
  const pixels = putImageData.mock.calls[0]![0] as ImageData;
  expect([...pixels.data.slice(0, 4)]).toEqual([13, 71, 123, 255]);
  const toBlob = vi.spyOn(canvas, "toBlob").mockImplementation((callback, type) => callback(new Blob(["png"], { type })));
  expect((await photoPng(canvas)).type).toBe("image/png");
  expect(toBlob).toHaveBeenCalledWith(expect.any(Function), "image/png");
  vi.restoreAllMocks();
});

it.each([4096, 8192])("bounds per-move drawing for a %i square original", async (size) => {
  const { renderInteractivePhoto } = await import("./browser-photo");
  const drawImage = vi.fn(), fillRect = vi.fn();
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({ drawImage, fillRect } as unknown as CanvasRenderingContext2D);
  const working = document.createElement("canvas");
  working.width = working.height = 1024;
  const photo = { working, data: { width: size, height: size, get data(): Uint8ClampedArray { throw new Error("original pixels accessed during interaction"); } } as ImageData, url: "blob:local", dispose: vi.fn() };
  for (let n = 0; n < 20; n++) {
    const out = renderInteractivePhoto(photo, 1.1, n / 20, 0);
    expect([out.width, out.height]).toEqual([96, 96]);
  }
  expect(drawImage).toHaveBeenCalledTimes(20);
  for (const call of drawImage.mock.calls) {
    expect(call[0]).toBe(working);
    expect(call[3]).toBeLessThanOrEqual(1024);
    expect(call.slice(-4)).toEqual([0, 0, 96, 96]);
  }
  vi.restoreAllMocks();
});

it.each([4096, 8192])("decodes a %i square once and caps the crop-view source at 1024", async (size) => {
  const close = vi.fn();
  const decoder = vi.fn(async () => ({ width: size, height: size, close }));
  vi.stubGlobal("createImageBitmap", decoder);
  const revokeObjectURL = vi.fn();
  vi.stubGlobal("URL", { createObjectURL: vi.fn(() => "blob:working"), revokeObjectURL });
  const drawImage = vi.fn();
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue({
    drawImage, getImageData: () => ({ width: size, height: size }),
  } as unknown as CanvasRenderingContext2D);
  vi.spyOn(HTMLCanvasElement.prototype, "toBlob").mockImplementation(function (this: HTMLCanvasElement, callback) {
    expect([this.width, this.height]).toEqual([1024, 1024]);
    callback(new Blob(["bounded"], { type: "image/png" }));
  });
  const photo = await readLocalPhoto({ type: "image/png", size: 24, arrayBuffer: async () => png(size, size).buffer } as File);
  expect(decoder).toHaveBeenCalledOnce();
  expect(close).toHaveBeenCalledOnce();
  expect([photo.working.width, photo.working.height]).toEqual([1024, 1024]);
  expect([photo.data.width, photo.data.height]).toEqual([size, size]);
  expect(photo.url).toBe("blob:working");
  photo.dispose();
  expect(revokeObjectURL).toHaveBeenCalledWith("blob:working");
  expect([photo.working.width, photo.working.height]).toEqual([0, 0]);
});
