import { acknowledgeNotificationVisit, useUnreadStudioNotifications, useReadNotifications, type NotificationItem } from "@/entities/notification";
import { useWorld, useWorldState } from "@/entities/world";
import type { TFunction } from "i18next";
import { useId } from "react";

import { studioLocation, useMyStudio } from "@/entities/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

type StudioResult = { id: string; kind: "APPROVED" | "REJECTED" | "REVOKED"; studioName: string; reason: string | null; floor: number | null; slot: number | null; createdAt: string };

/**
 * Studio results on home: oldest unread allocation result from the notification inbox, until marked read;
 * a result that arrived while away shows on the next visit.
 */
export function StudioNoticeCards() {
  const { t } = useTranslation();
  const query = useUnreadStudioNotifications();
  const read = useReadNotifications();
  const item = query.data?.items[0];
  if (!item) return null;
  const notice = asStudioResult(item);
  return <section data-global-notice aria-live="polite" aria-label={t("studio.notice.region")} className="flex w-full max-w-md flex-col gap-2"><Card notice={notice} onAck={() => read.mutate([item.id])} pending={read.isPending} error={read.isError} /></section>;
}

function asStudioResult(item: NotificationItem): StudioResult {
  return { id: item.id, kind: item.kind === "STUDIO_APPROVED" ? "APPROVED" : item.kind === "STUDIO_REJECTED" ? "REJECTED" : "REVOKED", studioName: item.studio?.name ?? "", reason: item.studio?.reason ?? null, floor: item.studio?.floor ?? null, slot: item.studio?.slot ?? null, createdAt: item.createdAt };
}

function Card({ notice, onAck, pending, error }: { notice: StudioResult; onAck: () => void; pending: boolean; error: boolean }) {
  const { t } = useTranslation();
  const titleId = useId();
  const world = useWorld();
  const currentStudio = useWorldState(s => s.studio?.studioId);
  const mine = useMyStudio().data?.studio;
  const canVisit = notice.kind === "APPROVED" && notice.floor !== null && notice.slot !== null && mine && mine.id !== currentStudio;
  const { title, body, border } = noticeText(notice, t);
  return (
    <article
      aria-labelledby={titleId}
      className={`centre-notice flex flex-col gap-2 rounded-lg border ${border} bg-surface-raised/90 px-4 py-3 text-sm text-text shadow-lg`}
    >
      <h2 id={titleId} className="font-semibold">
        {title}
      </h2>
      <p className="wrap-anywhere break-keep">{body}</p>
      {notice.reason !== null ? (
        <p className="wrap-anywhere whitespace-pre-wrap break-keep text-text-muted">{t("studio.notice.reason", { reason: notice.reason })}</p>
      ) : null}
      {error ? (
        <p role="alert" className="text-danger">
          {t("studio.notice.ackFailed")}
        </p>
      ) : null}
      <div className="flex flex-wrap justify-end gap-2">
      {canVisit ? <button type="button" disabled={pending} className={`${buttonClass("secondary")} pointer-events-auto min-h-12`} onClick={() => { acknowledgeNotificationVisit(() => world.visitOwnStudio(), onAck); }}>{t("notification.visit")}</button> : null}
      <button
        type="button"
        onClick={onAck}
        disabled={pending}
        className={`${buttonClass("secondary")} pointer-events-auto min-h-12 self-end`}
      >
        {t("studio.notice.ack")}
      </button>
      </div>
    </article>
  );
}

type T = TFunction<"translation">;

function noticeText(notice: StudioResult, t: T): { title: string; body: string; border: string } {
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
