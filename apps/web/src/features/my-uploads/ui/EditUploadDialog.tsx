import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { type FormEvent, useEffect, useId, useState } from "react";

import { myUploadsQueryKey, type Upload } from "@/entities/upload";
import { type UploadPatch, uploadsApi } from "@/shared/api/uploads";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

import { type LyricsDraft, lyricsDraftOf, useLyricsDraft } from "../model/lyrics-draft";
import { checkCoverFile, checkLyrics, checkTitle, COVER_TYPES, type UploadErrorKey, uploadErrorKey } from "../model/upload-rules";
import { fieldClass, LyricsField } from "./LyricsField";

/** Fix a title, the lyrics (and their kind) or the cover of one of my uploads (plan P9). */
export function EditUploadDialog({ upload, onClose, onSaved }: { upload: Upload; onClose: () => void; onSaved: () => void }) {
  const { t } = useTranslation();
  const hasLyrics = upload.lyricsKind !== "NONE";
  // Not closable mid-save, like the delete dialog (review M3): the result must land in an open dialog.
  const [saving, setSaving] = useState(false);
  const close = () => {
    if (!saving) onClose();
  };
  const current = useQuery({
    queryKey: [...myUploadsQueryKey, upload.id, "lyrics"],
    queryFn: ({ signal }) => uploadsApi.lyrics(upload.id, { signal }),
    enabled: hasLyrics,
    gcTime: 0,
  });
  const initial: LyricsDraft | null = !hasLyrics
    ? lyricsDraftOf("")
    : current.data
      ? lyricsDraftOf(current.data.lyrics ?? "", current.data.lyricsKind)
      : null;

  return (
    <Modal title={t("upload.editor.title", { title: upload.title })} onClose={close}>
      {initial === null ? (
        current.isError ? (
          <p role="alert" className="text-sm text-danger">
            {t(uploadErrorKey(current.error))}
          </p>
        ) : (
          <p className="text-sm text-text-muted">{t("upload.editor.loadingLyrics")}</p>
        )
      ) : (
        <EditForm upload={upload} initial={initial} onClose={close} onSaved={onSaved} onPendingChange={setSaving} />
      )}
    </Modal>
  );
}

function EditForm({
  upload,
  initial,
  onClose,
  onSaved,
  onPendingChange,
}: {
  upload: Upload;
  initial: LyricsDraft;
  onClose: () => void;
  onSaved: () => void;
  onPendingChange: (pending: boolean) => void;
}) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const id = useId();
  const lyrics = useLyricsDraft(initial);
  const [title, setTitle] = useState(upload.title);
  const [cover, setCover] = useState<File | null>(null);
  const [problem, setProblem] = useState<UploadErrorKey | null>(null);

  const save = useMutation({
    mutationFn: async ({ patch, newCover }: { patch: UploadPatch; newCover: File | null }) => {
      if (Object.keys(patch).length > 0) await uploadsApi.update(upload.id, patch);
      if (newCover !== null) await uploadsApi.replaceCover(upload.id, newCover);
    },
    onSuccess: () => onSaved(),
    onError: (error) => setProblem(uploadErrorKey(error)),
    // A partly applied save (title saved, cover refused) must still show in the list.
    onSettled: () => void queryClient.invalidateQueries({ queryKey: myUploadsQueryKey }),
  });

  useEffect(() => onPendingChange(save.isPending), [onPendingChange, save.isPending]);

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (save.isPending) return;
    const { text, kind } = lyrics.draft;
    const trimmed = title.trim();
    const invalid =
      (trimmed === "" ? "upload.error.title" : checkTitle(trimmed)) ??
      (kind !== "NONE" ? checkLyrics(text, kind) : null) ??
      (cover !== null ? checkCoverFile(cover) : null);
    setProblem(invalid);
    if (invalid !== null) return;
    const patch: UploadPatch = {};
    if (trimmed !== upload.title) patch.title = trimmed;
    if (text !== initial.text || kind !== initial.kind) {
      patch.lyrics = kind === "NONE" ? "" : text;
      patch.lyricsKind = kind;
    }
    save.mutate({ patch, newCover: cover });
  };

  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <label htmlFor={`${id}-title`} className="text-sm font-semibold text-text">
          {t("upload.form.songTitle")}
        </label>
        <input
          id={`${id}-title`}
          value={title}
          disabled={save.isPending}
          autoComplete="off"
          onChange={(event) => setTitle(event.target.value)}
          className={fieldClass}
        />
      </div>
      <LyricsField control={lyrics} disabled={save.isPending} />
      <div className="flex flex-col gap-2">
        <label htmlFor={`${id}-cover`} className="text-sm font-semibold text-text">
          {t("upload.form.coverReplace")}
        </label>
        {upload.coverUrl !== null ? (
          <img src={upload.coverUrl} alt={t("upload.form.coverCurrent")} className="size-16 rounded-lg object-cover" />
        ) : null}
        <input
          id={`${id}-cover`}
          type="file"
          accept={COVER_TYPES.join(",")}
          disabled={save.isPending}
          aria-describedby={`${id}-cover-hint`}
          onChange={(event) => {
            const next = event.target.files?.[0] ?? null;
            setCover(next);
            setProblem(next === null ? null : checkCoverFile(next));
          }}
          className="min-h-10 text-sm text-text file:mr-3 file:min-h-10 file:rounded-lg file:border file:border-border file:bg-surface-raised file:px-4 file:text-sm file:text-text"
        />
        <p id={`${id}-cover-hint`} className="text-xs text-text-muted">
          {t("upload.form.coverHint")}
        </p>
      </div>
      {problem !== null ? (
        <p role="alert" className="text-sm text-danger">
          {t(problem)}
        </p>
      ) : null}
      <div className="flex flex-wrap justify-end gap-2">
        <button type="button" disabled={save.isPending} onClick={onClose} className={`${buttonClass("secondary")} min-h-10`}>
          {t("upload.editor.close")}
        </button>
        <button type="submit" disabled={save.isPending} className={`${buttonClass("primary")} min-h-10`}>
          {save.isPending ? t("upload.editor.saving") : t("upload.editor.save")}
        </button>
      </div>
    </form>
  );
}
