import { useMutation, useQueryClient } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { playbackErrorKey, StudioPlaylistRows, useStudioPlaylist } from "@/entities/playback";
import { playlistApi, playlistQueryKey } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";

export function StudioPlaylistEditor({ studioId, onAdd, admin = false, heading }: { studioId: string; onAdd: () => void; admin?: boolean; heading?: string }) {
  const { t } = useTranslation();
  const client = useQueryClient();
  const query = useStudioPlaylist(studioId);
  const change = useMutation({
    mutationFn: (c: { id: string; index?: number }) => c.index === undefined ? playlistApi.remove(studioId, c.id) : playlistApi.move(studioId, c.id, c.index),
    onSettled: () => { void client.invalidateQueries({ queryKey: playlistQueryKey(studioId) }); void client.invalidateQueries({ queryKey: ["admin", "studio-playlists"] }); },
  });
  const data = query.data;
  if (!data) return <p role={query.isError ? "alert" : "status"}>{t(query.isError ? "studio.loadFailed" : "studio.loading")}</p>;
  const header = <div className="flex flex-wrap items-center gap-2">{heading ? <h2 className="text-lg font-semibold">{heading}</h2> : null}<span className="text-sm text-text-muted">{t("studioPlaylist.count", { count: data.items.length })}</span><button type="button" disabled={data.items.length >= 50} onClick={onAdd} className="ml-auto min-h-12 rounded-lg bg-primary px-3 text-sm font-semibold text-primary-on disabled:opacity-50">{t("studioPlaylist.add")}</button></div>;
  return <div className="flex min-w-0 flex-col gap-4" data-studio-playlist-editor>
    {admin ? header : null}
    <p className="text-sm leading-relaxed text-text-muted">{t(admin ? "studioPlaylist.adminLead" : "studioPlaylist.lead")}{!admin ? <><br />{t("studioPlaylist.queueLead")}</> : null}</p>
    {!admin ? header : null}
    {data.items.length ? <StudioPlaylistRows items={data.items} nowPlayingItemId={data.nowPlayingItemId} controls={(item, index) => <>
      <Control label={t("studioPlaylist.up", { title: item.title })} disabled={change.isPending || index === 0} onClick={() => change.mutate({ id: item.id, index: index - 1 })}><svg aria-hidden="true" viewBox="0 0 24 24" className="size-4 fill-none stroke-current"><path d="m6 14 6-6 6 6" /></svg></Control>
      <Control label={t("studioPlaylist.down", { title: item.title })} disabled={change.isPending || index === data.items.length - 1} onClick={() => change.mutate({ id: item.id, index: index + 1 })}><svg aria-hidden="true" viewBox="0 0 24 24" className="size-4 fill-none stroke-current"><path d="m6 10 6 6 6-6" /></svg></Control>
      <Control label={t("studioPlaylist.removeLabel", { title: item.title })} disabled={change.isPending} onClick={() => change.mutate({ id: item.id })}>{t("studioPlaylist.remove")}</Control>
    </>} /> : <p className="border border-dashed border-border p-4 text-sm text-text-muted">{t("library.empty")}</p>}
    {change.isError ? <p role="alert" className="text-sm text-danger">{t(playbackErrorKey(change.error))}</p> : null}
    {!admin ? <p className="border-l-2 border-warm bg-bg p-3 text-xs text-text-muted">{t("studioPlaylist.performNote")}</p> : null}
  </div>;
}
function Control({ label, disabled, onClick, children }: { label: string; disabled: boolean; onClick: () => void; children: ReactNode }) {
  return <button type="button" aria-label={label} disabled={disabled} onClick={onClick} className="flex min-h-12 min-w-12 items-center justify-center rounded-lg border border-border px-2 text-sm text-text-muted hover:border-primary disabled:opacity-40">{children}</button>;
}
export function StudioPlaylistPreview({ studioId }: { studioId: string }) {
  const { t } = useTranslation();
  const { data } = useStudioPlaylist(studioId);
  if (!data?.items.length) return null;
  return <section className="computer-section" data-studio-playlist-preview><h4 className="font-semibold">{t("studioPlaylist.title")} <span className="text-xs font-normal text-text-muted">{t("studioPlaylist.guestCount", { count: data.items.length })}</span></h4><StudioPlaylistRows items={data.items.slice(0, 4)} nowPlayingItemId={data.nowPlayingItemId} />{data.items.length > 4 ? <p className="text-sm text-text-muted">{t("studioPlaylist.more", { count: data.items.length - 4 })}</p> : null}</section>;
}
