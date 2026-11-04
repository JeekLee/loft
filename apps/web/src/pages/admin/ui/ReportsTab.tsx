import { useInfiniteQuery } from "@tanstack/react-query";

import type { AdminReport } from "@/shared/api/studio";
import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";
import { buttonClass } from "@/shared/ui/button";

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
            <p className="break-words font-semibold text-text">
              {t("admin.reports.item", { reporter: reporterOf(report, deleted), target: targetOf(report, deleted) })}
            </p>
            <p className="text-sm text-warm">
              {t("admin.reports.reason", { reason: t(`report.reasons.${report.reason}`) })}
            </p>
            {report.detail ? <p className="break-words text-sm text-text">{report.detail}</p> : null}
            <p className="text-xs text-text-muted">{formatStudioTime(report.createdAt)}</p>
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
