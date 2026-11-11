import { usePhoneLayout } from "@/shared/lib/media";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { StudioPlaylistEditor } from "@/features/studio-playlist";
import { PlaylistAddDialog } from "@/features/queue-add";
import { loadSoundCloudApi } from "@/features/playback-player";
import { studioPlaylistSummaryApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";

const MODE = "admin";
const SUMMARY_KEY = ["admin", "studio-playlists"] as const;
export function StudioPlaylistsTab() {
  const { t } = useTranslation();
  const phone = usePhoneLayout() !== "desktop";
  const client = useQueryClient();
  const query = useQuery({ queryKey: SUMMARY_KEY, queryFn: ({ signal }) => studioPlaylistSummaryApi(signal) });
  const [selected, setSelected] = useState<string | null>(null);
  const [adding, setAdding] = useState(false);
  const studio = query.data?.find(item => item.studioId === selected);
  return <div className={`flex gap-4 ${phone ? "flex-col" : "flex-row"}`}>
    <div className={`${studio && phone ? "hidden" : "flex"} min-w-0 flex-col gap-2 ${phone ? "" : "w-studioPlaylistList shrink-0"}`}>
      {query.isError ? <p role="alert">{t("admin.loadFailed")}</p> : !query.data ? <p role="status">{t("admin.loading")}</p> : !query.data.length ? <p>{t("admin.public.empty")}</p> : query.data.map(item => <button key={item.studioId} type="button" aria-pressed={selected === item.studioId} onClick={() => setSelected(item.studioId)} className={`min-h-12 border border-border p-3 text-left hover:border-primary ${selected === item.studioId ? "bg-surface-raised border-primary" : ""}`}><span className="block text-sm text-text">{item.name}</span><span className={`text-xs ${item.count ? "text-text-muted" : "text-warm"}`}>{t(item.count ? "studioPlaylist.summaryCount" : "studioPlaylist.emptyCount", { count: item.count })}</span></button>)}
    </div>
    {studio ? <section className="flex min-w-0 flex-1 flex-col gap-4">{phone ? <button type="button" className="min-h-12 text-left text-sm text-primary" onClick={() => setSelected(null)}>{t("studioPlaylist.back")}</button> : null}<h2 className="text-lg font-semibold">{studio.name}</h2><StudioPlaylistEditor key={studio.studioId} studioId={studio.studioId} admin onAdd={() => setAdding(true)} /></section> : null}
    {adding && studio ? <PlaylistAddDialog studioId={studio.studioId} mode={MODE} loadSoundCloudApi={loadSoundCloudApi} onClose={() => { setAdding(false); void client.invalidateQueries({ queryKey: SUMMARY_KEY }); }} /> : null}
  </div>;
}
