import { useMutation } from "@tanstack/react-query";
import { type FormEvent, useEffect, useId, useRef, useState } from "react";

import { type Upload } from "@/entities/upload";
import { type NewUpload, uploadsApi } from "@/shared/api/uploads";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

import { useUploadSettlement } from "../model/use-upload-settlement";
import { useLyricsDraft } from "../model/lyrics-draft";
import {
  checkCoverFile,
  checkLyrics,
  checkMp3File,
  checkTitle,
  COVER_TYPES,
  formatMegabytes,
  type UploadErrorKey,
  uploadErrorKey,
} from "../model/upload-rules";
import { fieldClass, LyricsField } from "./LyricsField";

type UploadFormProps = {
  /** After a successful upload (the library query is already invalidated). */
  onUploaded: (upload: Upload) => void;
  onCancel: () => void;
};

/**
 * "mp3 올리기" (plan P9): the mp3 (checked here first: `.mp3` / `audio/mpeg`, ≤ 20 MiB), a title (else the ID3 title or
 * the file name), lyrics (paste or .lrc / .txt, kind guessed) and a cover (jpg / png / webp ≤ 2 MB). Shows the upload
 * progress; 취소 aborts it. Used by settings "내 업로드" and the 곡 추가 dialog's "내 업로드" tab.
 */
export function UploadForm({ onUploaded, onCancel }: UploadFormProps) {
  const { t } = useTranslation();
  const settle = useUploadSettlement();
  const id = useId();
  const lyrics = useLyricsDraft();
  const [file, setFile] = useState<File | null>(null);
  const [cover, setCover] = useState<File | null>(null);
  const [title, setTitle] = useState("");
  const [problem, setProblem] = useState<UploadErrorKey | "upload.form.chooseFile" | null>(null);
  const [progress, setProgress] = useState(0);
  const abortRef = useRef<AbortController | null>(null);
  // Leaving the form (dialog closed, page left) stops an upload in flight.
  useEffect(() => () => abortRef.current?.abort(), []);

  const upload = useMutation({
    mutationFn: (body: NewUpload) => {
      const controller = new AbortController();
      abortRef.current = controller;
      setProgress(0);
      return uploadsApi.create(body, { signal: controller.signal, onProgress: setProgress });
    },
    onError: (error) => {
      if (error instanceof DOMException && error.name === "AbortError") return;
      setProblem(uploadErrorKey(error));
    },
    // Also after an abort or a failure: the server may have stored the file before 취소 (review M1).
    onSettled: async (created) => {
      abortRef.current = null;
      // Finish the automatic-item refresh before a caller starts a folder attachment.
      await settle();
      if (created) onUploaded(created);
    },
  });
  const pending = upload.isPending;

  const pickFile = (next: File | null) => {
    setFile(next);
    setProblem(next === null ? null : checkMp3File(next));
  };
  const pickCover = (next: File | null) => {
    setCover(next);
    setProblem(next === null ? null : checkCoverFile(next));
  };

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (pending) return;
    if (file === null) {
      setProblem("upload.form.chooseFile");
      return;
    }
    const { text, kind } = lyrics.draft;
    const invalid =
      checkMp3File(file) ??
      checkTitle(title) ??
      (kind !== "NONE" ? checkLyrics(text, kind) : null) ??
      (cover !== null ? checkCoverFile(cover) : null);
    setProblem(invalid);
    if (invalid !== null) return;
    upload.mutate({
      file,
      ...(title.trim() !== "" ? { title: title.trim() } : {}),
      ...(kind !== "NONE" ? { lyrics: text, lyricsKind: kind } : {}),
      ...(cover !== null ? { cover } : {}),
    });
  };

  const cancel = () => {
    abortRef.current?.abort();
    onCancel();
  };

  const percent = Math.round(progress * 100);

  return (
    <form onSubmit={submit} noValidate aria-label={t("upload.form.title")} className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <label htmlFor={`${id}-file`} className="text-sm font-semibold text-text">
          {t("upload.form.file")}
        </label>
        <input
          id={`${id}-file`}
          type="file"
          accept=".mp3,audio/mpeg"
          disabled={pending}
          aria-describedby={`${id}-file-hint`}
          onChange={(event) => pickFile(event.target.files?.[0] ?? null)}
          className="min-h-10 text-sm text-text file:mr-3 file:min-h-10 file:rounded-lg file:border file:border-border file:bg-surface-raised file:px-4 file:text-sm file:text-text"
        />
        <p id={`${id}-file-hint`} className="text-xs text-text-muted">
          {file !== null
            ? t("upload.form.chosen", { name: file.name, size: formatMegabytes(file.size) })
            : t("upload.form.fileHint")}
        </p>
      </div>
      <div className="flex flex-col gap-1">
        <label htmlFor={`${id}-title`} className="text-sm font-semibold text-text">
          {t("upload.form.songTitle")}
        </label>
        <input
          id={`${id}-title`}
          value={title}
          disabled={pending}
          autoComplete="off"
          placeholder={t("upload.form.songTitlePlaceholder")}
          onChange={(event) => setTitle(event.target.value)}
          className={fieldClass}
        />
      </div>
      <LyricsField control={lyrics} disabled={pending} />
      <div className="flex flex-col gap-1">
        <label htmlFor={`${id}-cover`} className="text-sm font-semibold text-text">
          {t("upload.form.cover")}
        </label>
        <input
          id={`${id}-cover`}
          type="file"
          accept={COVER_TYPES.join(",")}
          disabled={pending}
          aria-describedby={`${id}-cover-hint`}
          onChange={(event) => pickCover(event.target.files?.[0] ?? null)}
          className="min-h-10 text-sm text-text file:mr-3 file:min-h-10 file:rounded-lg file:border file:border-border file:bg-surface-raised file:px-4 file:text-sm file:text-text"
        />
        <p id={`${id}-cover-hint`} className="text-xs text-text-muted">
          {t("upload.form.coverHint")}
        </p>
      </div>
      {pending ? (
        <div className="flex flex-col gap-1">
          <progress
            aria-label={t("upload.form.progress")}
            value={percent}
            max={100}
            className="song-progress h-2 w-full"
          />
          <p className="text-xs tabular-nums text-text-muted" aria-live="polite">
            {t("upload.form.uploading", { percent })}
          </p>
        </div>
      ) : null}
      {problem !== null ? (
        <p role="alert" className="text-sm text-danger">
          {t(problem)}
        </p>
      ) : null}
      <div className="flex flex-wrap justify-end gap-2">
        <button type="button" onClick={cancel} className={`${buttonClass("secondary")} min-h-10`}>
          {t("upload.form.cancel")}
        </button>
        <button type="submit" disabled={pending} className={`${buttonClass("primary")} min-h-10`}>
          {pending ? t("upload.form.uploading", { percent }) : t("upload.form.submit")}
        </button>
      </div>
    </form>
  );
}
