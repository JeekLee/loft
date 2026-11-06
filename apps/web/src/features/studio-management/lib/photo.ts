/** Pure, deterministic area integration and OKLab quantization. No browser, storage or network access. */
export type RGB = readonly [number, number, number];
export type Crop = { x: number; y: number; size: number };
export type Dimensions = { width: number; height: number };
const clamp = (v: number, min: number, max: number) => Math.min(max, Math.max(min, v));
export function cropSquare(width: number, height: number, zoom: number, panX: number, panY: number): Crop {
  const size = Math.min(width, height) / clamp(zoom, 1, 3);
  return {
    x: ((width - size) * (clamp(panX, -1, 1) + 1)) / 2,
    y: ((height - size) * (clamp(panY, -1, 1) + 1)) / 2,
    size,
  };
}
export function validatePhoto(
  file: { type: string; size: number },
  dimensions?: Dimensions,
): "type" | "size" | "dimensions" | null {
  if (!["image/jpeg", "image/png", "image/webp"].includes(file.type)) return "type";
  if (file.size > 5 * 1024 * 1024) return "size";
  if (
    dimensions &&
    (dimensions.width < 1 || dimensions.height < 1 || dimensions.width > 8192 || dimensions.height > 8192)
  )
    return "dimensions";
  return null;
}
const ascii = (b: Uint8Array, at: number, n: number) => String.fromCharCode(...b.slice(at, at + n));
/** Reads bounded file bytes before invoking a browser decoder (PNG, JPEG SOF, WebP VP8/VP8L/VP8X). */
export function imageDimensions(b: Uint8Array): Dimensions | null {
  const view = new DataView(b.buffer, b.byteOffset, b.byteLength);
  if (b.length >= 24 && b[0] === 137 && ascii(b, 1, 3) === "PNG" && ascii(b, 12, 4) === "IHDR")
    return { width: view.getUint32(16), height: view.getUint32(20) };
  if (b.length >= 30 && ascii(b, 0, 4) === "RIFF" && ascii(b, 8, 4) === "WEBP") {
    const type = ascii(b, 12, 4);
    if (type === "VP8X")
      return {
        width: 1 + b[24]! + (b[25]! << 8) + (b[26]! << 16),
        height: 1 + b[27]! + (b[28]! << 8) + (b[29]! << 16),
      };
    if (type === "VP8 " && b.length >= 30 && b[23] === 157 && b[24] === 1 && b[25] === 42)
      return { width: view.getUint16(26, true) & 0x3fff, height: view.getUint16(28, true) & 0x3fff };
    if (type === "VP8L" && b[20] === 47)
      return {
        width: 1 + b[21]! + ((b[22]! & 63) << 8),
        height: 1 + (b[22]! >> 6) + (b[23]! << 2) + ((b[24]! & 15) << 10),
      };
  }
  if (b[0] === 255 && b[1] === 216) {
    let p = 2;
    while (p + 4 <= b.length) {
      if (b[p++] !== 255) return null;
      while (b[p] === 255) p++;
      const marker = b[p++]!;
      if (marker === 217 || marker === 218) return null;
      if (marker === 1 || (marker >= 208 && marker <= 215)) continue;
      if (p + 2 > b.length) return null;
      const len = view.getUint16(p);
      if (len < 2 || p + len > b.length) return null;
      if ([192, 193, 194, 195, 197, 198, 199, 201, 202, 203, 205, 206, 207].includes(marker) && len >= 7)
        return { width: view.getUint16(p + 5), height: view.getUint16(p + 3) };
      p += len;
    }
  }
  return null;
}
export function oklab(rgb: RGB): RGB {
  const [r, g, b] = rgb.map((v) => {
    const n = v / 255;
    return n <= 0.04045 ? n / 12.92 : ((n + 0.055) / 1.055) ** 2.4;
  }) as [number, number, number];
  const l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
  const m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
  const s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
  return [
    0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s,
    1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s,
    0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s,
  ];
}
function nearest(lab: RGB, palette: readonly RGB[], labs: readonly RGB[]): RGB {
  if (!palette.length) throw new Error("Empty palette");
  let index = 0,
    distance = Infinity;
  labs.forEach((c, i) => {
    const d = (lab[0] - c[0]) ** 2 + (lab[1] - c[1]) ** 2 + (lab[2] - c[2]) ** 2;
    if (d < distance) {
      index = i;
      distance = d;
    }
  });
  return palette[index]!;
}
export function nearestColor(rgb: RGB, palette: readonly RGB[]): RGB {
  return nearest(oklab(rgb), palette, palette.map(oklab));
}
export function pixelate(
  source: Dimensions & { data: Uint8ClampedArray },
  crop: Crop,
  palette: readonly RGB[],
): Uint8ClampedArray {
  if (
    ![crop.x, crop.y, crop.size, source.width, source.height].every(Number.isFinite) ||
    crop.size <= 0 ||
    crop.x < 0 ||
    crop.y < 0 ||
    crop.x + crop.size > source.width + 1e-8 ||
    crop.y + crop.size > source.height + 1e-8 ||
    source.data.length !== source.width * source.height * 4
  )
    throw new Error("Invalid crop");
  const out = new Uint8ClampedArray(20 * 20 * 4),
    labs = palette.map(oklab),
    step = crop.size / 20;
  for (let y = 0; y < 20; y++)
    for (let x = 0; x < 20; x++) {
      const left = crop.x + x * step,
        top = crop.y + y * step,
        right = left + step,
        bottom = top + step;
      let r = 0,
        g = 0,
        b = 0,
        area = 0;
      for (let sy = Math.floor(top); sy < Math.ceil(bottom); sy++)
        for (let sx = Math.floor(left); sx < Math.ceil(right); sx++) {
          const weight =
            Math.max(0, Math.min(sx + 1, right) - Math.max(sx, left)) *
            Math.max(0, Math.min(sy + 1, bottom) - Math.max(sy, top));
          if (weight === 0) continue;
          const i = (Math.min(source.height - 1, sy) * source.width + Math.min(source.width - 1, sx)) * 4,
            alpha = source.data[i + 3]! / 255;
          // Transparent input is composited over black before palette matching; output is always opaque.
          r += source.data[i]! * alpha * weight;
          g += source.data[i + 1]! * alpha * weight;
          b += source.data[i + 2]! * alpha * weight;
          area += weight;
        }
      out.set([...nearest(oklab([r / area, g / area, b / area]), palette, labs), 255], (y * 20 + x) * 4);
    }
  return out;
}
