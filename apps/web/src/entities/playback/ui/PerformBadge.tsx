import { useTranslation } from "@/shared/lib/i18n";

/** The PERFORM mark on a perform song (plan default, ruling R12): now playing, the queue, later the admin lists. */
export function PerformBadge() {
  const { t } = useTranslation();
  return (
    <span className="shrink-0 rounded-sm border border-accent px-1.5 text-xs font-semibold text-accent">
      {t("playback.perform")}
    </span>
  );
}
