import { features } from "@/shared/config/features";
import { playlistPanelState, presentedPlaylistState } from "@/entities/playback";
import { SaveToBagButton } from "@/features/library-save";
import { useViewer } from "@/entities/viewer";
import { useMutation } from "@tanstack/react-query";
import { type ReactNode, useEffect, useState } from "react";

import {
  PerformBadge,
  type PlaybackItem,
  playbackErrorKey,
  type PlaybackErrorKey,
  usePlaybackState,
} from "@/entities/playback";
import { useWorldState } from "@/entities/world";
import { UploadForm } from "@/features/my-uploads";
import { loadSoundCloudApi } from "@/features/playback-player";
import { QueueAddDialog } from "@/features/queue-add";
import { useQueueRights } from "@/features/queue-rights";
import { queueApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { SoundCloudCredit } from "@/shared/ui/soundcloud";
import { soundCloudLabels } from "@/shared/lib/soundcloud";
import { formatSongTime } from "@/shared/lib/playback";

type Change = { kind: "move"; itemId: string; index: number } | { kind: "remove"; itemId: string };

const EMPTY: readonly PlaybackItem[] = [];

/**
 * The 큐 tab inside a studio (plan P8 default): the upcoming songs with title, who added it, length and PERFORM; 위로 /
 * 아래로 / 삭제 per item only where the current queue policy permits (ruling R15; no drag and drop); "곡 추가 (SoundCloud 링크 · mp3)" at the bottom. The list is the `PlaybackState`
 * push (`entities/playback`); a change goes over HTTP and comes back to everyone as the next push.
 */
export function PlayQueue() {
  const { t } = useTranslation();
  const viewer = useViewer();
  // Explanations follow the audible occurrence through P→Q, Q→P and P→P.
  // The queue below remains authoritative even while that occurrence is in its delay tail.
  const playbackState = usePlaybackState(presentedPlaylistState);
  const playlistMode = features.studioPlaylist ? playlistPanelState(playbackState) : null;
  const upcoming = usePlaybackState((s) => s.state?.upcoming ?? EMPTY);
  const version = usePlaybackState((s) => s.state?.version ?? null);
  const studio = useWorldState((s) => s.studio);
  const canModify = useQueueRights();
  const [adding, setAdding] = useState(false);
  const [problem, setProblem] = useState<PlaybackErrorKey | null>(null);
  const change = useMutation({
    mutationFn: (c: Change) =>
      c.kind === "move" ? queueApi.move(studio!.studioId, c.itemId, c.index) : queueApi.remove(studio!.studioId, c.itemId),
    onMutate: () => setProblem(null),
    onError: (error) => setProblem(playbackErrorKey(error)),
  });
  // A refusal is about the queue as it was: the next state replaces it (review M2).
  useEffect(() => setProblem(null), [version]);
  const move = (itemId: string, index: number) => change.mutate({ kind: "move", itemId, index });
  const remove = (itemId: string) => change.mutate({ kind: "remove", itemId });
  if (studio === null) return null;

  const addControl = (
        <button
          type="button"
          onClick={() => setAdding(true)}
          className="min-h-10 w-full rounded-lg border border-dashed border-border px-3 text-sm text-text hover:border-primary hover:text-primary"
        >
          {t("playback.queue.add")}
        </button>
  );
  return (
    <div data-play-queue className="flex h-full min-h-0 flex-col">
      <div className="min-h-0 flex-1 overflow-y-auto p-2">
        {playlistMode === "B" ? <p className="m-2 border-l-2 border-primary bg-surface-raised p-2 text-sm text-text">{t("studioPlaylist.B")}</p> : null}
        {playlistMode === "A" || playlistMode === "C" ? <p className="p-2 text-sm text-text-muted">{t(`studioPlaylist.${playlistMode}`)}</p> : null}
        {upcoming.length === 0 ? (
          playlistMode === null ? <p className="p-2 text-sm text-text-muted">{t("playback.queue.empty")}</p> : null
        ) : (
          <ol aria-label={t("playback.queue.listLabel")} className="flex flex-col gap-0.5">
            {upcoming.map((item, index) => {
              const allowed = canModify.remove(item);
              const movable = canModify.move(item);
              return (
                <li key={item.itemId} className="flex items-center gap-1 rounded-lg px-2 py-1 hover:bg-surface-raised">
                  <div className="flex min-w-0 flex-1 flex-col">
                    <div className="flex min-w-0 items-center gap-2">
                      <span className="truncate text-sm text-text" title={item.title}>
                        {item.title}
                      </span>
                      {item.perform ? <PerformBadge /> : null}
                    </div>
                    <span className="truncate text-xs tabular-nums text-text-muted">
                      {t("playback.queue.meta", { name: item.addedBy.name, duration: formatSongTime(item.durationMs) })}
                    </span>
                  </div>
                  {item.source === "SOUNDCLOUD" ? <SoundCloudCredit url={item.sourceUrl ?? null} compact /> : null}
                  <SaveToBagButton item={item} currentUserId={viewer.data?.id} compact title={item.title} />
                  {movable && index > 0 ? (
                    <IconButton
                      label={t("playback.queue.moveUp", { title: item.title })}
                      disabled={change.isPending}
                      onClick={() => move(item.itemId, index - 1)}
                    >
                      <path d="M5 12l5-5 5 5" />
                    </IconButton>
                  ) : null}
                  {movable && index < upcoming.length - 1 ? (
                    <IconButton
                      label={t("playback.queue.moveDown", { title: item.title })}
                      disabled={change.isPending}
                      onClick={() => move(item.itemId, index + 1)}
                    >
                      <path d="M5 8l5 5 5-5" />
                    </IconButton>
                  ) : null}
                  {allowed ? (
                    <IconButton
                      label={t("playback.queue.remove", { title: item.title })}
                      disabled={change.isPending}
                      danger
                      onClick={() => remove(item.itemId)}
                    >
                      <path d="M6 6l8 8M14 6l-8 8" />
                    </IconButton>
                  ) : null}
                </li>
              );
            })}
          </ol>
        )}
        {playlistMode === "A" ? <div className="p-2">{addControl}</div> : null}
        {playlistMode === "A" && playbackState?.playlistNext?.length ? <section className="p-2"><h3 className="mb-2 text-xs text-text-muted">{t("studioPlaylist.nextHeading")}</h3><ol className="flex flex-col gap-2">{playbackState.playlistNext.slice(0, 3).map(item => {
          const labels = item.source === "SOUNDCLOUD" ? soundCloudLabels(item.title, item.addedBy.name) : { title: item.title, artist: item.addedBy.name || t("library.myUpload") };
          return <li key={item.itemId} className="text-sm text-text">{labels.title}<span className="block text-xs text-text-muted">{labels.artist}</span></li>;
        })}</ol></section> : null}
        {problem !== null ? (
          <p role="alert" className="p-2 text-xs text-danger">
            {t(problem)}
          </p>
        ) : null}
      </div>
      {playlistMode !== "A" ? <div className="border-t border-border p-2">{addControl}</div> : null}
      {adding ? (
        <QueueAddDialog
          studioId={studio.studioId}
          onClose={() => setAdding(false)}
          loadSoundCloudApi={loadSoundCloudApi}
          renderUploadForm={({ onUploaded, onCancel }) => <UploadForm onUploaded={onUploaded} onCancel={onCancel} />}
        />
      ) : null}
    </div>
  );
}

function IconButton({
  label,
  disabled,
  danger = false,
  onClick,
  children,
}: {
  label: string;
  disabled: boolean;
  danger?: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      disabled={disabled}
      onClick={onClick}
      className={`flex min-h-10 min-w-10 shrink-0 items-center justify-center rounded-lg text-text-muted disabled:opacity-60 ${
        danger ? "hover:text-danger" : "hover:text-text"
      }`}
    >
      <svg viewBox="0 0 20 20" aria-hidden="true" className="size-4 fill-none stroke-current" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
        {children}
      </svg>
    </button>
  );
}
