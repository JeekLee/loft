import { useInfiniteQuery } from "@tanstack/react-query";

import { useTranslation } from "@/shared/lib/i18n";
import { formatStudioTime } from "@/shared/lib/studio";
import { buttonClass } from "@/shared/ui/button";

import { reportsQuery } from "../api/admin.queries";

/**
 * M3 reports (ruling R7). Until M3's `GET /api/admin/reports` exists the first page is `null` (404) and the
 * tab is a placeholder; once it answers, the same tab lists the reports with no change here.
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
  if (reports.length === 0) return <p className="text-sm text-text-muted">{t("admin.reports.empty")}</p>;

  return (
    <div className="flex flex-col gap-3">
      <ul className="flex flex-col gap-3">
        {reports.map((report) => (
          <li key={report.id} className="flex flex-col gap-1 rounded-lg border border-border bg-surface p-4">
            <p className="break-words font-semibold text-text">
              {t("admin.reports.item", { reporter: report.reporterName, target: report.targetName })}
            </p>
            <p className="text-sm text-warm">{t("admin.reports.reason", { reason: report.reason })}</p>
            {report.detail ? <p className="break-words text-sm text-text">{report.detail}</p> : null}
            <p className="text-xs text-text-muted">{formatStudioTime(report.createdAt)}</p>
          </li>
        ))}
      </ul>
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
