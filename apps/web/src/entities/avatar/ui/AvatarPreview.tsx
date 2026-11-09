import { useEffect, useRef, useState } from "react";

import { useTranslation } from "@/shared/lib/i18n";
import { useMediaQuery } from "@/shared/lib/media";
import { recordClientEvent } from "@/shared/lib/telemetry";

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
  /** Decorative list avatar: fills its small box and has no nested retry control. */
  compact?: boolean;
  /** Tests inject canvases and images; the app uses the browser's. */
  compose?: ComposeOptions<SheetCanvas>;
};

/**
 * The look walking in place, drawn with the map's compositor (`composeAvatarSheet`, ids missing from the
 * manifest fall back to the default per axis). One frame of the sheet is copied to a frame-sized canvas that CSS
 * scales up with crisp pixels. With reduced motion the avatar stands still. A sheet that fails to load (404,
 * network, a sheet the art track renamed) is recorded (`avatar_preview_failed`) and the preview says so with a
 * retry button; saving the look does not depend on it. Fills its (sized) container.
 */
export function AvatarPreview({ manifest, look, direction, label, compact = false, compose = browserCompose }: AvatarPreviewProps) {
  const { t } = useTranslation();
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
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
        if (!current) return;
        setSheet({ key, canvas });
        setFailed(false);
      },
      (error: unknown) => {
        if (!current) return;
        recordClientEvent("avatar_preview_failed", {
          look: key,
          error: error instanceof Error ? error.message : String(error),
        });
        setFailed(true);
      },
    );
    return () => {
      current = false;
    };
  }, [manifest, key, compose, attempt]);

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
  }, [manifest, sheet, direction, frame, failed]);

  if (failed && compact) return <span aria-hidden="true" className="block h-full w-full bg-surface-raised" />;
  if (failed) {
    return (
      <div role="alert" className="flex h-full w-full flex-col items-center justify-center gap-1 p-2 text-center">
        <p className="text-xs text-text-muted">{t("avatar.editor.previewFailed")}</p>
        <button
          type="button"
          onClick={() => setAttempt((n) => n + 1)}
          className="min-h-10 rounded-lg border border-border bg-surface px-2 text-xs font-semibold text-text"
        >
          {t("avatar.editor.retry")}
        </button>
      </div>
    );
  }

  const Frame = compact ? "span" : "div";
  return (
    <Frame className={`flex h-full w-full items-center justify-center ${compact ? "p-0" : "p-4"}`}>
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
    </Frame>
  );
}
