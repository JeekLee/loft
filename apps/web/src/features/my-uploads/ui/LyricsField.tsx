import { type ChangeEvent, useId, useRef, useState } from "react";

import { useTranslation } from "@/shared/lib/i18n";

import type { LyricsDraftControl } from "../model/lyrics-draft";

export const fieldClass =
  "min-h-10 w-full rounded-lg border border-border bg-bg px-3 py-2 text-sm text-text placeholder:text-text-muted focus:border-primary focus:outline-none";

/**
 * Lyrics: paste them or load a .lrc / .txt file; the kind (텍스트 / LRC) is guessed from `[mm:ss]` lines and the user
 * can switch it (plan P9).
 */
export function LyricsField({ control, disabled }: { control: LyricsDraftControl; disabled: boolean }) {
  const { t } = useTranslation();
  const id = useId();
  const fileRef = useRef<HTMLInputElement>(null);
  const [readFailed, setReadFailed] = useState(false);
  const { draft } = control;

  const load = async (event: ChangeEvent<HTMLInputElement>) => {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;
    try {
      control.replaceText(await file.text());
      setReadFailed(false);
    } catch {
      setReadFailed(true);
    }
  };

  return (
    <div className="flex flex-col gap-2">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <label htmlFor={`${id}-text`} className="text-sm font-semibold text-text">
          {t("upload.form.lyrics")}
        </label>
        <button
          type="button"
          disabled={disabled}
          onClick={() => fileRef.current?.click()}
          className="min-h-10 rounded-lg px-2 text-sm text-primary underline-offset-4 hover:underline disabled:opacity-60"
        >
          {t("upload.form.lyricsFile")}
        </button>
        <input
          ref={fileRef}
          type="file"
          accept=".lrc,.txt,text/plain"
          hidden
          aria-label={t("upload.form.lyricsFile")}
          data-testid="lyrics-file"
          onChange={(event) => void load(event)}
        />
      </div>
      <textarea
        id={`${id}-text`}
        rows={5}
        value={draft.text}
        disabled={disabled}
        placeholder={t("upload.form.lyricsPlaceholder")}
        onChange={(event) => control.setText(event.target.value)}
        className={`${fieldClass} resize-y font-mono`}
      />
      {readFailed ? (
        <p role="alert" className="text-sm text-danger">
          {t("upload.form.lyricsFileFailed")}
        </p>
      ) : null}
      {draft.kind !== "NONE" ? (
        <fieldset className="flex flex-col gap-1">
          <legend className="text-sm text-text">{t("upload.form.lyricsKind")}</legend>
          <div className="flex flex-wrap gap-4">
            {(["TEXT", "LRC"] as const).map((kind) => (
              <label key={kind} className="flex min-h-10 items-center gap-2 text-sm text-text">
                <input
                  type="radio"
                  name={`${id}-kind`}
                  checked={draft.kind === kind}
                  disabled={disabled}
                  onChange={() => control.choose(kind)}
                  className="size-4 accent-primary"
                />
                {t(kind === "TEXT" ? "upload.form.kindText" : "upload.form.kindLrc")}
              </label>
            ))}
          </div>
          <p className="text-xs text-text-muted">{t("upload.form.kindDetected")}</p>
        </fieldset>
      ) : null}
    </div>
  );
}
