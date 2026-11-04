import { useClockOffset, useConnectionStatus } from "@/entities/connection";
import type { SocketStatus } from "@/shared/api/realtime";
import { useTranslation } from "@/shared/lib/i18n";

const dotClass: Record<SocketStatus, string> = {
  connecting: "bg-status-warn",
  open: "bg-status-ok",
  closed: "bg-status-danger",
};

/** Small badge with the realtime connection status and the estimated clock offset. */
export function ConnectionIndicator() {
  const { t } = useTranslation();
  const status = useConnectionStatus();
  const clockOffsetMs = useClockOffset();

  return (
    <div
      role="status"
      aria-live="polite"
      data-testid="connection-indicator"
      data-status={status}
      className="flex items-center gap-2 rounded-lg border border-border bg-surface-raised px-3 py-1 text-xs text-text-muted"
    >
      <span aria-hidden="true" className={`h-2 w-2 rounded-full ${dotClass[status]}`} />
      <span className="text-text-primary">{t(`connection.status.${status}`)}</span>
      <span className="font-mono">
        {clockOffsetMs === null
          ? t("connection.clockOffsetUnknown")
          : t("connection.clockOffset", { offsetMs: Math.round(clockOffsetMs) })}
      </span>
    </div>
  );
}
