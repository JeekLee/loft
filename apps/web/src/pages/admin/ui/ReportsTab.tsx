import { useInfiniteQuery } from "@tanstack/react-query";

import type { AdminReport } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";
import { buttonClass } from "@/shared/ui/button";

import { DoorPhoto } from "@/shared/ui/door-photo";
import "./reports-tab.css";

import { DoorPhotoRemoval } from "./DoorPhotoRemoval";
import { reportsQuery } from "../api/admin.queries";

/**
 * M3 reports (ruling R7): the list from `GET /api/admin/reports`. The first page is `null` only when the endpoint
 * answers 404 (moderation off on the server); then the tab is a placeholder. A failed "더 보기" says so under the list
 * and keeps the button to try again (final review M17). Reason labels are the report dialog's (`report.reasons`).
 */
export function ReportsTab() {
  const { t } = useTranslation();
  const query = useInfiniteQuery(reportsQuery());
  const pages = query.data?.pages;

  if (pages === undefined) {
    return query.isError ? (
      <p role="alert" className="text-sm text-danger">
        {t("admin.loadFailed")}
      </p>
    ) : (
      <p className="text-sm text-text-muted">{t("admin.loading")}</p>
    );
  }
  if (pages[0] === null) return <p className="text-sm text-text-muted">{t("admin.reports.placeholder")}</p>;

  const reports = pages.flatMap((page) => page?.items ?? []);
  const deleted = t("admin.deletedUser");
  if (reports.length === 0) return <p className="text-sm text-text-muted">{t("admin.reports.empty")}</p>;

  return (
    <div className="flex flex-col gap-3">
      <ul className="flex flex-col gap-3">
        {reports.map((report) => (
          <li key={report.id} className="flex flex-col gap-1 rounded-lg border border-border bg-surface p-4">
            {report.subject.kind === "DOOR_PHOTO" ? <PhotoReportSubject report={report} /> : null}
            <p className="break-words font-semibold text-text">
              {report.subject.kind === "DOOR_PHOTO" ? t("admin.doorPhoto.reportItem", { reporter: reporterOf(report, deleted), name: report.subject.studioName ?? t("admin.doorPhoto.ended") }) : t("admin.reports.item", { reporter: reporterOf(report, deleted), target: targetOf(report, deleted) })}
            </p>
            <p className="text-sm text-warm">
              {t("admin.reports.reason", { reason: t(`report.reasons.${report.reason}`) })}
            </p>
            {report.subject.kind === "MEMBER" ? <span className="self-start rounded-lg border border-border px-2 text-xs text-text-muted">{t("admin.doorPhoto.memberKind")}</span> : null}
            {report.subject.kind === "MESSAGE" ? <MessageReportSubject report={report} /> : null}
            {report.detail ? <p className="break-words text-sm text-text">{report.detail}</p> : null}
            <p className="text-xs text-text-muted">{formatStudioTime(report.createdAt)}</p>
            {report.subject.kind === "DOOR_PHOTO" && report.subject.studioId !== null ? <div className="flex justify-end"><DoorPhotoRemoval studioId={report.subject.studioId} name={report.subject.studioName ?? t("admin.doorPhoto.ended")} version={report.subject.currentPhotoVersion} changed={report.subject.currentPhotoVersion !== report.subject.photoVersion} /></div> : null}
          </li>
        ))}
      </ul>
      {query.isFetchNextPageError ? (
        <p role="alert" className="text-sm text-danger">
          {t("admin.loadFailed")}
        </p>
      ) : null}
      {query.hasNextPage ? (
        <button
          type="button"
          onClick={() => void query.fetchNextPage()}
          disabled={query.isFetchingNextPage}
          className={`${buttonClass("secondary")} min-h-10 self-center`}
        >
          {t("admin.reports.more")}
        </button>
      ) : null}
    </div>
  );
}

const reporterOf = (report: AdminReport, deleted: string) => report.reporterName ?? deleted;

/** A deleted target is still told apart by the nickname the server captured when the report was filed. */
function targetOf(report: AdminReport, deleted: string) {
  if (report.targetName !== null) return report.targetName;
  const then = report.context.targetNickname;
  return then ? `${deleted} (${then})` : deleted;
}

/**
 * M22 R26: a reported 쪽지 as filed — the text exactly as sent (plain text, line breaks kept), who sent it now (or
 * 탈퇴한 사용자), when, and the conversation id. The message itself may be gone (purge, deletion); the snapshot stays.
 */
function MessageReportSubject({ report }: { report: AdminReport }) {
  const { t } = useTranslation();
  const message = report.subject.message;
  return <>
    <span className="self-start rounded-lg border border-border px-2 text-xs text-text-muted">{t("admin.reports.messageKind")}</span>
    {message ? <>
      <p data-testid="admin-report-message" className="admin-report-message rounded-lg border border-border bg-bg p-3 text-sm text-text">{message.body}</p>
      <p className="text-xs text-text-muted">{t("admin.reports.messageSender", { sender: report.targetName ?? t("admin.deletedUser"), time: formatStudioTime(message.sentAt) })}</p>
      <p className="break-all text-xs text-text-muted">{t("admin.reports.messageConversation", { id: message.conversationId })}</p>
    </> : null}
  </>;
}

function PhotoReportSubject({ report }: { report: AdminReport }) {
  const { t } = useTranslation();
  const s = report.subject;
  return <div className="mb-2 flex items-center gap-3">
    {s.studioId !== null && s.currentPhotoVersion > 0 ? <DoorPhoto studioId={s.studioId} version={s.currentPhotoVersion} alt={t("admin.doorPhoto.current")} /> : <span className="text-sm text-text-muted">{t("admin.doorPhoto.empty")}</span>}
    <div className="min-w-0"><div className="flex flex-wrap items-center gap-2"><strong className="break-words text-text">{s.studioName ?? t("admin.doorPhoto.ended")}</strong><span className="rounded-lg border border-border px-2 text-xs text-text-muted">{t("admin.doorPhoto.kind")}</span></div>
      {s.floor !== null && s.slot !== null ? <p className="text-xs text-text-muted">{t("admin.doorPhoto.owner", { floor: s.floor, slot: s.slot, owner: targetOf(report, t("admin.deletedUser")) })}</p> : null}
      {s.currentPhotoVersion !== s.photoVersion ? <p className="text-sm text-warm">{t("admin.doorPhoto.changed")}</p> : null}
      {s.currentPhotoVersion > 0 ? <p className="text-xs text-text-muted">{t("admin.doorPhoto.currentHint")}</p> : null}
    </div>
  </div>;
}
