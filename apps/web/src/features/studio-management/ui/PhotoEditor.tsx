import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { refetchMyStudio, studioInfoQueryKey } from "@/entities/studio";
import { ApiError } from "@/shared/api/http";
import { studioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { readLocalPhoto, renderPhoto, photoPng, type LocalPhoto } from "../lib/browser-photo";
import { cropSquare, type RGB } from "../lib/photo";
import { DoorPreview } from "./DoorPreview";
import { Confirm, Section } from "./feedback";
const directions = [
  [-1, 0, "left"],
  [0, -1, "up"],
  [0, 1, "down"],
  [1, 0, "right"],
] as const;
type PhotoError = "type" | "size" | "dimensions" | "rate" | "deleteRate" | "generic";
export function PhotoEditor({
  studioId,
  version,
  name,
  color,
}: {
  studioId: string;
  version: number;
  name: string;
  color?: string;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [photo, setPhoto] = useState<LocalPhoto | null>(null);
  const photoRef = useRef<LocalPhoto | null>(null);
  const generation = useRef(0);
  const [zoom, setZoom] = useState(1);
  const [pan, setPan] = useState({ x: 0, y: 0 });
  const [preview, setPreview] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<PhotoError | null>(null);
  const [done, setDone] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const content = useRef<HTMLDivElement>(null);
  const cropFocus = useRef<HTMLDivElement>(null);
  const previewFocus = useRef<HTMLParagraphElement>(null);
  useEffect(() => {
    content.current?.scrollIntoView?.({ block: "start" });
    if (photo) (preview ? previewFocus.current : cropFocus.current)?.focus({ preventScroll: true });
  }, [photo, preview]);
  const fileInput = useRef<HTMLInputElement>(null);
  const drag = useRef<{ x: number; y: number; panX: number; panY: number } | null>(null);
  const palette = useQuery({
    queryKey: ["art", "palette"],
    queryFn: async ({ signal }) => {
      const response = await fetch("/assets/art/palette.json", { signal });
      if (!response.ok) throw new Error("palette");
      const colors = (await response.json()) as { rgb: RGB }[];
      return colors.map((c) => c.rgb);
    },
    staleTime: Infinity,
  });
  const clear = () => {
    generation.current++;
    photoRef.current?.dispose();
    photoRef.current = null;
    setPhoto(null);
    setPreview(null);
  };
  useEffect(
    () => () => {
      generation.current++;
      photoRef.current?.dispose();
    },
    [],
  );
  const pick = async (file: File) => {
    const current = ++generation.current;
    setError(null);
    setDone(false);
    setBusy(true);
    try {
      const next = await readLocalPhoto(file);
      if (current !== generation.current) {
        next.dispose();
        return;
      }
      photoRef.current?.dispose();
      photoRef.current = next;
      setPhoto(next);
      setZoom(1);
      setPan({ x: 0, y: 0 });
      setPreview(null);
    } catch (e) {
      if (current === generation.current)
        setError(
          e instanceof Error && ["type", "size", "dimensions"].includes(e.message)
            ? (e.message as PhotoError)
            : "type",
        );
    } finally {
      if (current === generation.current) setBusy(false);
    }
  };
  const request = async (remove: boolean) => {
    if (busy) return;
    setBusy(true);
    setError(null);
    setDone(false);
    try {
      if (remove) await studioApi.deleteDoorPhoto();
      else {
        if (!photo || !palette.data || !preview) return;
        // Only the processed 20×20 PNG crosses the HTTP boundary. Never pass the File into a mutation.
        const png = await photoPng(renderPhoto(photo, zoom, pan.x, pan.y, palette.data));
        await studioApi.uploadDoorPhoto(png);
      }
      clear();
      setDeleting(false);
      setDone(true);
      await Promise.all([
        refetchMyStudio(queryClient),
        queryClient.invalidateQueries({ queryKey: studioInfoQueryKey(studioId) }),
      ]);
    } catch (e) {
      setError(e instanceof ApiError && e.status === 429 ? (remove ? "deleteRate" : "rate") : "generic");
    } finally {
      setBusy(false);
    }
  };
  const move = (x: number, y: number) => {
    setPan({ x: Math.max(-1, Math.min(1, x)), y: Math.max(-1, Math.min(1, y)) });
    setPreview(null);
  };
  const crop = photo ? cropSquare(photo.data.width, photo.data.height, zoom, pan.x, pan.y) : null;
  return (
    <div ref={content}>
      <Section
        title={t(
          photo && !preview
            ? "management.photo.cropTitle"
            : preview
              ? "management.photo.previewTitle"
              : "management.photo.title",
        )}
      >
        <input
          className="sr-only"
          ref={fileInput}
          type="file"
          accept="image/jpeg,image/png,image/webp"
          aria-label={t("management.photo.pick")}
          disabled={busy}
          onChange={(e) => {
            const file = e.target.files?.[0];
            e.target.value = "";
            if (file) void pick(file);
          }}
        />
        {photo && crop && !preview ? (
          <>
            <p className="text-text-muted">{t("management.photo.cropHint")}</p>
            <div
              className="management-crop"
              ref={cropFocus}
              role="group"
              tabIndex={0}
              aria-label={t("management.photo.position")}
              aria-describedby="crop-position"
              onKeyDown={(e) => {
                const d: Record<string, [number, number]> = {
                  ArrowLeft: [-0.1, 0],
                  ArrowRight: [0.1, 0],
                  ArrowUp: [0, -0.1],
                  ArrowDown: [0, 0.1],
                };
                const delta = d[e.key];
                if (delta) {
                  e.preventDefault();
                  move(pan.x + delta[0], pan.y + delta[1]);
                }
              }}
              onPointerDown={(e) => {
                e.currentTarget.setPointerCapture(e.pointerId);
                drag.current = { x: e.clientX, y: e.clientY, panX: pan.x, panY: pan.y };
              }}
              onPointerUp={() => {
                drag.current = null;
              }}
              onPointerCancel={() => {
                drag.current = null;
              }}
              onPointerMove={(e) => {
                const start = drag.current;
                if (!start) return;
                const scale = e.currentTarget.clientWidth / crop.size;
                move(
                  start.panX -
                    (2 * (e.clientX - start.x)) / (Math.max(1, photo.data.width - crop.size) * scale),
                  start.panY -
                    (2 * (e.clientY - start.y)) / (Math.max(1, photo.data.height - crop.size) * scale),
                );
              }}
            >
              <img
                src={photo.url}
                alt={t("management.photo.cropAlt")}
                draggable={false}
                style={{
                  width: `${(photo.data.width / crop.size) * 100}%`,
                  maxWidth: "none",
                  transform: `translate(${(-crop.x / photo.data.width) * 100}%, ${(-crop.y / photo.data.height) * 100}%)`,
                }}
              />
            </div>
            <label htmlFor="crop-zoom">{t("management.photo.zoom")}</label>
            <input
              id="crop-zoom"
              type="range"
              min={1}
              max={3}
              step={0.05}
              value={zoom}
              aria-valuetext={t("management.photo.zoomValue", { percent: Math.round(zoom * 100) })}
              onChange={(e) => {
                setZoom(Number(e.target.value));
                setPreview(null);
              }}
            />
            <div className="management-row">
              {directions.map(([x, y, key]) => (
                <button
                  type="button"
                  key={key}
                  className={buttonClass("secondary")}
                  aria-label={t(`management.photo.${key}Label`)}
                  onClick={() => move(pan.x + x * 0.1, pan.y + y * 0.1)}
                >
                  {t(`management.photo.${key}`)}
                </button>
              ))}
              <button
                type="button"
                className={buttonClass("secondary")}
                onClick={() => {
                  setPan({ x: 0, y: 0 });
                  setZoom(1);
                }}
              >
                {t("management.photo.center")}
              </button>
            </div>
            <p id="crop-position" className="text-text-muted">
              {t("management.photo.positionValue", {
                x: Math.round(pan.x * 100),
                y: Math.round(pan.y * 100),
              })}
            </p>
            <p className="text-text-muted">{t("management.photo.keyboardHint")}</p>
            <div className="management-row">
              <button
                type="button"
                className={buttonClass("secondary")}
                disabled={busy}
                onClick={() => fileInput.current?.click()}
              >
                {t("management.photo.other")}
              </button>
              <button
                type="button"
                className={buttonClass("primary")}
                disabled={busy || !palette.data}
                onClick={() => {
                  if (palette.data)
                    setPreview(renderPhoto(photo, zoom, pan.x, pan.y, palette.data).toDataURL("image/png"));
                }}
              >
                {t("management.photo.preview")}
              </button>
              <button type="button" className={buttonClass("secondary")} onClick={clear}>
                {t("computer.cancel")}
              </button>
            </div>
          </>
        ) : (
          <>
            {preview ? (
              <>
                <p ref={previewFocus} tabIndex={-1}>
                  {t("management.photo.previewHint")}
                </p>
                <div className="management-preview-grid">
                  {([2, 3, 4] as const).map((zoom) => (
                    <DoorPreview
                      key={zoom}
                      name={name}
                      photo={preview}
                      color={color}
                      zoom={zoom}
                      caption={t("management.photo.zoomCaption", { zoom })}
                    />
                  ))}
                </div>
                <p className="text-text-muted">{t("management.photo.previewDetail")}</p>
                <div className="management-row">
                  <button
                    type="button"
                    className={buttonClass("secondary")}
                    disabled={busy}
                    onClick={() => setPreview(null)}
                  >
                    {t("management.photo.adjust")}
                  </button>
                  <button
                    type="button"
                    className={buttonClass("primary")}
                    disabled={busy}
                    onClick={() => void request(false)}
                  >
                    {t(busy ? "management.photo.uploading" : "management.photo.upload")}
                  </button>
                </div>
              </>
            ) : (
              <>
                {version ? (
                  <div className="management-photo-current">
                    <img
                      className="management-photo"
                      src={`/api/studios/${encodeURIComponent(studioId)}/door-photo?v=${version}`}
                      alt={t("management.photo.currentAlt")}
                    />
                    <p>{t("management.photo.existing")}</p>
                  </div>
                ) : (
                  <div className="management-empty">
                    <p>{t("management.photo.empty")}</p>
                    <p className="text-text-muted">{t("management.photo.emptyHint")}</p>
                  </div>
                )}
                <div className="management-row">
                  <button
                    type="button"
                    className={buttonClass("primary")}
                    disabled={busy}
                    onClick={() => fileInput.current?.click()}
                  >
                    {t(version ? "management.photo.replace" : "management.photo.pick")}
                  </button>
                  {version > 0 && (
                    <button
                      type="button"
                      className={buttonClass("secondary")}
                      disabled={busy}
                      onClick={() => {
                        setError(null);
                        setDeleting(true);
                      }}
                    >
                      {t("management.photo.delete")}
                    </button>
                  )}
                </div>
                <p className="text-text-muted">{t("management.photo.fileHint")}</p>
                <p className="text-text-muted">{t("management.photo.private")}</p>
              </>
            )}
          </>
        )}
        {(error || palette.isError) && (
          <p role="alert" className="text-danger">
            {t(`management.photo.error.${error ?? "generic"}`)}
          </p>
        )}
        {done && <p role="status">{t("management.saved")}</p>}
        {busy && !preview && <p role="status">{t("management.saving")}</p>}
        {deleting && (
          <Confirm
            title={t("management.photo.deleteTitle")}
            body={t("management.photo.deleteBody")}
            action={t("management.photo.delete")}
            busy={busy}
            error={error ? t(`management.photo.error.${error}`) : undefined}
            onCancel={() => setDeleting(false)}
            onConfirm={() => void request(true)}
          />
        )}
      </Section>
    </div>
  );
}
