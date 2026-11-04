import { useTranslation } from "@/shared/lib/i18n";

import { formatMegabytes } from "../model/upload-rules";

/** `57MB / 200MB` with a bar (plan P9 default: 1 person = 200 MB). */
export function QuotaBar({ usedBytes, limitBytes }: { usedBytes: number; limitBytes: number }) {
  const { t } = useTranslation();
  const value = t("upload.quota.value", { used: formatMegabytes(usedBytes), limit: formatMegabytes(limitBytes) });
  return (
    <div className="flex flex-col gap-1">
      <div className="flex items-center justify-between gap-2 text-xs">
        <span className="text-text-muted">{t("upload.quota.label")}</span>
        <span className="tabular-nums text-text">{value}</span>
      </div>
      <progress
        aria-label={t("upload.quota.label")}
        aria-valuetext={value}
        value={Math.min(usedBytes, limitBytes)}
        max={limitBytes}
        className="song-progress h-2 w-full"
      />
    </div>
  );
}
