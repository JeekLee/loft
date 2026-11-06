import { useMutation } from "@tanstack/react-query";
import { type CSSProperties, useEffect, useRef, useState } from "react";
import { playbackErrorKey } from "@/entities/playback";
import { type Upload, useMyUploads } from "@/entities/upload";
import {
  DeleteUploadDialog,
  EditUploadDialog,
  UploadForm,
  formatMegabytes,
} from "@/features/my-uploads";
import { queueApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { formatSongTime } from "@/shared/lib/playback";
import { buttonClass } from "@/shared/ui/button";
import { tokens } from "@/shared/ui/tokens";
import "./inventory.css";

const vars = {
  "--inv-target": tokens.target.windowControl,
  "--inv-slot": tokens.layout.inventory.slot,
  "--inv-detail": tokens.layout.inventory.detail,
  "--inv-cover": tokens.layout.inventory.cover,
  "--inv-gap": tokens.spacing[3],
  "--inv-section": tokens.spacing[6],
  "--inv-border": tokens.color.border.DEFAULT,
  "--inv-bg": tokens.color.bg,
  "--inv-primary": tokens.color.primary.DEFAULT,
  "--inv-live": tokens.color.live,
  "--inv-muted": tokens.color.text.muted,
  "--inv-inset": tokens.spacing[4],
  "--inv-line": tokens.line.hair,
} as CSSProperties;

export function InventoryCover({ upload }: { upload: Upload }) {
  return upload.coverUrl ? (
    <img src={upload.coverUrl} alt="" className="inventory-cover" />
  ) : (
    <svg
      className="inventory-cover inventory-lp"
      viewBox="0 0 100 100"
      aria-hidden="true"
    >
      <circle cx="50" cy="50" r="43" fill="currentColor" />
      <g fill="none" stroke="var(--inv-muted)">
        <circle cx="50" cy="50" r="34" />
        <circle cx="50" cy="50" r="29" />
        <circle cx="50" cy="50" r="24" />
      </g>
      <circle cx="50" cy="50" r="14" fill="var(--inv-primary)" />
      <circle cx="50" cy="50" r="3" fill="var(--inv-bg)" />
    </svg>
  );
}

export function InventorySongs({ studioId }: { studioId: string | null }) {
  const { t } = useTranslation();
  const uploads = useMyUploads();
  const items = uploads.data?.items ?? [];
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const selected = items.find((item) => item.id === selectedId) ?? items[0];
  const [dialog, setDialog] = useState<{
    kind: "edit" | "delete";
    upload: Upload;
  } | null>(null);
  const [uploading, setUploading] = useState(false);
  const [status, setStatus] = useState("");
  const grid = useRef<HTMLDivElement>(null);
  const action = useRef<HTMLButtonElement>(null);
  const slots = useRef(new Map<string, HTMLButtonElement>());
  const [columns, setColumns] = useState(6);
  useEffect(() => {
    const node = grid.current;
    if (!node || typeof ResizeObserver === "undefined") return;
    const observer = new ResizeObserver(() => {
      const computed = getComputedStyle(node);
      setColumns(Math.max(1, computed.gridTemplateColumns.split(" ").length));
    });
    observer.observe(node);
    return () => observer.disconnect();
  }, [uploads.isPending]);
  const add = useMutation({
    mutationFn: (upload: Upload) =>
      queueApi.add(studioId!, { source: "UPLOAD", uploadId: upload.id }),
    onSuccess: () => setStatus(t("inventory.queued")),
  });
  const focusSlot = (index: number) => {
    const next = items[Math.max(0, Math.min(items.length - 1, index))];
    if (next) {
      setSelectedId(next.id);
      slots.current.get(next.id)?.focus();
    }
  };
  const mb = (bytes: number) => formatMegabytes(bytes).replace("MB", "");
  const emptyCount =
    items.length === 0
      ? columns
      : (columns - (items.length % columns)) % columns;
  return (
    <div className="inventory-songs" style={vars}>
      <div className="inventory-toolbar">
        <div>
          <h3 className="font-sans font-semibold text-xl text-text">
            {t("inventory.songs")}
          </h3>
          <p className="text-sm text-text-muted">{t("inventory.hint")}</p>
        </div>
        {uploads.data ? (
          <div className="inventory-capacity">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span>{t("inventory.weight")}</span>
              <strong>
                {t("inventory.capacity", {
                  used: mb(uploads.data.usedBytes),
                  limit: mb(uploads.data.limitBytes),
                })}
              </strong>
            </div>
            <progress
              aria-label={t("inventory.weight")}
              value={Math.min(uploads.data.usedBytes, uploads.data.limitBytes)}
              max={uploads.data.limitBytes}
            />
            <p>
              {t("inventory.remaining", {
                size: mb(
                  Math.max(0, uploads.data.limitBytes - uploads.data.usedBytes),
                ),
              })}
            </p>
          </div>
        ) : null}
        <button
          type="button"
          className={buttonClass("primary")}
          onClick={() => setUploading(true)}
        >
          {t("upload.open")}
        </button>
      </div>
      {uploading ? (
        <UploadForm
          onUploaded={(upload) => {
            setUploading(false);
            setSelectedId(upload.id);
            setStatus(t("upload.form.done", { title: upload.title }));
          }}
          onCancel={() => setUploading(false)}
        />
      ) : null}
      <p role="status" className={status ? "text-sm text-live" : "sr-only"}>
        {status}
      </p>
      {uploads.isPending ? (
        <p>{t("upload.loading")}</p>
      ) : uploads.isError ? (
        <p role="alert">{t("upload.loadFailed")}</p>
      ) : (
        <div className="inventory-library">
          <div className="min-w-0">
            <div className="mb-4 flex flex-wrap justify-between gap-2 text-xs text-text-muted">
              <span>{t("inventory.count", { count: items.length })}</span>
              <span>{t("inventory.keyboard")}</span>
            </div>
            {items.length === 0 ? (
              <p className="mb-4 text-sm text-text-muted">
                {t("upload.empty")}
              </p>
            ) : null}
            <div
              className="inventory-grid"
              ref={grid}
              role="listbox"
              aria-label={t("upload.listLabel")}
            >
              {items.map((upload, index) => (
                <button
                  key={upload.id}
                  type="button"
                  role="option"
                  aria-selected={selected?.id === upload.id}
                  tabIndex={selected?.id === upload.id ? 0 : -1}
                  aria-label={`${upload.title} · ${formatSongTime(upload.durationMs)} · ${formatMegabytes(upload.sizeBytes)}`}
                  ref={(node) => {
                    if (node) slots.current.set(upload.id, node);
                    else slots.current.delete(upload.id);
                  }}
                  onClick={() => {
                    setSelectedId(upload.id);
                    add.reset();
                  }}
                  onKeyDown={(event) => {
                    const delta: Record<string, number> = {
                      ArrowRight: 1,
                      ArrowLeft: -1,
                      ArrowDown: columns,
                      ArrowUp: -columns,
                    };
                    if (event.key in delta) {
                      event.preventDefault();
                      focusSlot(index + delta[event.key]!);
                    } else if (event.key === "Home" || event.key === "End") {
                      event.preventDefault();
                      focusSlot(event.key === "Home" ? 0 : items.length - 1);
                    } else if (event.key === "Enter" || event.key === " ") {
                      event.preventDefault();
                      action.current?.focus();
                    }
                  }}
                  className="inventory-item"
                >
                  <span className="inventory-slot">
                    <InventoryCover upload={upload} />
                  </span>
                  <span className="inventory-item-title">{upload.title}</span>
                </button>
              ))}
              {Array.from({ length: emptyCount }, (_, index) => (
                <div
                  key={index}
                  className="inventory-slot inventory-empty"
                  aria-hidden="true"
                />
              ))}
            </div>
          </div>
          {selected ? (
            <section
              className="inventory-detail"
              aria-label={t("inventory.selected")}
            >
              <div className="inventory-large-cover">
                <InventoryCover upload={selected} />
              </div>
              <h3 className="break-words text-lg font-semibold">
                {selected.title}
              </h3>
              <p className="text-sm text-text-muted">
                {t("upload.meta", {
                  duration: formatSongTime(selected.durationMs),
                  size: formatMegabytes(selected.sizeBytes),
                })}
              </p>
              <p className="text-sm text-text-muted">
                {t("inventory.lyrics", {
                  value: t(
                    selected.lyricsKind === "NONE"
                      ? "inventory.no"
                      : "inventory.yes",
                  ),
                })}
              </p>
              <div className="inventory-actions">
                <button
                  ref={action}
                  type="button"
                  className={buttonClass("secondary")}
                  onClick={() => setDialog({ kind: "edit", upload: selected })}
                >
                  {t("inventory.edit")}
                </button>
                <button
                  type="button"
                  className={buttonClass("primary")}
                  disabled={!studioId || add.isPending}
                  aria-describedby={
                    !studioId ? "inventory-no-queue" : undefined
                  }
                  onClick={() => add.mutate(selected)}
                >
                  {t("inventory.enqueue")}
                </button>
                {!studioId ? (
                  <p
                    id="inventory-no-queue"
                    className="text-xs text-text-muted"
                  >
                    {t("inventory.noQueue")}
                  </p>
                ) : null}
                {add.isError ? (
                  <p role="alert" className="text-sm text-danger">
                    {t(playbackErrorKey(add.error))}
                  </p>
                ) : null}
                <button
                  type="button"
                  className={buttonClass("danger")}
                  onClick={() =>
                    setDialog({ kind: "delete", upload: selected })
                  }
                >
                  {t("upload.remove")}
                </button>
              </div>
            </section>
          ) : null}
        </div>
      )}
      {dialog?.kind === "edit" ? (
        <EditUploadDialog
          upload={dialog.upload}
          onClose={() => setDialog(null)}
          onSaved={() => {
            setStatus(t("upload.editor.saved", { title: dialog.upload.title }));
            setDialog(null);
          }}
        />
      ) : null}
      {dialog?.kind === "delete" ? (
        <DeleteUploadDialog
          upload={dialog.upload}
          onClose={() => setDialog(null)}
          onDeleted={() => {
            setStatus(t("upload.delete.done", { title: dialog.upload.title }));
            setDialog(null);
          }}
        />
      ) : null}
    </div>
  );
}
