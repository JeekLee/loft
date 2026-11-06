import { usePerformState } from "@/entities/perform";
import { type PlaybackItem, usePlaybackState } from "@/entities/playback";
import { detectBrowserSupport } from "@/shared/lib/browser-support";
import { useTranslation } from "@/shared/lib/i18n";

/** The same approved notice remains discoverable in the sheet and collapsed phone bar. */
export function PerformAlignmentNotice({ item, mini = false }: { item?: PlaybackItem; mini?: boolean }) {
  const { t } = useTranslation();
  const fallback = usePerformState(s => s.playingItemId === item?.itemId && s.listenerAlignment === "fallback");
  const preciseFallback = usePlaybackState(s => s.presentedNowPlaying?.item.itemId === item?.itemId && s.preciseFallback);
  if (!item?.perform || !(fallback || preciseFallback || !detectBrowserSupport(globalThis).performListen.supported)) return null;
  return <span role="status" className={mini ? "block text-xs leading-tight text-text-muted" : "text-sm text-text-muted"}>{t("browserSupport.performListenUnavailable")}</span>;
}
