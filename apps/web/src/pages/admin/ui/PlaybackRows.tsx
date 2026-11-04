import type { ReactNode } from "react";

import type { QueueItemDto } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { formatSongTime } from "@/shared/lib/playback";

/** One song in an admin list: title (PERFORM), who added it and its length, then the row's buttons. */
export function SongRow({ item, children }: { item: QueueItemDto; children?: ReactNode }) {
  const { t } = useTranslation();
  return (
    <li className="flex flex-wrap items-center gap-2 px-3 py-2">
      <div className="flex min-w-0 flex-1 flex-col">
        <div className="flex min-w-0 items-center gap-2">
          <span className="break-words text-sm text-text">{item.title}</span>
          {item.perform ? (
            <span className="shrink-0 rounded-sm border border-accent px-1.5 text-xs font-semibold text-accent">
              {t("playback.perform")}
            </span>
          ) : null}
        </div>
        <span className="text-xs tabular-nums text-text-muted">
          {t("playback.queue.meta", { name: item.addedBy.name, duration: formatSongTime(item.durationMs) })}
        </span>
      </div>
      {children ? <div className="flex flex-wrap gap-1">{children}</div> : null}
    </li>
  );
}

export function RowButton({
  label,
  text,
  disabled,
  danger = false,
  onClick,
}: {
  label: string;
  text: string;
  disabled: boolean;
  danger?: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      aria-label={label}
      disabled={disabled}
      onClick={onClick}
      className={`min-h-10 min-w-10 rounded-lg border px-3 text-sm disabled:opacity-60 ${
        danger ? "border-danger text-danger hover:bg-danger hover:text-bg" : "border-border text-text hover:border-primary"
      }`}
    >
      {text}
    </button>
  );
}
