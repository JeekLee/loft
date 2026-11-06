import { useQuery } from "@tanstack/react-query";

import { studioPlaybackApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";

import { DelayField } from "./DelayField";

export const studioPlaybackQueryKey = (studioId: string) => ["studios", studioId, "playback"] as const;

/**
 * The owner's listener delay on the studio computer. The current D comes from `GET /api/studios/{id}/playback`, which
 * the owner may read from outside (ruling R29); if it can't be read, the field starts at the default 0.5 s with a note
 * and any value (the default too) can be saved.
 */
export function StudioDelaySetting({ studioId }: { studioId: string }) {
  const { t } = useTranslation();
  const state = useQuery({
    queryKey: studioPlaybackQueryKey(studioId),
    queryFn: ({ signal }) => studioPlaybackApi.state(studioId, { signal }),
    retry: false,
  });
  if (state.isPending) return <p className="text-sm text-text-muted">{t("studio.loading")}</p>;
  return (
    <div className="flex flex-col gap-1">
      <DelayField
        fixedDecimals
        label={t("computer.delayLabel")}
        hint={t("computer.delayHint")}
        key={state.data?.listenerDelayMs ?? "default"}
        valueMs={state.data?.listenerDelayMs ?? null}
        save={(delayMs) => studioPlaybackApi.setDelay(studioId, delayMs)}
      />
      {state.isError ? <p className="text-xs text-text-muted">{t("settings.studio.delay.unknown")}</p> : null}
    </div>
  );
}
