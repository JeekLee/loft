import { useEffect, useRef, useState } from "react";

import { useMediaQuery } from "@/shared/lib/media";

import { composeAvatarSheet, type ComposeOptions, loadBrowserImage, type SheetCanvas } from "../model/compose";
import { type AvatarDirection, type AvatarFrameName, type AvatarLook, type AvatarManifest, appearanceKey } from "../model/manifest";

/** Same pace as the map's walk cycle. */
export const PREVIEW_FRAME_MS = 140;

const browserCompose: ComposeOptions<HTMLCanvasElement> = {
  createCanvas: (width, height) => Object.assign(document.createElement("canvas"), { width, height }),
  loadImage: loadBrowserImage,
};

type AvatarPreviewProps = {
  manifest: AvatarManifest;
  look: Partial<AvatarLook>;
  direction: AvatarDirection;
  /** Accessible name of the picture. */
  label: string;
  /** Tests inject canvases and images; the app uses the browser's. */
  compose?: ComposeOptions<SheetCanvas>;
};

/**
 * The look walking in place, drawn with the map's compositor (`composeAvatarSheet`, ids missing from the
 * manifest fall back to the default per axis). One frame of the sheet is copied to a frame-sized canvas that CSS
 * scales up with crisp pixels. With reduced motion the avatar stands still.
 */
export function AvatarPreview({ manifest, look, direction, label, compose = browserCompose }: AvatarPreviewProps) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [sheet, setSheet] = useState<{ key: string; canvas: SheetCanvas } | null>(null);
  const [step, setStep] = useState(0);
  const reducedMotion = useMediaQuery("(prefers-reduced-motion: reduce)");
  const key = appearanceKey(manifest, look);

  // Composite whenever the resolved look changes (the latest look wins).
  const lookRef = useRef(look);
  lookRef.current = look;
  useEffect(() => {
    let current = true;
    composeAvatarSheet(manifest, lookRef.current, compose).then(
      (canvas) => {
        if (current) setSheet({ key, canvas });
      },
      () => {
        // A missing sheet leaves the previous picture; the save itself does not depend on the preview.
      },
    );
    return () => {
      current = false;
    };
  }, [manifest, key, compose]);

  useEffect(() => {
    if (reducedMotion) return;
    const timer = setInterval(() => setStep((s) => (s + 1) % manifest.walkCycle.length), PREVIEW_FRAME_MS);
    return () => clearInterval(timer);
  }, [manifest, reducedMotion]);

  const frame: AvatarFrameName = reducedMotion ? "walk0" : (manifest.walkCycle[step] ?? "walk0");

  useEffect(() => {
    const context = canvasRef.current?.getContext("2d");
    if (!context || !sheet) return;
    const rect = manifest.frame(direction, frame);
    context.imageSmoothingEnabled = false;
    context.clearRect(0, 0, manifest.frameWidth, manifest.frameHeight);
    context.drawImage(sheet.canvas as unknown as CanvasImageSource, rect.x, rect.y, rect.w, rect.h, 0, 0, rect.w, rect.h);
  }, [manifest, sheet, direction, frame]);

  return (
    <canvas
      ref={canvasRef}
      role="img"
      aria-label={label}
      width={manifest.frameWidth}
      height={manifest.frameHeight}
      data-direction={direction}
      data-frame={frame}
      data-look={sheet?.key ?? ""}
      className="pixelated h-full w-full"
    />
  );
}
