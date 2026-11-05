import { useMutation } from "@tanstack/react-query";
import { type FormEvent, type KeyboardEvent, type ReactNode, useId, useRef, useState } from "react";
import { Link } from "react-router";

import { usePerform } from "@/entities/perform";
import { playbackErrorKey, type PlaybackErrorKey } from "@/entities/playback";
import { type Upload, useMyUploads } from "@/entities/upload";
import { type AddToQueueRequest, queueApi } from "@/shared/api/playback";
import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { useTouchPrimary } from "@/shared/lib/media";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { formatSongTime } from "@/shared/lib/playback";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";

import { type LoadPreviewApi, useYouTubePreview } from "../model/youtube-preview";
import { youTubeVideoId } from "../model/youtube-url";
import type { LoadSoundCloudPreviewApi } from "../model/soundcloud-preview";
import { SoundCloudTab } from "./SoundCloudTab";

const TABS = ["youtube", "soundcloud", "uploads"] as const;
type Tab = (typeof TABS)[number];

/** Settings "내 업로드" (P9): the dialog's way there when no upload form is plugged in. */
export const MY_UPLOADS_PATH = `${routePaths.settings}#my-uploads`;

/**
 * "곡 추가 (YouTube 링크 · mp3)" (plan P8 default): two tabs. YouTube 링크 — paste a link, check the video in a visible
 * preview (which also measures its length for servers without a Data API key, ruling R10), 추가. 내 업로드 — pick one of
 * my mp3s (P2 library), or upload a new one right here (P9 form, via `renderUploadForm`). The perform checkbox stays hidden behind
 * `VITE_FEATURE_PERFORM` (ruling R12). Errors stay in the dialog; a successful add closes it (the queue updates through
 * the `PlaybackState` push).
 */
/** The "새 mp3 올리기" form (P9 `features/my-uploads`, plugged in by the widget: features don't import features). */
export type RenderUploadForm = (props: { onUploaded: () => void; onCancel: () => void }) => ReactNode;

export function QueueAddDialog({
  studioId,
  onClose,
  loadYouTubeApi,
  loadSoundCloudApi,
  renderUploadForm,
}: {
  studioId: string;
  onClose: () => void;
  loadYouTubeApi: LoadPreviewApi;
  loadSoundCloudApi?: LoadSoundCloudPreviewApi;
  /** Upload inside the dialog; without it "새 mp3 올리기" links to settings. */
  renderUploadForm?: RenderUploadForm;
}) {
  const { t } = useTranslation();
  const [tab, setTab] = useState<Tab>("youtube");
  const [problem, setProblem] = useState<PlaybackErrorKey | null>(null);
  const baseId = useId();
  const add = useMutation({
    mutationFn: (body: AddToQueueRequest) => queueApi.add(studioId, body),
    onMutate: () => setProblem(null),
    onSuccess: () => onClose(),
    onError: (error) => setProblem(playbackErrorKey(error)),
  });
  const tabId = (key: Tab) => `${baseId}-tab-${key}`;
  const panelId = (key: Tab) => `${baseId}-panel-${key}`;
  const tabRefs = useRef<Record<Tab, HTMLButtonElement | null>>({ youtube: null, soundcloud: null, uploads: null });
  const select = (key: Tab) => {
    setTab(key);
    setProblem(null);
  };
  /** WAI-ARIA tabs (review M7): ← / → move the selection and the focus, like the studio panel's tabs. */
  const onTabKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
    event.preventDefault();
    const next = TABS[(TABS.indexOf(tab) + (event.key === "ArrowRight" ? 1 : TABS.length - 1)) % TABS.length]!;
    select(next);
    tabRefs.current[next]?.focus();
  };

  return (
    <Modal title={t("playback.add.title")} onClose={onClose}>
      <div className="flex flex-col gap-4">
        <div role="tablist" aria-label={t("playback.add.tabs")} className="flex border-b border-border">
          {TABS.map((key) => (
            <button
              key={key}
              ref={(el) => {
                tabRefs.current[key] = el;
              }}
              id={tabId(key)}
              type="button"
              role="tab"
              aria-selected={tab === key}
              aria-controls={panelId(key)}
              tabIndex={tab === key ? 0 : -1}
              onClick={() => select(key)}
              onKeyDown={onTabKeyDown}
              className={`${key === "soundcloud" ? "min-h-12" : "min-h-10"} border-b-2 px-3 text-sm ${
                tab === key ? "border-primary font-semibold text-text" : "border-transparent text-text-muted hover:text-text"
              }`}
            >
              {t(key === "youtube" ? "playback.add.youtubeTab" : key === "soundcloud" ? "playback.soundcloud.label" : "playback.add.uploadsTab")}
            </button>
          ))}
        </div>
        <div id={panelId(tab)} role="tabpanel" aria-labelledby={tabId(tab)}>
          {tab === "youtube" ? (
            <YouTubeTab
              loadApi={loadYouTubeApi}
              pending={add.isPending}
              problem={problem}
              onAdd={(body) => add.mutate(body)}
              clearProblem={() => setProblem(null)}
            />
          ) : tab === "soundcloud" ? (
            loadSoundCloudApi ? <SoundCloudTab loadApi={loadSoundCloudApi} pending={add.isPending} problem={problem}
              onAdd={(body) => add.mutate(body)} clearProblem={() => setProblem(null)} /> : <p role="alert">{t("playback.soundcloud.previewFailed")}</p>
          ) : (
            <UploadsTab
              pending={add.isPending}
              problem={problem}
              onAdd={(body) => add.mutate(body)}
              renderUploadForm={renderUploadForm}
            />
          )}
        </div>
      </div>
    </Modal>
  );
}

type TabProps = { pending: boolean; problem: PlaybackErrorKey | null; onAdd: (body: AddToQueueRequest) => void };

function Problem({ problem }: { problem: PlaybackErrorKey | null }) {
  const { t } = useTranslation();
  return problem !== null ? (
    <p role="alert" className="text-sm text-danger">
      {t(problem)}
    </p>
  ) : null;
}

export function YouTubeTab({
  loadApi,
  pending,
  problem,
  onAdd,
  clearProblem,
}: TabProps & { loadApi: LoadPreviewApi; clearProblem: () => void }) {
  const { t } = useTranslation();
  const inputId = useId();
  const hintId = useId();
  const [url, setUrl] = useState("");
  const [stage, setStage] = useState<HTMLDivElement | null>(null);
  const videoId = youTubeVideoId(url);
  const preview = useYouTubePreview(videoId, stage, loadApi);
  const notYouTube = url.trim() !== "" && videoId === null;
  const shown: PlaybackErrorKey | null = notYouTube
    ? "playback.error.notYouTube"
    : preview.kind === "unplayable"
      ? "playback.error.unplayableVideo"
      : problem;
  const ready = preview.kind === "ready" && !pending;

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (!ready || preview.kind !== "ready") return;
    onAdd({
      source: "YOUTUBE",
      url: url.trim(),
      ...(preview.durationMs !== null ? { durationMs: preview.durationMs } : {}),
    });
  };

  return (
    <form onSubmit={submit} noValidate className="flex flex-col gap-3">
      <div className="flex flex-col gap-1">
        <label htmlFor={inputId} className="text-sm font-semibold text-text">
          {t("playback.add.urlLabel")}
        </label>
        <input
          id={inputId}
          type="url"
          inputMode="url"
          autoComplete="off"
          value={url}
          placeholder={t("playback.add.urlPlaceholder")}
          aria-describedby={hintId}
          aria-invalid={notYouTube}
          onChange={(event) => {
            setUrl(event.target.value);
            // A server answer was about the previous link (review M1).
            clearProblem();
          }}
          className="min-h-10 rounded-lg border border-border bg-bg px-3 text-sm text-text placeholder:text-text-muted focus:border-primary focus:outline-none"
        />
        <p id={hintId} className="text-xs text-text-muted">
          {t("playback.add.urlHint")}
        </p>
      </div>
      {videoId !== null ? (
        <div className="flex flex-col gap-1">
          <div
            ref={setStage}
            role="region"
            aria-label={t("playback.add.preview")}
            className="aspect-video min-h-video w-full overflow-hidden rounded-lg bg-bg"
          />
          <p className="text-xs text-text-muted" aria-live="polite">
            {preview.kind === "measuring"
              ? t("playback.add.measuring")
              : preview.kind === "ready" && preview.durationMs !== null
                ? t("playback.add.duration", { duration: formatSongTime(preview.durationMs) })
                : null}
          </p>
        </div>
      ) : null}
      <Problem problem={shown} />
      <button type="submit" disabled={!ready || shown === "playback.error.notYouTube"} className={buttonClass("primary")}>
        {t(pending ? "playback.add.pending" : "playback.add.submit")}
      </button>
    </form>
  );
}

function UploadsTab({ pending, problem, onAdd, renderUploadForm }: TabProps & { renderUploadForm?: RenderUploadForm }) {
  const { t } = useTranslation();
  const uploads = useMyUploads();
  const calibration = usePerform()?.calibration;
  const touchPrimary = useTouchPrimary();
  const [performId, setPerformId] = useState<string | null>(null);
  const [calibrating, setCalibrating] = useState(false);
  const [calibrationFailed, setCalibrationFailed] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploaded, setUploaded] = useState(false);
  const items = uploads.data?.items ?? [];

  if (uploading && renderUploadForm) {
    return (
      <>
        {renderUploadForm({
          onUploaded: () => {
            setUploading(false);
            setUploaded(true);
          },
          onCancel: () => setUploading(false),
        })}
      </>
    );
  }

  const addUpload = (upload: Upload) =>
    onAdd({
      source: "UPLOAD",
      uploadId: upload.id,
      ...(features.perform && !touchPrimary && performId === upload.id && upload.lyricsKind === "LRC" ? { perform: true } : {}),
    });

  return (
    <div className="flex flex-col gap-3">
      {uploads.isPending ? (
        <p className="text-sm text-text-muted">{t("playback.add.uploadsLoading")}</p>
      ) : uploads.isError ? (
        <p className="text-sm text-danger">{t("playback.add.uploadsFailed")}</p>
      ) : items.length === 0 ? (
        <p className="text-sm text-text-muted">
          {t(renderUploadForm ? "playback.add.uploadsEmptyHere" : "playback.add.uploadsEmpty")}
        </p>
      ) : (
        <ul aria-label={t("playback.add.uploadsLabel")} className="flex max-h-64 flex-col gap-1 overflow-y-auto">
          {items.map((upload) => (
            <li key={upload.id} className="flex flex-wrap items-center gap-3 rounded-lg px-2 hover:bg-surface">
              <div className="flex min-w-0 flex-1 flex-col py-1">
                <span className="truncate text-sm text-text">{upload.title}</span>
                <span className="text-xs tabular-nums text-text-muted">{formatSongTime(upload.durationMs)}</span>
              </div>
              {features.perform ? (
                <label
                  title={upload.lyricsKind !== "LRC" ? t("perform.add.needsLrc") : undefined}
                  className="flex min-h-10 items-center gap-2 text-sm text-text"
                >
                  <input
                    type="checkbox"
                    checked={performId === upload.id}
                    disabled={touchPrimary || upload.lyricsKind !== "LRC" || calibrating || pending}
                    aria-label={t("perform.add.label", { title: upload.title })}
                    onChange={() => {
                      if (touchPrimary) return;
                      setCalibrationFailed(false);
                      if (performId === upload.id) {
                        setPerformId(null);
                        return;
                      }
                      if (!calibration) return;
                      if (calibration.getLatency() !== null) {
                        setPerformId(upload.id);
                        return;
                      }
                      setCalibrating(true);
                      void calibration.open().then((saved) => {
                        if (saved && calibration.getLatency() !== null) setPerformId(upload.id);
                      }).catch(() => {
                        recordClientEvent("perform_calibration_open_failed");
                        setCalibrationFailed(true);
                      }).finally(() => setCalibrating(false));
                    }}
                    className="size-4 accent-primary"
                  />
                  {t("playback.add.perform")}
                  {touchPrimary ? <span className="text-sm text-text-muted">{t("perform.phoneOnly")}</span> : null}
                </label>
              ) : null}
              <button
                type="button"
                disabled={pending || calibrating}
                aria-label={t("playback.add.addUpload", { title: upload.title })}
                onClick={() => addUpload(upload)}
                className="min-h-10 shrink-0 rounded-lg border border-border bg-surface-raised px-4 text-sm text-text hover:border-primary disabled:opacity-60"
              >
                {t("playback.add.submit")}
              </button>
            </li>
          ))}
        </ul>
      )}
      <Problem problem={problem} />
      {calibrationFailed ? <p role="alert" className="text-sm text-danger">{t("perform.add.calibrationFailed")}</p> : null}
      <p role="status" className="text-sm text-live empty:hidden">
        {uploaded ? t("playback.add.newUploadDone") : null}
      </p>
      {renderUploadForm ? (
        <button
          type="button"
          onClick={() => {
            setUploaded(false);
            setUploading(true);
          }}
          className="min-h-10 self-start rounded-lg border border-dashed border-border px-3 text-sm text-text hover:border-primary hover:text-primary"
        >
          {t("playback.add.newUpload")}
        </button>
      ) : (
        <Link to={MY_UPLOADS_PATH} className="self-start text-sm text-primary underline-offset-4 hover:underline">
          {t("playback.add.newUpload")}
        </Link>
      )}
    </div>
  );
}
