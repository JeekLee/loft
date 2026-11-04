import { useState } from "react";

import { type Upload, useMyUploads } from "@/entities/upload";
import { useTranslation } from "@/shared/lib/i18n";
import { formatSongTime } from "@/shared/lib/playback";
import { buttonClass } from "@/shared/ui/button";

import { formatMegabytes } from "../model/upload-rules";
import { DeleteUploadDialog } from "./DeleteUploadDialog";
import { EditUploadDialog } from "./EditUploadDialog";
import { QuotaBar } from "./QuotaBar";
import { UploadForm } from "./UploadForm";

type Dialog = { kind: "edit" | "delete"; upload: Upload } | null;

/**
 * Settings "내 업로드" (plan P9): the quota bar (`57MB / 200MB`), "mp3 올리기" (the upload form inline), and my mp3s
 * with 수정 (title, lyrics, cover) and 삭제 (confirm; the file and its queue items go).
 */
export function MyUploadsManager() {
  const { t } = useTranslation();
  const uploads = useMyUploads();
  const [uploading, setUploading] = useState(false);
  const [dialog, setDialog] = useState<Dialog>(null);
  const [status, setStatus] = useState<string | null>(null);

  return (
    <div className="flex flex-col gap-4">
      {uploads.data ? <QuotaBar usedBytes={uploads.data.usedBytes} limitBytes={uploads.data.limitBytes} /> : null}
      <p role="status" className="text-sm text-live empty:hidden">
        {status}
      </p>
      {uploading ? (
        <div className="rounded-lg border border-border bg-bg p-4">
          <UploadForm
            onUploaded={(created) => {
              setUploading(false);
              setStatus(t("upload.form.done", { title: created.title }));
            }}
            onCancel={() => setUploading(false)}
          />
        </div>
      ) : (
        <div>
          <button
            type="button"
            onClick={() => {
              setStatus(null);
              setUploading(true);
            }}
            className={`${buttonClass("primary")} min-h-10`}
          >
            {t("upload.open")}
          </button>
        </div>
      )}
      {uploads.isPending ? (
        <p className="text-sm text-text-muted">{t("upload.loading")}</p>
      ) : uploads.isError ? (
        <p role="alert" className="text-sm text-danger">
          {t("upload.loadFailed")}
        </p>
      ) : uploads.data.items.length === 0 ? (
        <p className="text-sm text-text-muted">{t("upload.empty")}</p>
      ) : (
        <ul aria-label={t("upload.listLabel")} className="flex flex-col divide-y divide-border rounded-lg border border-border">
          {uploads.data.items.map((upload) => (
            <li key={upload.id} className="flex flex-wrap items-center gap-2 px-3 py-2">
              <div className="flex min-w-0 flex-1 flex-col">
                <span className="break-words text-sm text-text">{upload.title}</span>
                <span className="flex flex-wrap items-center gap-2 text-xs tabular-nums text-text-muted">
                  {t("upload.meta", { duration: formatSongTime(upload.durationMs), size: formatMegabytes(upload.sizeBytes) })}
                  {upload.lyricsKind !== "NONE" ? (
                    <span className="rounded-sm border border-border px-1.5">{t(`upload.lyricsBadge.${upload.lyricsKind}`)}</span>
                  ) : null}
                  {upload.hasCover ? <span className="rounded-sm border border-border px-1.5">{t("upload.coverBadge")}</span> : null}
                </span>
              </div>
              <div className="flex gap-2">
                <button
                  type="button"
                  aria-label={t("upload.editLabel", { title: upload.title })}
                  onClick={() => setDialog({ kind: "edit", upload })}
                  className={`${buttonClass("secondary")} min-h-10 px-4`}
                >
                  {t("upload.edit")}
                </button>
                <button
                  type="button"
                  aria-label={t("upload.removeLabel", { title: upload.title })}
                  onClick={() => setDialog({ kind: "delete", upload })}
                  className={`${buttonClass("danger")} min-h-10 px-4`}
                >
                  {t("upload.remove")}
                </button>
              </div>
            </li>
          ))}
        </ul>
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
