import { useMutation } from "@tanstack/react-query";
import { useCallback, type KeyboardEvent, type ReactNode, useId, useRef, useState } from "react";

import { playbackErrorKey, type PlaybackErrorKey } from "@/entities/playback";
import { type AddToQueueRequest, queueApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { Modal } from "@/shared/ui/modal";

import "./queue-add.css";

import type { LoadSoundCloudPreviewApi } from "../model/soundcloud-preview";
import { BagMultiSelect } from "./BagMultiSelect";
import { tokens } from "@/shared/ui/tokens";
import { SoundCloudTab } from "./SoundCloudTab";

const BAG_TABS = ["uploads", "soundcloud"] as const;
type Tab = (typeof BAG_TABS)[number];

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
  const [tab, setTab] = useState<Tab>("uploads");
  const [problem, setProblem] = useState<PlaybackErrorKey | null>(null);
  const tabs = BAG_TABS;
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
    <Modal height={tab === "uploads" ? tokens.layout.window.height : undefined} hideCloseButton={tab === "uploads" && uploading && !!renderUploadForm} title={t("playback.add.title")} onClose={onClose} closeInHeader maxWidth={tokens.layout.window.height}>
      <div data-queue-bag-dialog={true} data-multi-add-dialog={true} className="flex min-h-0 flex-col gap-4">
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
              {t(key === "soundcloud" ? "playback.add.linkTab" : "playback.add.bagTab")}
            </button>
          ))}
        </div>
        {<div hidden={tab !== "uploads"} id={panelId("uploads")} role="tabpanel" aria-labelledby={tabId("uploads")}>{<BagMultiSelect target="QUEUE" onClose={onClose} uploading={uploading} onUploadingChange={setUploading} studioId={studioId} renderUploadForm={renderUploadForm} />}</div>}
        <div hidden={tab !== "soundcloud"} id={panelId("soundcloud")} role="tabpanel" aria-labelledby={tabId("soundcloud")}>
          {tab === "soundcloud" ? (
            loadSoundCloudApi ? <SoundCloudTab resolve={resolveSoundCloud} loadApi={loadSoundCloudApi} pending={add.isPending} problem={problem}
              onAdd={(body) => add.mutate(body)} clearProblem={() => setProblem(null)} /> : <p role="alert">{t("playback.soundcloud.previewFailed")}</p>
          ) : null}
        </div>
      </div>
    </Modal>
  );
}
