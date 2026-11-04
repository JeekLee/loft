import { useConnectionStatus } from "@/entities/connection";
import type { SocketStatus } from "@/shared/api/realtime";
import { useTranslation } from "@/shared/lib/i18n";

const dotClass: Record<SocketStatus, string> = {
  connecting: "bg-warm",
  open: "bg-live",
  closed: "bg-danger",
};

/**
 * Small badge with the realtime connection state only (연결됨 / 연결 중… / 끊김, M2b user decision). The clock
 * offset stays an internal value (playback sync) and is never shown.
 */
export function ConnectionIndicator() {
  const { t } = useTranslation();
  const status = useConnectionStatus();

  return (
    <div
      role="status"
      aria-live="polite"
      data-testid="connection-indicator"
      data-status={status}
      className="flex items-center gap-2 rounded-lg border border-border bg-surface-raised px-3 py-1 text-xs text-text-muted"
    >
      <span aria-hidden="true" className={`h-2 w-2 rounded-full ${dotClass[status]}`} />
      <span className="text-text">{t(`connection.status.${status}`)}</span>
    </div>
  );
}
