import { cropSquare, imageDimensions, pixelate, validatePhoto, type RGB } from "./photo";
export type LocalPhoto = { data: ImageData; url: string; dispose: () => void };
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
    const url = URL.createObjectURL(file);
    return {
      data,
      url,
      dispose: () => {
        URL.revokeObjectURL(url);
        canvas.width = canvas.height = 0;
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
  palette: readonly RGB[],
): HTMLCanvasElement {
  const out = pixelate(photo.data, cropSquare(photo.data.width, photo.data.height, zoom, x, y), palette);
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = 20;
  canvas.getContext("2d")!.putImageData(new ImageData(new Uint8ClampedArray(out), 20, 20), 0, 0);
  return canvas;
}
export async function photoPng(canvas: HTMLCanvasElement): Promise<Blob> {
  return new Promise((resolve, reject) =>
    canvas.toBlob((blob) => (blob ? resolve(blob) : reject(new Error("encode"))), "image/png"),
  );
}
