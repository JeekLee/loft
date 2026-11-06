import { type FormEvent, useId, useState } from "react";
import type { PlaybackErrorKey } from "@/entities/playback";
import type { AddToQueueRequest } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { formatSongTime } from "@/shared/lib/playback";
import { buttonClass } from "@/shared/ui/button";
import { type LoadSoundCloudPreviewApi, useSoundCloudPreview } from "../model/soundcloud-preview";
import { type ResolveSoundCloud, useResolvedSoundCloud } from "../model/soundcloud-resolve";
import { soundCloudUrl } from "../model/soundcloud-url";

export function SoundCloudTab({ resolve, loadApi, pending, problem, onAdd, clearProblem }: {
  resolve: ResolveSoundCloud; loadApi: LoadSoundCloudPreviewApi; pending: boolean; problem: PlaybackErrorKey | null;
  onAdd: (body: AddToQueueRequest) => void; clearProblem: () => void;
}) {
  const { t } = useTranslation();
  const inputId = useId(), hintId = useId(), errorId = useId();
  const [raw, setRaw] = useState("");
  const [element, setElement] = useState<HTMLDivElement | null>(null);
  const extracted = soundCloudUrl(raw);
  const resolution = useResolvedSoundCloud(extracted, resolve);
  const url = resolution.kind === "resolved" ? resolution.url : null;
  const measured = useSoundCloudPreview(url, element, loadApi);
  const preview = resolution.kind === "resolved" ? measured : resolution;
  const error = (raw.trim() && !extracted || preview.kind === "invalid") ? t("playback.soundcloud.invalid")
    : preview.kind === "snippet" ? t("playback.soundcloud.snippetRejected")
    : preview.kind === "badDuration" ? t("playback.error.badDuration")
    : preview.kind === "rateLimited" ? t("playback.error.tooMany")
    : preview.kind === "failed" ? t("playback.soundcloud.previewFailed") : problem ? t(problem) : null;
  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (url && preview.kind === "ready" && !pending) onAdd({ source: "SOUNDCLOUD", url, durationMs: preview.durationMs });
  };
  return <form onSubmit={submit} noValidate className="flex flex-col gap-3">
    <label htmlFor={inputId} className="text-sm font-semibold text-text">{t("playback.soundcloud.label")}</label>
    <input id={inputId} type="url" inputMode="url" autoComplete="off" value={raw}
      placeholder={t("playback.soundcloud.placeholder")} aria-invalid={Boolean(error)} aria-describedby={`${hintId} ${errorId}`}
      onPaste={(event) => {
        const pasted = event.clipboardData.getData("text");
        const pastedUrl = soundCloudUrl(pasted);
        if (!pastedUrl) return;
        // URL inputs remove line breaks before onChange; extract from the intact clipboard first.
        event.preventDefault();
        setRaw(pastedUrl);
        clearProblem();
      }}
      onChange={(event) => { setRaw(event.target.value); clearProblem(); }}
      className="min-h-12 rounded-lg border border-border bg-bg px-3 text-sm text-text focus:border-primary focus:outline-none" />
    <p id={hintId} className="text-xs text-text-muted">{t("playback.soundcloud.hint")}</p>
    <div ref={setElement} className="sr-only" aria-hidden="true" />
    {preview.kind === "measuring" ? <p role="status" className="text-xs text-text-muted">{t("playback.add.measuring")}</p> : null}
    {preview.kind === "ready" ? <div className="flex items-center gap-3">
      {preview.sound.artwork_url && /^https:\/\/i1\.sndcdn\.com\//u.test(preview.sound.artwork_url)
        ? <img src={preview.sound.artwork_url} alt="" className="size-16 rounded-lg object-cover" /> : null}
      <div className="min-w-0"><p className="break-words text-sm text-text">{preview.sound.title}</p>
        <p className="text-xs text-text-muted">{t("playback.add.duration", { duration: formatSongTime(preview.durationMs) })}</p></div>
    </div> : null}
    <p id={errorId} role={error ? "alert" : undefined} className="text-sm text-danger empty:hidden">{error}</p>
    <button type="submit" disabled={!url || preview.kind !== "ready" || pending} className={`${buttonClass("primary")} min-h-12`}>
      {t(pending ? "playback.add.pending" : "playback.add.submit")}
    </button>
  </form>;
}
