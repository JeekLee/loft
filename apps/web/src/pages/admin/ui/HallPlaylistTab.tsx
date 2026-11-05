import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Link } from "react-router";

import { playbackErrorKey, type PlaybackErrorKey } from "@/entities/playback";
import { useMyUploads } from "@/entities/upload";
import { DelayField, formatDelaySeconds } from "@/features/playback-delay";
import { loadSoundCloudApi, loadYouTubeApi } from "@/features/playback-player";
import { SoundCloudTab, YouTubeTab } from "@/features/queue-add";
import { type AddToQueueRequest, hallPlaylistApi } from "@/shared/api/playback";
import { routePaths } from "@/shared/config/routes";
import { useTranslation } from "@/shared/lib/i18n";
import { formatSongTime } from "@/shared/lib/playback";
import { Modal } from "@/shared/ui/modal";

import { adminQueryKeys, hallPlaylistQuery } from "../api/admin.queries";
import { Flash, useFlash } from "./Flash";
import { RowButton, SongRow } from "./PlaybackRows";

type Change =
  | { kind: "add"; uploadId: string; title: string }
  | { kind: "remove"; itemId: string; title: string }
  | { kind: "move"; itemId: string; index: number; title: string };

/**
 * 1층 플레이리스트 (M5 P9, ruling R11): the hall's looping playlist — the song now playing, then the rest in order with
 * 위로 / 아래로 / 삭제; YouTube 링크 추가 or 내 업로드에서 추가; D.
 */
export function HallPlaylistTab() {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const state = useQuery(hallPlaylistQuery());
  const uploads = useMyUploads();
  const [flash, setFlash] = useFlash();
  const [addingSoundCloud, setAddingSoundCloud] = useState(false);
  const [addingYouTube, setAddingYouTube] = useState(false);
  const [youTubeProblem, setYouTubeProblem] = useState<PlaybackErrorKey | null>(null);
  const refresh = () => void queryClient.invalidateQueries({ queryKey: adminQueryKeys.hallPlaylist });
  const change = useMutation({
    mutationFn: (c: Change) =>
      c.kind === "add"
        ? hallPlaylistApi.add(c.uploadId).then(() => undefined)
        : c.kind === "remove"
          ? hallPlaylistApi.remove(c.itemId)
          : hallPlaylistApi.move(c.itemId, c.index),
    onMutate: () => setFlash(null),
    onSuccess: (_, c) => {
      if (c.kind === "add") setFlash({ tone: "done", text: t("admin.hall.added", { title: c.title }) });
      if (c.kind === "remove") setFlash({ tone: "done", text: t("admin.hall.removed", { title: c.title }) });
    },
    onError: (error) => setFlash({ tone: "error", text: t(playbackErrorKey(error)) }),
    onSettled: refresh,
  });

  const addYouTube = useMutation({
    mutationFn: (body: AddToQueueRequest) => hallPlaylistApi.addYouTube(body),
    onMutate: () => setYouTubeProblem(null),
    onSuccess: () => {
      setAddingYouTube(false);
      refresh();
    },
    onError: (error) => setYouTubeProblem(playbackErrorKey(error)),
  });

  const addSoundCloud = useMutation({
    mutationFn: (body: AddToQueueRequest) => hallPlaylistApi.addSoundCloud(body),
    onMutate: () => setYouTubeProblem(null),
    onSuccess: () => { setAddingSoundCloud(false); refresh(); },
    onError: (error) => setYouTubeProblem(playbackErrorKey(error)),
  });

  const add = (uploadId: string, title: string) => change.mutate({ kind: "add", uploadId, title });
  const remove = (itemId: string, title: string) => change.mutate({ kind: "remove", itemId, title });
  const move = (itemId: string, index: number, title: string) => change.mutate({ kind: "move", itemId, index, title });
  const delaySaved = (delayMs: number) => {
    setFlash({ tone: "done", text: t("admin.hall.delaySaved", { seconds: formatDelaySeconds(delayMs) }) });
    refresh();
  };

  const data = state.data;
  const now = data?.nowPlaying ?? null;
  const upcoming = data?.upcoming ?? [];
  const myUploads = uploads.data?.items ?? [];

  return (
    <div className="flex flex-col gap-4">
      <p className="text-sm text-text-muted">{t("admin.hall.lead")}</p>
      <Flash message={flash} />
      <button
        type="button"
        onClick={() => {
          setYouTubeProblem(null);
          setAddingYouTube(true);
        }}
        className="min-h-10 self-start rounded-lg border border-border px-3 text-sm text-text hover:border-primary"
      >
        {t("admin.hall.addYouTube")}
      </button>
      <button type="button" onClick={() => { setYouTubeProblem(null); setAddingSoundCloud(true); }}
        className="min-h-12 self-start rounded-lg border border-border px-3 text-sm text-text hover:border-primary">
        {t("admin.hall.addSoundCloud")}
      </button>
      {addingSoundCloud ? <Modal title={t("admin.hall.addSoundCloud")} onClose={() => setAddingSoundCloud(false)}>
        <SoundCloudTab loadApi={loadSoundCloudApi} pending={addSoundCloud.isPending} problem={youTubeProblem}
          onAdd={(body) => addSoundCloud.mutate(body)} clearProblem={() => setYouTubeProblem(null)} />
      </Modal> : null}
      {addingYouTube ? (
        <Modal title={t("admin.hall.addYouTube")} onClose={() => setAddingYouTube(false)}>
          <YouTubeTab
            loadApi={loadYouTubeApi}
            pending={addYouTube.isPending}
            problem={youTubeProblem}
            onAdd={(body) => addYouTube.mutate(body)}
            clearProblem={() => setYouTubeProblem(null)}
          />
        </Modal>
      ) : null}
      {data === undefined ? (
        state.isError ? (
          <p role="alert" className="text-sm text-danger">
            {t("admin.loadFailed")}
          </p>
        ) : (
          <p className="text-sm text-text-muted">{t("admin.loading")}</p>
        )
      ) : (
        <>
          {now === null && upcoming.length === 0 ? (
            <p className="rounded-lg border border-dashed border-border p-4 text-sm text-text">{t("admin.hall.empty")}</p>
          ) : (
            <section aria-label={t("admin.hall.listLabel")} className="flex flex-col gap-2">
              {now !== null ? (
                <div className="flex flex-col gap-1">
                  <h3 className="text-xs text-text-muted">{t("admin.hall.nowPlaying")}</h3>
                  <ul className="rounded-lg border border-border">
                    <SongRow item={now.item}>
                      <RowButton
                        label={t("admin.hall.remove", { title: now.item.title })}
                        text={t("admin.public.remove")}
                        danger
                        disabled={change.isPending}
                        onClick={() => remove(now.item.id, now.item.title)}
                      />
                    </SongRow>
                  </ul>
                </div>
              ) : null}
              {upcoming.length > 0 ? (
                <ol
                  aria-label={t("admin.public.queue")}
                  className="flex flex-col divide-y divide-border rounded-lg border border-border"
                >
                  {upcoming.map((item, index) => (
                    <SongRow key={item.id} item={item}>
                      {index > 0 ? (
                        <RowButton
                          label={t("admin.hall.moveUp", { title: item.title })}
                          text="↑"
                          disabled={change.isPending}
                          onClick={() => move(item.id, index - 1, item.title)}
                        />
                      ) : null}
                      {index < upcoming.length - 1 ? (
                        <RowButton
                          label={t("admin.hall.moveDown", { title: item.title })}
                          text="↓"
                          disabled={change.isPending}
                          onClick={() => move(item.id, index + 1, item.title)}
                        />
                      ) : null}
                      <RowButton
                        label={t("admin.hall.remove", { title: item.title })}
                        text={t("admin.public.remove")}
                        danger
                        disabled={change.isPending}
                        onClick={() => remove(item.id, item.title)}
                      />
                    </SongRow>
                  ))}
                </ol>
              ) : null}
            </section>
          )}
          <DelayField
            key={data.listenerDelayMs}
            valueMs={data.listenerDelayMs}
            save={(delayMs) => hallPlaylistApi.setDelay(delayMs)}
            showStatus={false}
              onSaved={delaySaved}
          />
        </>
      )}
      <section aria-labelledby="admin-hall-add" className="flex flex-col gap-2">
        <h3 id="admin-hall-add" className="text-sm font-semibold text-text">
          {t("admin.hall.add")}
        </h3>
        {uploads.isPending ? (
          <p className="text-sm text-text-muted">{t("upload.loading")}</p>
        ) : uploads.isError ? (
          <p role="alert" className="text-sm text-danger">
            {t("upload.loadFailed")}
          </p>
        ) : myUploads.length === 0 ? (
          <p className="text-sm text-text-muted">
            {t("admin.hall.noUploads")}{" "}
            <Link to={`${routePaths.settings}#my-uploads`} className="text-primary underline-offset-4 hover:underline">
              {t("settings.uploads.heading")}
            </Link>
          </p>
        ) : (
          <ul aria-label={t("upload.listLabel")} className="flex flex-col divide-y divide-border rounded-lg border border-border">
            {myUploads.map((upload) => (
              <li key={upload.id} className="flex items-center gap-2 px-3 py-2">
                <div className="flex min-w-0 flex-1 flex-col">
                  <span className="break-words text-sm text-text">{upload.title}</span>
                  <span className="text-xs tabular-nums text-text-muted">{formatSongTime(upload.durationMs)}</span>
                </div>
                <RowButton
                  label={t("admin.hall.addLabel", { title: upload.title })}
                  text={t("playback.add.submit")}
                  disabled={change.isPending}
                  onClick={() => add(upload.id, upload.title)}
                />
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
