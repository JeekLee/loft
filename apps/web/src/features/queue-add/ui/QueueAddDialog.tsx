import { useMutation } from "@tanstack/react-query";
import { useCallback, type KeyboardEvent, type ReactNode, useId, useRef, useState } from "react";
import { Link } from "react-router";

import { playbackErrorKey, type PlaybackErrorKey } from "@/entities/playback";
import { type Upload, useMyUploads } from "@/entities/upload";
import { type AddToQueueRequest, queueApi } from "@/shared/api/playback";
import { features } from "@/shared/config/features";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { formatSongTime } from "@/shared/lib/playback";
import { Modal } from "@/shared/ui/modal";

import "./queue-add.css";

import type { LoadSoundCloudPreviewApi } from "../model/soundcloud-preview";
import { BagMultiSelect } from "./BagMultiSelect";
import { BagTab } from "./BagTab";
import { UploadPerform, useUploadPerform } from "./UploadPerform";
import { tokens } from "@/shared/ui/tokens";
import { SoundCloudTab } from "./SoundCloudTab";

const TABS = ["soundcloud", "uploads"] as const;
const BAG_TABS = ["uploads", "soundcloud"] as const;
type Tab = (typeof TABS)[number];

/** Settings "내 업로드" (P9): the dialog's way there when no upload form is plugged in. */
export const MY_UPLOADS_PATH = `${routePaths.settings}#my-uploads`;

/** The "새 mp3 올리기" form (P9 `features/my-uploads`, plugged in by the widget: features don't import features). */
export type RenderUploadForm = (props: { onUploaded: () => void; onCancel: () => void }) => ReactNode;

export function QueueAddDialog({
  studioId,
  onClose,
  loadSoundCloudApi,
  renderUploadForm,
}: {
  studioId: string;
  onClose: () => void;
  loadSoundCloudApi?: LoadSoundCloudPreviewApi;
  /** Upload inside the dialog; without it "새 mp3 올리기" links to settings. */
  renderUploadForm?: RenderUploadForm;
}) {
  const { t } = useTranslation();
  const resolveSoundCloud = useCallback((input: string, signal?: AbortSignal) => queueApi.resolveSoundCloud(studioId, input, signal), [studioId]);
  const [uploading, setUploading] = useState(false);
  const [tab, setTab] = useState<Tab>(features.bagLibrary ? "uploads" : "soundcloud");
  const [problem, setProblem] = useState<PlaybackErrorKey | null>(null);
  const tabs = features.bagLibrary ? BAG_TABS : TABS;
  const baseId = useId();
  const add = useMutation({
    mutationFn: (body: AddToQueueRequest) => queueApi.add(studioId, body),
    onMutate: () => setProblem(null),
    onSuccess: () => onClose(),
    onError: (error) => setProblem(playbackErrorKey(error)),
  });
  const tabId = (key: Tab) => `${baseId}-tab-${key}`;
  const panelId = (key: Tab) => `${baseId}-panel-${key}`;
  const tabRefs = useRef<Record<Tab, HTMLButtonElement | null>>({ soundcloud: null, uploads: null });
  const select = (key: Tab) => {
    if (!features.bagLibrary) setUploading(false);
    setTab(key);
    setProblem(null);
  };
  /** WAI-ARIA tabs (review M7): ← / → move the selection and the focus, like the studio panel's tabs. */
  const onTabKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
    event.preventDefault();
    const next = tabs[(tabs.indexOf(tab) + (event.key === "ArrowRight" ? 1 : tabs.length - 1)) % tabs.length]!;
    select(next);
    tabRefs.current[next]?.focus();
  };

  return (
    <Modal height={features.studioPlaylist && features.bagLibrary && tab === "uploads" ? tokens.layout.window.height : undefined} hideCloseButton={tab === "uploads" && uploading && !!renderUploadForm} title={t("playback.add.title")} onClose={onClose} closeInHeader={features.bagLibrary} maxWidth={features.bagLibrary ? tokens.layout.window.height : undefined}>
      <div data-queue-bag-dialog={features.bagLibrary || undefined} data-multi-add-dialog={features.studioPlaylist && features.bagLibrary || undefined} className={features.studioPlaylist && features.bagLibrary ? "flex min-h-0 flex-col gap-4" : "flex flex-col gap-4"}>
        <div role="tablist" aria-label={t("playback.add.tabs")} className="flex border-b border-border">
          {tabs.map((key) => (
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
              className={`min-h-12 border-b-2 px-3 text-sm ${
                tab === key ? "border-primary font-semibold text-text" : "border-transparent text-text-muted hover:text-text"
              }`}
            >
              {t(features.bagLibrary ? key === "soundcloud" ? "playback.add.linkTab" : "playback.add.bagTab" : key === "soundcloud" ? "playback.soundcloud.label" : "playback.add.uploadsTab")}
            </button>
          ))}
        </div>
        {features.bagLibrary ? <div hidden={tab !== "uploads"} id={panelId("uploads")} role="tabpanel" aria-labelledby={tabId("uploads")}>{features.studioPlaylist ? <BagMultiSelect target="QUEUE" onClose={onClose} uploading={uploading} onUploadingChange={setUploading} studioId={studioId} renderUploadForm={renderUploadForm} /> : <BagTab uploading={uploading} onUploadingChange={setUploading} studioId={studioId} renderUploadForm={renderUploadForm} />}</div> : null}
        <div hidden={features.bagLibrary && tab !== "soundcloud"} id={panelId(features.bagLibrary ? "soundcloud" : tab)} role="tabpanel" aria-labelledby={tabId(features.bagLibrary ? "soundcloud" : tab)}>
          {tab === "soundcloud" ? (
            loadSoundCloudApi ? <SoundCloudTab resolve={resolveSoundCloud} loadApi={loadSoundCloudApi} pending={add.isPending} problem={problem}
              onAdd={(body) => add.mutate(body)} clearProblem={() => setProblem(null)} /> : <p role="alert">{t("playback.soundcloud.previewFailed")}</p>
          ) : !features.bagLibrary ? (
            <UploadsTab
              uploading={uploading}
              onUploadingChange={setUploading}
              pending={add.isPending}
              problem={problem}
              onAdd={(body) => add.mutate(body)}
              renderUploadForm={renderUploadForm}
            />
          ) : null}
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

function UploadsTab({ pending, problem, onAdd, renderUploadForm, uploading, onUploadingChange: setUploading }: TabProps & { renderUploadForm?: RenderUploadForm; uploading: boolean; onUploadingChange: (uploading: boolean) => void }) {
  const { t } = useTranslation();
  const uploads = useMyUploads();
  const perform = useUploadPerform();
  const { performId, performUnavailable, calibrating, calibrationFailed } = perform;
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
      ...(features.perform && !performUnavailable && performId === upload.id ? { perform: true } : {}),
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
            <li data-upload-row key={upload.id} className="flex flex-wrap items-center gap-3 rounded-lg px-2 hover:bg-surface">
              <div data-upload-title className="flex min-w-0 flex-1 flex-col py-1">
                <span className="truncate text-sm text-text">{upload.title}</span>
                <span className="text-xs tabular-nums text-text-muted">{formatSongTime(upload.durationMs)}</span>
              </div>
              <UploadPerform upload={upload} pending={pending} state={perform} />
              <button
                data-upload-add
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
