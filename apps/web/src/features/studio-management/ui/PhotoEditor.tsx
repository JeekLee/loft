import { isLegacyDoorPhoto } from "@/shared/lib/door-photo";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useMemo, useRef, useState } from "react";
import { refetchMyStudio, studioInfoQueryKey } from "@/entities/studio";
import { ApiError } from "@/shared/api/http";
import { studioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { readLocalPhoto, renderPhoto, renderInteractivePhoto, photoPng, type LocalPhoto } from "../lib/browser-photo";
import { cropSquare } from "../lib/photo";
import { DoorPreview } from "./DoorPreview";
import { Confirm, Section } from "./feedback";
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
  const interactivePreview = useMemo(
    () => photo ? renderInteractivePhoto(photo, zoom, pan.x, pan.y).toDataURL("image/png") : null,
    [photo, zoom, pan],
  );
  const [thumbnail, setThumbnail] = useState<{ photo: LocalPhoto; zoom: number; x: number; y: number; url: string } | null>(null);
  useEffect(() => {
    if (!photo) return;
    // Cancel stale exports during a drag/key repeat; full-quality work only runs after settling.
    const timer = window.setTimeout(() => {
      setThumbnail({ photo, zoom, x: pan.x, y: pan.y, url: renderPhoto(photo, zoom, pan.x, pan.y).toDataURL("image/png") });
    }, 250);
    return () => window.clearTimeout(timer);
  }, [photo, zoom, pan]);
  const preview = thumbnail?.photo === photo && thumbnail?.zoom === zoom && thumbnail?.x === pan.x && thumbnail?.y === pan.y
    ? thumbnail.url : interactivePreview;
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<PhotoError | null>(null);
  const [done, setDone] = useState<"upload" | "remove" | null>(null);
  const [deleting, setDeleting] = useState(false);
  const content = useRef<HTMLDivElement>(null);
  const cropFocus = useRef<HTMLDivElement>(null);
  useEffect(() => {
    content.current?.scrollIntoView?.({ block: "start" });
    if (photo) cropFocus.current?.focus({ preventScroll: true });
  }, [photo]);
  const fileInput = useRef<HTMLInputElement>(null);
  const drag = useRef<{ x: number; y: number; panX: number; panY: number } | null>(null);
  const clear = () => {
    generation.current++;
    photoRef.current?.dispose();
    photoRef.current = null;
    setPhoto(null);
    setThumbnail(null);
    setError(null);
    drag.current = null;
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
    setDone(null);
    setBusy(true);
    try {
      const next = await readLocalPhoto(file);
      if (current !== generation.current) {
        next.dispose();
        return;
      }
      photoRef.current?.dispose();
      photoRef.current = next;
      setThumbnail(null);
      setPhoto(next);
      setZoom(1);
      setPan({ x: 0, y: 0 });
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
    setDone(null);
    try {
      if (remove) await studioApi.deleteDoorPhoto();
      else {
        if (!photo) return;
        // Only the processed 96×96 PNG crosses the HTTP boundary. Never pass the File into a mutation.
        const png = await photoPng(renderPhoto(photo, zoom, pan.x, pan.y));
        await studioApi.uploadDoorPhoto(png);
      }
      clear();
      setDeleting(false);
      setDone(remove ? "remove" : "upload");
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
  const changeZoom = (delta: number) => {
    setZoom((value) => Math.max(1, Math.min(3, Math.round((value + delta) * 100) / 100)));
  };
  const move = (x: number, y: number) => {
    setPan({ x: Math.max(-1, Math.min(1, x)), y: Math.max(-1, Math.min(1, y)) });
  };
  const crop = photo ? cropSquare(photo.data.width, photo.data.height, zoom, pan.x, pan.y) : null;
  return (
    <div ref={content}>
      <Section
        title={t(photo ? "management.photo.cropTitle" : "management.photo.title")}
      >
        {done && <p role="status" className="border border-live bg-live/10 p-3 text-live">{t(done === "upload" ? "management.photo.saved" : "management.saved")}</p>}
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
        {photo && crop ? (
          <>
            <p className="text-text-muted">{t("management.photo.cropHint")}</p>
            <div className="management-photo-edit">
              <div>
                <div
                  className="management-crop"
                  ref={cropFocus}
                  role="group"
                  tabIndex={0}
                  aria-label={t("management.photo.position")}
                  aria-describedby="crop-position crop-keyboard"
                  onKeyDown={(e) => {
                    const d: Record<string, [number, number]> = {
                      ArrowLeft: [-0.1, 0],
                      ArrowRight: [0.1, 0],
                      ArrowUp: [0, -0.1],
                      ArrowDown: [0, 0.1],
                    };
                    if (busy || e.altKey || e.ctrlKey || e.metaKey) return;
                    if (["-", "+", "="].includes(e.key)) {
                      e.preventDefault();
                      changeZoom(e.key === "-" ? -0.1 : 0.1);
                    }
                    const delta = d[e.key];
                    if (delta) {
                      e.preventDefault();
                      move(pan.x + delta[0], pan.y + delta[1]);
                    }
                  }}
                  onPointerDown={(e) => {
                    if (busy || e.button !== 0) return;
                    e.currentTarget.focus();
                    e.currentTarget.setPointerCapture(e.pointerId);
                    drag.current = { x: e.clientX, y: e.clientY, panX: pan.x, panY: pan.y };
                  }}
                  onPointerUp={() => {
                    drag.current = null;
                  }}
                  onLostPointerCapture={() => {
                    drag.current = null;
                  }}
                  onPointerCancel={() => {
                    drag.current = null;
                  }}
                  onPointerMove={(e) => {
                    const start = drag.current;
                    if (!start || busy) return;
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
                      height: `${(photo.data.height / crop.size) * 100}%`,
                      maxWidth: "none",
                      transform: `translate(${(-crop.x / photo.data.width) * 100}%, ${(-crop.y / photo.data.height) * 100}%)`,
                    }}
                  />
                </div>
                <div className="management-row management-photo-zoom" aria-label={t("management.photo.zoom")}>
                  <button type="button" className={buttonClass("secondary")} aria-label={t("management.photo.zoomOut")} disabled={busy || zoom <= 1} onClick={() => changeZoom(-0.1)}>−</button>
                  <span>{t("management.photo.zoomValue", { percent: Math.round(zoom * 100) })}</span>
                  <button type="button" className={buttonClass("secondary")} aria-label={t("management.photo.zoomIn")} disabled={busy || zoom >= 3} onClick={() => changeZoom(0.1)}>+</button>
                </div>
              </div>
              <DoorPreview name={name} photo={preview ?? undefined} color={color} zoom={2} caption={t("management.photo.livePreview")} />
            </div>
            <p id="crop-position" className="sr-only">
              {t("management.photo.positionValue", {
                x: Math.round(pan.x * 100),
                y: Math.round(pan.y * 100),
              })}
            </p>
            <p id="crop-keyboard" className="text-text-muted">{t("management.photo.keyboardHint")}</p>
            <div className="management-row">
              <button
                type="button"
                className={buttonClass("secondary")}
                disabled={busy}
                onClick={() => fileInput.current?.click()}
              >
                {t("management.photo.other")}
              </button>
              <button type="button" className={buttonClass("secondary")} disabled={busy} onClick={clear}>
                {t("computer.cancel")}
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
                  onLoad={(e) => { e.currentTarget.style.imageRendering = isLegacyDoorPhoto(e.currentTarget) ? "pixelated" : "auto"; }}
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
          </>
        )}
        <p className="text-text-muted">{t("management.photo.private")}</p>
        {error && (
          <p role="alert" className="text-danger">
            {t(`management.photo.error.${error}`)}
          </p>
        )}
        {busy && <p role="status">{t("management.saving")}</p>}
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
