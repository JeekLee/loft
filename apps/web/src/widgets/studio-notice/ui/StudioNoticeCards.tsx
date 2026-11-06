import type { TFunction } from "i18next";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useId } from "react";

import { refetchMyStudio, studioLocation, updateMyStudio, useMyStudio } from "@/entities/studio";
import { type StudioNotice, studioApi } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

/**
 * Studio results on home (M4 ruling R9): every unacknowledged notice (approved, rejected with its reason,
 * revoked with its reason), oldest first, one card until "확인" acknowledges it. Notices come from `GET /api/me/studio`, so
 * a result that arrived while away shows on the next visit.
 */
export function StudioNoticeCards() {
  const { t } = useTranslation();
  const { data } = useMyStudio();
  const notices = [...(data?.notices ?? [])].sort((a, b) => a.createdAt.localeCompare(b.createdAt));
  if (notices.length === 0) return null;

  return (
    <section data-global-notice aria-live="polite" aria-label={t("studio.notice.region")} className="flex w-full max-w-md flex-col gap-2">
      {notices.slice(0, 1).map((notice) => (
        <NoticeCard key={notice.id} notice={notice} />
      ))}
    </section>
  );
}

function NoticeCard({ notice }: { notice: StudioNotice }) {
  const { t } = useTranslation();
  const titleId = useId();
  const queryClient = useQueryClient();
  const ack = useMutation({
    mutationFn: () => studioApi.ackNotice(notice.id),
    onSuccess: () => {
      updateMyStudio(queryClient, (state) => ({ ...state, notices: state.notices.filter((n) => n.id !== notice.id) }));
      // Approval and revocation also changed the viewer's studio.
      void refetchMyStudio(queryClient);
    },
  });

  const { title, body, border } = noticeText(notice, t);
  return (
    <article
      aria-labelledby={titleId}
      className={`centre-notice flex flex-col gap-2 rounded-lg border ${border} bg-surface-raised/90 px-4 py-3 text-sm text-text shadow-lg`}
    >
      <h2 id={titleId} className="font-semibold">
        {title}
      </h2>
      <p className="break-words">{body}</p>
      {notice.reason !== null ? (
        <p className="break-words text-text-muted">{t("studio.notice.reason", { reason: notice.reason })}</p>
      ) : null}
      {ack.isError ? (
        <p role="alert" className="text-danger">
          {t("studio.notice.ackFailed")}
        </p>
      ) : null}
      <button
        type="button"
        onClick={() => ack.mutate()}
        disabled={ack.isPending}
        className={`${buttonClass("secondary")} pointer-events-auto min-h-10 self-end`}
      >
        {t("studio.notice.ack")}
      </button>
    </article>
  );
}

type T = TFunction<"translation">;

function noticeText(notice: StudioNotice, t: T): { title: string; body: string; border: string } {
  const name = notice.studioName;
  switch (notice.kind) {
    case "APPROVED":
      return {
        title: t("studio.notice.approved.title"),
        body: t("studio.notice.approved.body", {
          name,
          location: notice.floor !== null && notice.slot !== null ? studioLocation(notice.floor, notice.slot) : "",
        }),
        border: "border-live",
      };
    case "REJECTED":
      return { title: t("studio.notice.rejected.title"), body: t("studio.notice.rejected.body", { name }), border: "border-warm" };
    case "REVOKED":
      return { title: t("studio.notice.revoked.title"), body: t("studio.notice.revoked.body", { name }), border: "border-danger" };
  }
}
