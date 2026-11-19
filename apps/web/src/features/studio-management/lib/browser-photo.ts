import { cropSquare, imageDimensions, resizePhoto, validatePhoto } from "./photo";
export type LocalPhoto = { data: ImageData; working: HTMLCanvasElement; url: string; dispose: () => void };
/** Only local Blob URLs; never persisted, transmitted, logged, or put in a query/mutation cache. */
export async function readLocalPhoto(file: File): Promise<LocalPhoto> {
  const invalid = validatePhoto(file);
  if (invalid) throw new Error(invalid);
  const header = imageDimensions(new Uint8Array(await file.arrayBuffer()));
  if (!header) throw new Error("type");
  const dimensionError = validatePhoto(file, header);
  if (dimensionError) throw new Error(dimensionError);
  let bitmap: ImageBitmap;
  try {
    bitmap = await createImageBitmap(file);
  } catch {
    throw new Error("type");
  }
  try {
    const decodedError = validatePhoto(file, bitmap);
    if (decodedError) throw new Error(decodedError);
    const canvas = document.createElement("canvas");
    canvas.width = bitmap.width;
    canvas.height = bitmap.height;
    const ctx = canvas.getContext("2d", { willReadFrequently: true });
    if (!ctx) throw new Error("type");
    ctx.drawImage(bitmap, 0, 0);
    const data = ctx.getImageData(0, 0, canvas.width, canvas.height);
    // Decode once. Interaction never reads or draws the original-size source.
    const working = document.createElement("canvas");
    const scale = Math.min(1, 1024 / Math.max(bitmap.width, bitmap.height));
    working.width = Math.max(1, Math.round(bitmap.width * scale));
    working.height = Math.max(1, Math.round(bitmap.height * scale));
    working.getContext("2d")!.drawImage(bitmap, 0, 0, working.width, working.height);
    const url = URL.createObjectURL(await photoPng(working));
    return {
      data,
      working,
      url,
      dispose: () => {
        URL.revokeObjectURL(url);
        canvas.width = canvas.height = working.width = working.height = 0;
      },
    };
  } finally {
    bitmap.close();
  }
}
export function renderPhoto(
  photo: LocalPhoto,
  zoom: number,
  x: number,
  y: number,
): HTMLCanvasElement {
  const out = resizePhoto(photo.data, cropSquare(photo.data.width, photo.data.height, zoom, x, y));
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 96;
  canvas.getContext("2d")!.putImageData(new ImageData(new Uint8ClampedArray(out), 96, 96), 0, 0);
  return canvas;
}
export async function photoPng(canvas: HTMLCanvasElement): Promise<Blob> {
  return new Promise((resolve, reject) =>
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("encode"))), "image/png"),
  );
}

/** Fixed-size browser draw from the bounded working source; no full-source pixel loop. */
export function renderInteractivePhoto(photo: LocalPhoto, zoom: number, x: number, y: number): HTMLCanvasElement {
  const crop = cropSquare(photo.data.width, photo.data.height, zoom, x, y);
  const scaleX = photo.working.width / photo.data.width;
  const scaleY = photo.working.height / photo.data.height;
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 96;
  const ctx = canvas.getContext("2d")!;
  ctx.fillRect(0, 0, 96, 96);
  ctx.drawImage(photo.working, crop.x * scaleX, crop.y * scaleY, crop.size * scaleX, crop.size * scaleY, 0, 0, 96, 96);
  return canvas;
}
