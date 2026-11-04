import { useMutation } from "@tanstack/react-query";
import { type FormEvent, useId, useState } from "react";

import { moderationErrorKey } from "@/entities/block";
import { isApiError } from "@/shared/api/http";
import { moderationApi, REPORT_DETAIL_MAX, type ReportReason, reportReasons } from "@/shared/api/moderation";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";
import { showToast } from "@/shared/ui/toast";

export type ReportTarget = { userId: string; name: string };

type Problem = "report.needReason" | "report.needDetail" | ReturnType<typeof moderationErrorKey>;

/**
 * 신고 (plan default, ruling R12): one of four reasons and a detail (optional, at most 500 characters, required
 * for 기타). The server adds the context (floor, positions, nickname snapshot, time). A filed report closes the
 * dialog with "신고했어요. 운영자가 확인할게요"; errors (429, the person gone) stay inline so nothing typed is lost.
 */
export function ReportDialog({ target, onClose }: { target: ReportTarget; onClose: () => void }) {
  const { t } = useTranslation();
  const [reason, setReason] = useState<ReportReason | null>(null);
  const [detail, setDetail] = useState("");
  const [problem, setProblem] = useState<Problem | null>(null);
  const detailId = useId();
  const counterId = useId();
  const needsDetail = reason === "OTHER";

  const report = useMutation({
    mutationFn: moderationApi.report,
    onSuccess: () => {
      showToast(t("report.done"));
      onClose();
    },
    onError: (error) => setProblem(isApiError(error, 400) && error.code === "MOD-005" ? "report.needDetail" : moderationErrorKey(error)),
  });

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (report.isPending) return;
    const text = detail.trim();
    if (reason === null) return setProblem("report.needReason");
    if (needsDetail && text === "") return setProblem("report.needDetail");
    setProblem(null);
    report.mutate({ targetUserId: target.userId, reason, ...(text === "" ? {} : { detail: text }) });
  };

  return (
    <Modal title={t("report.title", { name: target.name })} onClose={onClose}>
      <form onSubmit={submit} noValidate className="flex flex-col gap-4">
        <fieldset className="flex flex-col gap-1">
          <legend className="mb-2 text-sm font-semibold text-text">{t("report.reason")}</legend>
          {reportReasons.map((key) => (
            <label
              key={key}
              className="flex min-h-10 cursor-pointer items-center gap-3 rounded-lg px-2 text-sm text-text hover:bg-surface"
            >
              <input
                type="radio"
                name="report-reason"
                value={key}
                checked={reason === key}
                onChange={() => {
                  setReason(key);
                  setProblem(null);
                }}
                className="size-4 accent-primary"
              />
              {t(`report.reasons.${key}`)}
            </label>
          ))}
        </fieldset>
        <div className="flex flex-col gap-1">
          <label htmlFor={detailId} className="text-sm font-semibold text-text">
            {t(needsDetail ? "report.detailRequired" : "report.detail")}
          </label>
          <textarea
            id={detailId}
            value={detail}
            maxLength={REPORT_DETAIL_MAX}
            rows={4}
            aria-required={needsDetail}
            aria-describedby={counterId}
            placeholder={t("report.placeholder")}
            onChange={(event) => setDetail(event.target.value)}
            className="resize-none rounded-lg border border-border bg-bg p-3 text-sm text-text placeholder:text-text-muted focus:border-primary focus:outline-none"
          />
          <p id={counterId} className="self-end text-xs text-text-muted">
            {t("report.counter", { count: detail.length, max: REPORT_DETAIL_MAX })}
          </p>
        </div>
        {problem !== null ? (
          <p role="alert" className="text-sm text-danger">
            {t(problem)}
          </p>
        ) : null}
        <button type="submit" disabled={report.isPending} className={buttonClass("dangerSolid")}>
          {t(report.isPending ? "report.pending" : "report.submit")}
        </button>
      </form>
    </Modal>
  );
}
