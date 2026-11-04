import { useState } from "react";

import { useMyStudio } from "@/entities/studio";
import { StudioApplicationForm } from "@/features/studio-application";
import { StudioOwnerPanel } from "@/features/studio-owner";
import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";

/**
 * Settings "작업실" (M4 user-visible defaults): no studio → the application form, a pending application →
 * "검토 중", an allocated studio → its name, 위치, rename, lock and return. No application withdrawal (R8).
 */
export function StudioSection() {
  const { t } = useTranslation();
  const { data, isError } = useMyStudio();
  const [returned, setReturned] = useState(false);

  if (data === undefined) {
    return isError ? (
      <p role="alert" className="text-sm text-danger">
        {t("studio.loadFailed")}
      </p>
    ) : (
      <p className="text-sm text-text-muted">{t("studio.loading")}</p>
    );
  }

  if (data.studio !== null) {
    return <StudioOwnerPanel studio={data.studio} onReturned={() => setReturned(true)} />;
  }

  return (
    <div className="flex flex-col gap-4">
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
        <StudioApplicationForm />
      )}
    </div>
  );
}
