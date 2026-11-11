import { usePhoneLayout } from "@/shared/lib/media";
import type { ReactNode } from "react";
import type { StudioPlaylist } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { formatSongTime } from "@/shared/lib/playback";
import { soundCloudLabels, soundCloudTrackUrl } from "@/shared/lib/soundcloud";
import { SoundCloudCredit } from "@/shared/ui/soundcloud";

export function StudioPlaylistRows({ items, nowPlayingItemId, controls }: { items: StudioPlaylist["items"]; nowPlayingItemId: string | null; controls?: (item: StudioPlaylist["items"][number], index: number) => ReactNode }) {
  const { t } = useTranslation();
  const phone = usePhoneLayout() !== "desktop";
  return <ol className="flex flex-col border-t border-border">{items.map((item, index) => {
    const labels = item.source === "SOUNDCLOUD" ? soundCloudLabels(item.title, item.addedBy.name) : { title: item.title, artist: item.addedBy.name };
    return <li key={item.id} className={`flex flex-wrap items-center gap-2 border-b border-border py-2 ${item.id === nowPlayingItemId ? "bg-surface-raised" : ""}`}>
      <span className="w-6 shrink-0 text-center text-xs text-text-muted">{index + 1}</span>
      {item.thumbnailUrl ? <img src={item.thumbnailUrl} alt="" className="size-10 shrink-0 object-cover" /> : <svg aria-hidden="true" viewBox="0 0 40 40" className="size-10 shrink-0 fill-surface-raised stroke-text-muted"><circle cx="20" cy="20" r="17" /><circle cx="20" cy="20" r="5" /></svg>}
      <div className="min-w-0 flex-1"><p className="text-sm text-text">{labels.title} {item.id === nowPlayingItemId ? <span className="rounded bg-live px-2 py-0.5 text-xs text-bg">{t("studioPlaylist.playing")}</span> : null}</p><div className="flex flex-wrap items-center gap-1 text-xs text-text-muted"><span>{labels.artist}</span>{item.source === "SOUNDCLOUD" ? <SoundCloudCredit className={phone ? "" : "min-h-6"} url={soundCloudTrackUrl(item.sourceUrl, item.sourceRef)} /> : <span>{t("studioPlaylist.upload")}</span>}<span>{formatSongTime(item.durationMs)}</span></div></div>
      {controls ? <div className={`ml-auto flex justify-end gap-2 ${phone ? "w-full" : ""}`}>{controls(item, index)}</div> : null}
    </li>;
  })}</ol>;
}
