import { useQuery } from "@tanstack/react-query";

import { studioPlaybackApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";

import { DelayField } from "./DelayField";

export const studioPlaybackQueryKey = (studioId: string) => ["studios", studioId, "playback"] as const;

/**
 * The owner's "재생 지연" in settings "작업실" (plan P9). The current D comes from `GET /api/studios/{id}/playback`, which
 * the owner may read from outside (ruling R29); if it can't be read, the field starts at the default 0.5 s with a note
 * and any value (the default too) can be saved.
 */
export function StudioDelaySetting({ studioId, label, hint, fixedDecimals = false }: { studioId: string; label?: string; hint?: string; fixedDecimals?: boolean }) {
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
        fixedDecimals={fixedDecimals}
        label={label}
        hint={hint}
        key={state.data?.listenerDelayMs ?? "default"}
        valueMs={state.data?.listenerDelayMs ?? null}
        save={(delayMs) => studioPlaybackApi.setDelay(studioId, delayMs)}
      />
      {state.isError ? <p className="text-xs text-text-muted">{t("settings.studio.delay.unknown")}</p> : null}
    </div>
  );
}
