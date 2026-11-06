import { describe, expect, it } from "vitest";
import { cropSquare, imageDimensions, nearestColor, pixelate, validatePhoto, type RGB } from "./photo";
const palette: RGB[] = [
  [0, 0, 0],
  [255, 255, 255],
  [255, 0, 0],
];
describe("private door photo processing", () => {
  it("area-averages fractional overlaps, then quantizes without dithering", () => {
    // Each output sample covers 1.5 source pixels. Alternating columns average to 85/170.
    const data = new Uint8ClampedArray(30 * 30 * 4);
    for (let y = 0; y < 30; y++)
      for (let x = 0; x < 30; x++)
        data.set([x % 2 ? 255 : 0, x % 2 ? 255 : 0, x % 2 ? 255 : 0, 255], (y * 30 + x) * 4);
    const p: RGB[] = [
      [85, 85, 85],
      [170, 170, 170],
    ];
    const out = pixelate({ data, width: 30, height: 30 }, { x: 0, y: 0, size: 30 }, p);
    expect(out).toHaveLength(1600);
    expect([...out.slice(0, 16)]).toEqual([
      85, 85, 85, 255, 85, 85, 85, 255, 170, 170, 170, 255, 170, 170, 170, 255,
    ]);
    expect(pixelate({ data, width: 30, height: 30 }, { x: 0, y: 0, size: 30 }, p)).toEqual(out);
  });
  it("uses OKLab distance rather than RGB distance (red is perceptually nearer)", () => {
    expect(nearestColor([150, 80, 80], palette)).toEqual([255, 0, 0]);
    expect(nearestColor([255, 255, 255], palette)).toEqual([255, 255, 255]);
  });
  it("outputs opaque palette members, including transparent source pixels", () => {
    const out = pixelate(
      { data: new Uint8ClampedArray([255, 0, 0, 0]), width: 1, height: 1 },
      { x: 0, y: 0, size: 1 },
      palette,
    );
    for (let i = 0; i < out.length; i += 4) {
      expect(palette).toContainEqual([...out.slice(i, i + 3)]);
      expect(out[i + 3]).toBe(255);
    }
    expect(() =>
      pixelate({ data: new Uint8ClampedArray(4), width: 1, height: 1 }, { x: -1, y: 0, size: 1 }, palette),
    ).toThrow();
  });
  it("clamps crop, zoom and normalized pan within the source", () => {
    expect(cropSquare(720, 540, 1, 0, 0)).toEqual({ x: 90, y: 0, size: 540 });
    expect(cropSquare(720, 540, 2, 1, -1)).toEqual({ x: 450, y: 0, size: 270 });
    expect(cropSquare(100, 100, 0, 9, -9)).toEqual({ x: 0, y: 0, size: 100 });
  });
  it("validates format, size and decoded dimensions before processing", () => {
    expect(validatePhoto({ type: "image/gif", size: 1 })).toBe("type");
    expect(validatePhoto({ type: "image/png", size: 5 * 1024 * 1024 + 1 })).toBe("size");
    expect(validatePhoto({ type: "image/webp", size: 20 }, { width: 8193, height: 10 })).toBe("dimensions");
    expect(validatePhoto({ type: "image/jpeg", size: 20 }, { width: 8192, height: 1 })).toBeNull();
  });
  it("reads PNG dimensions without a full decode and rejects truncated images", () => {
    const png = new Uint8Array(24);
    png.set([137, 80, 78, 71, 13, 10, 26, 10]);
    png.set([73, 72, 68, 82], 12);
    new DataView(png.buffer).setUint32(16, 8193);
    new DataView(png.buffer).setUint32(20, 123);
    expect(imageDimensions(png)).toEqual({ width: 8193, height: 123 });
    expect(imageDimensions(new Uint8Array(3))).toBeNull();
  });
});

it("reads JPEG SOF dimensions after metadata and bounds truncated segments", () => {
  const bytes = new Uint8Array([255, 216, 255, 225, 0, 4, 0, 0, 255, 192, 0, 7, 8, 0, 80, 0, 120]);
  expect(imageDimensions(bytes)).toEqual({ width: 120, height: 80 });
  expect(imageDimensions(bytes.slice(0, 16))).toBeNull();
});
it("reads all three WebP dimension headers before decoding", () => {
  const header = (type: string) => {
    const b = new Uint8Array(30);
    b.set(
      [..."RIFF"].map((c) => c.charCodeAt(0)),
      0,
    );
    b.set(
      [..."WEBP"].map((c) => c.charCodeAt(0)),
      8,
    );
    b.set(
      [...type].map((c) => c.charCodeAt(0)),
      12,
    );
    return b;
  };
  const lossy = header("VP8 ");
  lossy.set([157, 1, 42, 120, 0, 80, 0], 23);
  expect(imageDimensions(lossy)).toEqual({ width: 120, height: 80 });
  const lossless = header("VP8L");
  lossless.set([47, 119, 192, 19, 0], 20);
  expect(imageDimensions(lossless)).toEqual({ width: 120, height: 80 });
  const extended = header("VP8X");
  extended.set([119, 0, 0, 79, 0, 0], 24);
  expect(imageDimensions(extended)).toEqual({ width: 120, height: 80 });
});
