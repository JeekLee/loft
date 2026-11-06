import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { refetchMyStudio, updateMyStudio, useMyStudio } from "@/entities/studio";
import { StudioApplicationForm } from "@/features/studio-application";
import { studioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";
import { buttonClass } from "@/shared/ui/button";

export function ApplyPanel() {
  const { t } = useTranslation();
  const { data, isError } = useMyStudio();
  const client = useQueryClient();
  const [stale, setStale] = useState<string | null>(null);
  const ack = useMutation({
    mutationFn: studioApi.ackNotice,
    onSuccess: (_, id) => {
      updateMyStudio(client, state => ({ ...state, notices: state.notices.filter(n => n.id !== id) }));
      void refetchMyStudio(client);
    },
  });
  const approved = data?.notices.find(n => n.kind === "APPROVED");
  const rejected = data?.notices.find(n => n.kind === "REJECTED");
  const studio = data?.studio;
  return <section className="flex min-w-0 flex-col gap-6">
    <h3 className="font-sans font-semibold text-xl">{t("board.applicationTitle")}</h3>
    {stale ? <p role="alert" className="text-sm text-danger">{stale}</p> : null}
    {!data ? <p role={isError ? "alert" : "status"}>{t(isError ? "studio.loadFailed" : "studio.loading")}</p> :
      studio ? <div className="flex flex-col gap-4 border-l border-border px-5 py-3">
        <h4 className="text-base font-semibold">{approved ? t("board.approved", { floor: studio.floor, slot: studio.slot }) : t("board.owned")}</h4>
        <p className="whitespace-pre-line text-text-muted">{approved ? t("board.approvedHint", { floor: studio.floor }) : t("board.ownedHint", { floor: studio.floor, slot: studio.slot, name: studio.name })}</p>
        {approved ? <button type="button" disabled={ack.isPending} onClick={() => ack.mutate(approved.id)} className={`${buttonClass("primary")} self-start`}>{t("board.ack")}</button> : null}
      </div> : data.application ? <div className="border-l border-border px-5 py-3">
        <h4 className="text-base font-semibold">{t("board.pending")}</h4>
        <p className="mt-4 whitespace-pre-line text-text-muted">{t("board.pendingBody", { time: formatStudioTime(data.application.submittedAt) })}</p>
      </div> : rejected ? <div className="flex flex-col gap-4 border-l border-border px-5 py-3">
        <h4 className="text-base font-semibold">{t("board.rejected")}</h4>
        <p className="whitespace-pre-line break-words text-text-muted">{t("studio.notice.reason", { reason: rejected.reason ?? "" })}</p>
        <button type="button" disabled={ack.isPending} onClick={() => ack.mutate(rejected.id)} className={`${buttonClass("primary")} self-start`}>{t("board.reapply")}</button>
      </div> : <StudioApplicationForm onStale={setStale} />}
    {ack.isError ? <p role="alert" className="text-danger">{t("studio.notice.ackFailed")}</p> : null}
  </section>;
}
