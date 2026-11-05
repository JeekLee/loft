import { type ReactNode, useState } from "react";

import { useMyStudio } from "@/entities/studio";
import { StudioDelaySetting } from "@/features/playback-delay";
import { StudioApplicationForm } from "@/features/studio-application";
import { StudioOwnerPanel } from "@/features/studio-owner";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";

/**
 * Settings "작업실" (M4 user-visible defaults): no studio → the application form, a pending application →
 * "검토 중", an allocated studio → its name, 위치, rename, lock and return (playback on, M5 P9: and "재생 지연" D). No application withdrawal (R8).
 * A stale-state message (the studio went or came meanwhile) is held here, because the refetch it triggers may
 * replace the panel or form that got it (final review M16).
 */
export function StudioSection({ windowLayout = false, aside }: { windowLayout?: boolean; aside?: ReactNode }) {
  const { t } = useTranslation();
  const { data, isError } = useMyStudio();
  const [returned, setReturned] = useState(false);
  const [stale, setStale] = useState<string | null>(null);
  const staleMessage =
    stale === null ? null : (
      <p role="alert" className="text-sm text-danger">
        {stale}
      </p>
    );

  if (data === undefined) {
    const status = isError ? (
      <p role="alert" className="text-sm text-danger">
        {t("studio.loadFailed")}
      </p>
    ) : (
      <p className="text-sm text-text-muted">{t("studio.loading")}</p>
    );
    return windowLayout ? <div className="flex flex-col gap-6">{status}{aside}</div> : status;
  }

  if (data.studio !== null) {
    if (windowLayout) return (
      <div className="settings-studio-layout grid min-w-0 grid-cols-1 gap-6 lg:grid-cols-2">
        <div className="flex min-w-0 flex-col gap-4">
          {staleMessage}
          <StudioOwnerPanel studio={data.studio} onReturned={() => setReturned(true)} onStale={setStale} />
        </div>
        <div className="flex min-w-0 flex-col gap-6 border-l border-border pl-5">
          {features.playback ? <StudioDelaySetting studioId={data.studio.id} /> : null}
          {aside}
        </div>
      </div>
    );
    return (
      <div className="flex flex-col gap-4">
        {staleMessage}
        <StudioOwnerPanel studio={data.studio} onReturned={() => setReturned(true)} onStale={setStale} />
        {features.playback ? <StudioDelaySetting studioId={data.studio.id} /> : null}
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {staleMessage}
      <p role="status" className="text-sm text-live empty:hidden">
        {returned ? t("studio.owner.giveBack.done") : null}
      </p>
      {data.application !== null ? (
        <div className="flex flex-col gap-1 rounded-lg border border-border bg-bg p-4">
          <p className="text-sm font-semibold text-warm">{t("studio.review.title")}</p>
          <p className="text-sm text-text">{t("studio.review.body", { name: data.application.name })}</p>
          <p className="text-xs text-text-muted">
            {t("studio.review.submittedAt", { time: formatStudioTime(data.application.submittedAt) })}
          </p>
        </div>
      ) : (
        <StudioApplicationForm onStale={setStale} />
      )}
      {windowLayout ? aside : null}
    </div>
  );
}
