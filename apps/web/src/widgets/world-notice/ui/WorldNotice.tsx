import { useEffect } from "react";

import { useWorld, useWorldState, worldNoticeKey } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";

const NOTICE_MS = 4000;

/**
 * World connection state and server error replies (i18n by code), over the map. A refused join (e.g. the
 * building is full) is an alert that stays; other errors are a polite status that goes away after 4 s.
 */
export function WorldNotice() {
  const { t } = useTranslation();
  const world = useWorld();
  const status = useWorldState((s) => s.status);
  const notice = useWorldState((s) => s.notice);

  useEffect(() => {
    if (notice === null || status === "rejected") return;
    const timer = setTimeout(() => world.dismissNotice(notice.id), NOTICE_MS);
    return () => clearTimeout(timer);
  }, [notice, status, world]);

  if (status === "rejected") {
    return (
      <div role="alert" className="rounded-lg border border-danger bg-surface-raised px-4 py-2 text-sm text-danger">
        {notice ? t(worldNoticeKey(notice.code)) : t("world.status.rejected")}
      </div>
    );
  }

  // Nothing before the first connection ("idle"): "connection lost" would be wrong on first load.
  const statusText =
    status === "offline"
      ? t("world.status.offline")
      : status === "joining"
        ? t("world.status.joining")
        : status === "resyncing"
          ? t("world.status.resyncing")
          : null;
  const messages = [statusText, notice ? t(worldNoticeKey(notice.code)) : null].filter((x): x is string => x !== null);

  return (
    <div role="status" className="flex flex-col items-center gap-1">
      {messages.map((message) => (
        <p key={message} className="rounded-lg border border-border bg-surface-raised px-4 py-2 text-sm text-text">
          {message}
        </p>
      ))}
    </div>
  );
}
