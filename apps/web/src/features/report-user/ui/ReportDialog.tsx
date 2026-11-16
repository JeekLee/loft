import { useMutation, useQuery } from "@tanstack/react-query";
import { type FormEvent, useId, useState } from "react";

import { moderationErrorKey } from "@/entities/block";
import { messageApi } from "@/entities/message";
import { studioInfoQueryKey } from "@/entities/studio";
import { isApiError } from "@/shared/api/http";
import { moderationApi, REPORT_DETAIL_MAX, type ReportReason, reportReasons } from "@/shared/api/moderation";
import { studioApi } from "@/shared/api/studio";
import { DoorPhoto } from "@/shared/ui/door-photo";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";
import { Modal } from "@/shared/ui/modal";
import { showToast } from "@/shared/ui/toast";
import "./report-dialog.css";

export type ReportTarget =
  | { kind?: "MEMBER"; userId: string; name: string }
  | { kind: "DOOR_PHOTO"; studioId: string; photoVersion: number; name?: string; floor?: number; slot?: number }
  /** M22 R26: a 쪽지 I received; the sender is the person, the body is quoted (R36). */
  | { kind: "MESSAGE"; messageId: string; userId: string; name: string; body: string };

type Problem = "report.messageGone" | "report.photoGone" | "report.photoSelf" | "report.needReason" | "report.needDetail" | ReturnType<typeof moderationErrorKey>;

/**
 * 신고 (plan default, ruling R12): one of four reasons and a detail (optional, at most 500 characters, required
 * for 기타). The server adds the context (floor, positions, nickname snapshot, time). A filed report closes the
 * dialog with "신고했어요. 운영자가 확인할게요"; errors (429, the person gone) stay inline so nothing typed is lost.
 */
export function ReportDialog({ target, onClose }: { target: ReportTarget; onClose: () => void }) {
  const { t } = useTranslation();
  const photo = target.kind === "DOOR_PHOTO" ? target : null;
  const info = useQuery({
    queryKey: studioInfoQueryKey(photo?.studioId ?? ""),
    queryFn: ({ signal }) => studioApi.info(photo!.studioId, { signal }),
    retry: false,
    enabled: photo !== null && photo.name === undefined,
  });
  const name = target.name ?? info.data?.name ?? t("report.photoKind");
  const floor = photo?.floor ?? info.data?.floorNumber;
  const slot = photo?.slot ?? info.data?.slot;
  const [reason, setReason] = useState<ReportReason | null>(null);
  const [detail, setDetail] = useState("");
  const [problem, setProblem] = useState<Problem | null>(null);
  const detailId = useId();
  const counterId = useId();
  const errorId = useId();
  const needsDetail = reason === "OTHER";
  const reasonInvalid = problem === "report.needReason";
  const detailInvalid = problem === "report.needDetail";

  const message = target.kind === "MESSAGE" ? target : null;
  const report = useMutation({
    mutationFn: ({ reason, detail }: { reason: ReportReason; detail?: string }) => {
      const text = detail === undefined ? {} : { detail };
      if (target.kind === "MESSAGE") return messageApi.report(target.messageId, { reason, ...text });
      return moderationApi.report({ ...(target.kind === "DOOR_PHOTO" ? { subject: { kind: "DOOR_PHOTO" as const, studioId: target.studioId } } : { targetUserId: target.userId }), reason, ...text });
    },
    onSuccess: () => {
      showToast(t("report.done"));
      onClose();
    },
    onError: (error) => setProblem(
      isApiError(error, 404) && error.code === "MOD-008" ? "report.photoGone"
        : isApiError(error, 404) && error.code === "MSG-011" ? "report.messageGone"
        : photo !== null && isApiError(error, 400) && error.code === "MOD-004" ? "report.photoSelf"
        : isApiError(error, 400) && error.code === "MOD-005" ? "report.needDetail" : moderationErrorKey(error)),
  });

  const submit = (event: FormEvent) => {
    event.preventDefault();
    if (report.isPending) return;
    const text = detail.trim();
    if (reason === null) return setProblem("report.needReason");
    if (needsDetail && text === "") return setProblem("report.needDetail");
    setProblem(null);
    report.mutate({ reason, ...(text === "" ? {} : { detail: text }) });
  };

  return (
    <Modal title={photo !== null ? t("report.photoTitle") : t("report.title", { name })} onClose={onClose} hideCloseButton={photo !== null}>
      {photo !== null ? <div className="flex items-center gap-3">
        <DoorPhoto studioId={photo.studioId} version={photo.photoVersion} alt={t("report.photoPreview")} large />
        <div className="min-w-0"><p className="break-words font-semibold text-text">{name}</p>
          {floor !== undefined && slot !== undefined ? <p className="text-xs text-text-muted">{t("report.photoLocation", { floor, slot })}</p> : null}
        </div>
      </div> : null}
      {message !== null ? <p data-testid="report-message-quote" className="report-message-quote border-l-2 border-border pl-3 text-sm text-text-muted">{message.body}</p> : null}
      <form onSubmit={submit} noValidate className="flex flex-col gap-4">
        <fieldset
          aria-describedby={reasonInvalid ? errorId : undefined}
          aria-invalid={reasonInvalid}
          className="flex flex-col gap-1"
        >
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
                className={photo !== null ? "size-5 accent-primary" : "size-4 accent-primary"}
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
            rows={photo !== null ? 3 : 4}
            aria-required={needsDetail}
            aria-describedby={detailInvalid ? `${counterId} ${errorId}` : counterId}
            aria-invalid={detailInvalid}
            placeholder={t("report.placeholder")}
            onChange={(event) => setDetail(event.target.value)}
            className={`resize-none rounded-lg border border-border bg-bg p-3 text-sm text-text placeholder:text-text-muted focus:border-primary focus:outline-none ${photo !== null ? "min-h-25" : ""}`}
          />
          <p id={counterId} className="self-end text-xs text-text-muted">
            {t("report.counter", { count: detail.length, max: REPORT_DETAIL_MAX })}
          </p>
        </div>
        {problem !== null ? (
          <p id={errorId} role="alert" className="text-sm text-danger">
            {t(problem)}
          </p>
        ) : null}
        <div className={photo !== null ? "flex justify-end gap-3" : "flex"}>
        {photo !== null ? <button type="button" onClick={onClose} className={`${buttonClass("secondary")} min-h-10`}>{t("common.cancel")}</button> : null}
        <button type="submit" disabled={report.isPending} className={`${buttonClass("dangerSolid")} min-h-10 ${photo === null ? "w-full" : ""}`}>
          {t(report.isPending ? "report.pending" : "report.submit")}
        </button>
        </div>
      </form>
    </Modal>
  );
}
