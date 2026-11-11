import { useRef, useState } from "react";
import { features } from "@/shared/config/features";
import { DesignConfirm, studioDesigns, designThumbnail, designErrorMessage, type StudioDesignId } from "@/entities/studio";
import { adminStudioApi } from "@/shared/api/studio";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { playbackErrorKey } from "@/entities/playback";
import { DelayField, formatDelaySeconds } from "@/features/playback-delay";
import type { AdminStudio } from "@/shared/api/studio";
import { queueApi, type QueueItemDto, studioPlaybackApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";

import { adminQueryKeys, studioPlaybackQuery, studiosQuery } from "../api/admin.queries";
import { Flash, useFlash } from "./Flash";
import { ListState } from "./ListState";
import { RowButton, SongRow } from "./PlaybackRows";

/**
 * 공개 작업실 (M5 P9, playback on): for public studios 1 and 2, the song now playing and the queue; the admin may skip
 * or delete any song and set D, without being inside (rulings R15, R26).
 */
export function PublicStudiosTab() {
  const { t } = useTranslation();
  const query = useQuery(studiosQuery());
  const publicStudios = query.data?.filter((studio) => studio.kind === "PUBLIC");
  return (
    <ListState data={publicStudios} isError={query.isError} empty={t("admin.public.empty")}>
      {(studios) => (
        <ul className="flex flex-col gap-4">
          {studios.map((studio) => (
            <PublicStudioCard key={studio.id} studio={studio} />
          ))}
        </ul>
      )}
    </ListState>
  );
}

type Change = { kind: "skip" | "remove"; item: QueueItemDto };

function PublicStudioCard({ studio }: { studio: AdminStudio }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const state = useQuery(studioPlaybackQuery(studio.id));
  const [flash, setFlash] = useFlash();
  const refresh = () => void queryClient.invalidateQueries({ queryKey: adminQueryKeys.studioPlayback(studio.id) });
  const change = useMutation({
    mutationFn: ({ kind, item }: Change) =>
      kind === "skip" ? queueApi.skip(studio.id, item.id) : queueApi.remove(studio.id, item.id),
    onMutate: () => setFlash(null),
    onSuccess: (_, { kind, item }) =>
      setFlash({ tone: "done", text: t(kind === "skip" ? "admin.public.skipped" : "admin.public.removed", { title: item.title }) }),
    onError: (error) => setFlash({ tone: "error", text: t(playbackErrorKey(error)) }),
    onSettled: refresh,
  });
  const skip = (item: QueueItemDto) => change.mutate({ kind: "skip", item });
  const remove = (item: QueueItemDto) => change.mutate({ kind: "remove", item });
  const delaySaved = (delayMs: number) => {
    setFlash({ tone: "done", text: t("admin.public.delaySaved", { name: studio.name, seconds: formatDelaySeconds(delayMs) }) });
    refresh();
  };
  const now = state.data?.nowPlaying ?? null;
  const upcoming = state.data?.upcoming ?? [];

  return (
    <li>
      <section aria-label={studio.name} className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-4">
        <h3 className="font-semibold text-text">{studio.name}</h3>
        <Flash message={flash} />
        {features.studioDesigns ? <PublicStudioDesign studio={studio} /> : null}
        {state.data === undefined ? (
          state.isError ? (
            <p role="alert" className="text-sm text-danger">
              {t(playbackErrorKey(state.error))}
            </p>
          ) : (
            <p className="text-sm text-text-muted">{t("admin.loading")}</p>
          )
        ) : (
          <>
            <div className="flex flex-col gap-1">
              <h4 className="text-xs text-text-muted">{t("admin.public.nowPlaying")}</h4>
              {now === null ? (
                <p className="text-sm text-text-muted">{t("admin.public.nothing")}</p>
              ) : (
                <ul className="rounded-lg border border-border">
                  <SongRow item={now.item}>
                    <RowButton
                      label={t("admin.public.skipLabel", { title: now.item.title })}
                      text={t("admin.public.skip")}
                      disabled={change.isPending}
                      onClick={() => skip(now.item)}
                    />
                  </SongRow>
                </ul>
              )}
            </div>
            <div className="flex flex-col gap-1">
              <h4 className="text-xs text-text-muted">{t("admin.public.queue")}</h4>
              {upcoming.length === 0 ? (
                <p className="text-sm text-text-muted">{t("admin.public.queueEmpty")}</p>
              ) : (
                <ol
                  aria-label={t("admin.public.queue")}
                  className="flex flex-col divide-y divide-border rounded-lg border border-border"
                >
                  {upcoming.map((item) => (
                    <SongRow key={item.id} item={item}>
                      <RowButton
                        label={t("admin.public.removeLabel", { title: item.title })}
                        text={t("admin.public.remove")}
                        danger
                        disabled={change.isPending}
                        onClick={() => remove(item)}
                      />
                    </SongRow>
                  ))}
                </ol>
              )}
            </div>
            <DelayField
              key={state.data.listenerDelayMs}
              valueMs={state.data.listenerDelayMs}
              label={t("settings.studio.delay.label")}
              save={(delayMs) => studioPlaybackApi.setDelay(studio.id, delayMs)}
              showStatus={false}
              onSaved={delaySaved}
            />
          </>
        )}
      </section>
    </li>
  );
}

/** A native select keeps the public-studio tools compact and keyboard accessible. */
function PublicStudioDesign({ studio }: { studio: AdminStudio }) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const [selected, setSelected] = useState<StudioDesignId | null>(null);
  const inFlight = useRef(false);
  const change = useMutation({
    mutationFn: (design: StudioDesignId) => adminStudioApi.setDesign(studio.id, design),
    onSuccess: async () => { await client.invalidateQueries({ queryKey: adminQueryKeys.studios }); setSelected(null); },
    onSettled: () => { inFlight.current = false; },
  });
  const current = studioDesigns.find((entry) => entry.id === studio.design)?.id ?? "default";
  return <div className="flex min-w-0 items-center gap-3">
    <img className="h-16 w-20 object-contain" style={{ imageRendering: "pixelated" }} src={designThumbnail(current)} alt={t(`studio.design.name.${current}`)} />
    <label className="flex min-w-0 flex-col gap-1 text-sm">{t("studio.design.label")}
      <select className="min-h-12 min-w-0 rounded-lg border border-border bg-bg px-3 text-text focus-visible:outline-primary" value={current} disabled={change.isPending} onChange={(event) => {
        const design = studioDesigns.find((entry) => entry.id === event.target.value)?.id;
        if (design && design !== studio.design && !inFlight.current) { change.reset(); setSelected(design); }
      }}>
        {studioDesigns.map(({ id }) => <option key={id} value={id}>{t(`studio.design.name.${id}`)}</option>)}
      </select>
    </label>
    {selected ? <DesignConfirm design={selected} busy={change.isPending} error={change.error ? designErrorMessage(change.error) : undefined} onCancel={() => { setSelected(null); change.reset(); }} onConfirm={() => {
      if (inFlight.current) return;
      inFlight.current = true;
      change.mutate(selected);
    }} /> : null}
  </div>;
}
