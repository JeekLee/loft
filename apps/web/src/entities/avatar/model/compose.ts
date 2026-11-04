import { type AvatarLook, type AvatarManifest, parseAvatarManifest, sheetsFor } from "./manifest";

/**
 * Composites an avatar's layer sheets into one sheet (same 160×128 layout: rows = directions, columns =
 * frames). No engine dependency: the map (Phaser texture adapter in widgets/world-map) and the avatar editor
 * preview (W8) both draw from the returned canvas.
 */

/** The part of a canvas the compositor needs (HTMLCanvasElement and OffscreenCanvas both fit). */
export type SheetCanvas = {
  getContext(type: "2d"): { imageSmoothingEnabled: boolean; drawImage(image: CanvasImageSource, x: number, y: number): void } | null;
};

export type ComposeOptions<C extends SheetCanvas> = {
  createCanvas: (width: number, height: number) => C;
  loadImage: (url: string) => Promise<CanvasImageSource>;
  /** Prefix of the manifest's sheet paths (default `/assets/art/`). */
  baseUrl?: string;
};

export async function composeAvatarSheet<C extends SheetCanvas>(
  manifest: AvatarManifest,
  look: Partial<AvatarLook>,
  options: ComposeOptions<C>,
): Promise<C> {
  const base = options.baseUrl ?? "/assets/art/";
  const images = await Promise.all(sheetsFor(manifest, look).map((sheet) => options.loadImage(base + sheet)));
  const canvas = options.createCanvas(manifest.sheetWidth, manifest.sheetHeight);
  const context = canvas.getContext("2d");
  if (!context) throw new Error("2d canvas unavailable");
  context.imageSmoothingEnabled = false;
  for (const image of images) context.drawImage(image, 0, 0);
  return canvas;
}

const imageCache = new Map<string, Promise<HTMLImageElement>>();

/** Browser image loader with a per-URL cache (sheets are shared by many looks). */
export function loadBrowserImage(url: string): Promise<HTMLImageElement> {
  const cached = imageCache.get(url);
  if (cached) return cached;
  const promise = new Promise<HTMLImageElement>((resolve, reject) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error(`Could not load ${url}`));
    image.src = url;
  });
  promise.catch(() => imageCache.delete(url));
  imageCache.set(url, promise);
  return promise;
}

let manifestPromise: Promise<AvatarManifest> | null = null;

/** Fetches `/assets/art/avatar/avatar-manifest.json` once. */
export function loadAvatarManifest(
  fetchJson: (url: string) => Promise<unknown> = async (url) => (await fetch(url)).json(),
): Promise<AvatarManifest> {
  manifestPromise ??= fetchJson("/assets/art/avatar/avatar-manifest.json").then(parseAvatarManifest);
  manifestPromise.catch(() => {
    manifestPromise = null;
  });
  return manifestPromise;
}
