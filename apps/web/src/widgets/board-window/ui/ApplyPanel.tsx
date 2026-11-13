import { useState } from "react";
import { useMyStudio } from "@/entities/studio";
import { StudioApplicationForm } from "@/features/studio-application";
import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";

export function ApplyPanel() {
  const { t } = useTranslation();
  const { data, isError } = useMyStudio();
  const [stale, setStale] = useState<string | null>(null);
  const studio = data?.studio;
  return <section className="flex min-w-0 flex-col gap-6">
    {stale ? <p role="alert" className="text-sm text-danger">{stale}</p> : null}
    {!data ? <p role={isError ? "alert" : "status"}>{t(isError ? "studio.loadFailed" : "studio.loading")}</p> :
      studio ? <div className="flex flex-col gap-4 border-l border-border px-5 py-3">
        <h4 className="text-base font-semibold">{t("board.owned")}</h4>
        <p className="whitespace-pre-line text-text-muted">{t("board.ownedHint", { floor: studio.floor, slot: studio.slot, name: studio.name })}</p>
      </div> : data.application ? <div className="border-l border-border px-5 py-3">
        <h4 className="text-base font-semibold">{t("board.pending")}</h4>
        <p className="mt-4 whitespace-pre-line text-text-muted">{t("board.pendingBody", { time: formatStudioTime(data.application.submittedAt) })}</p>
      </div> : <StudioApplicationForm onStale={setStale} />}
  </section>;
}
