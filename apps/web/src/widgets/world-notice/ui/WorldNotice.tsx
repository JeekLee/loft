import { useEffect } from "react";

import { useReplacedConnection } from "@/entities/connection";
import { useWorld, useWorldState, worldNoticeKey } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { buttonClass } from "@/shared/ui/button";

const NOTICE_MS = 4000;

/**
 * World connection state and server error replies (i18n by code), over the map. A refused join (e.g. the
 * building is full) is an alert that stays; other errors are a polite status that goes away after 4 s.
 * When another tab of the same user took the world over (socket closed with 4409) that is all it says, with a
 * button to use the world in this tab again.
 */
export function WorldNotice() {
  const { t } = useTranslation();
  const world = useWorld();
  const status = useWorldState((s) => s.status);
  const notice = useWorldState((s) => s.notice);
  const replaced = useReplacedConnection();

  useEffect(() => {
    if (notice === null || status === "rejected") return;
    const timer = setTimeout(() => world.dismissNotice(notice.id), NOTICE_MS);
    return () => clearTimeout(timer);
  }, [notice, status, world]);

  if (replaced !== null) {
    return (
      <div
        role="alert"
        className="flex flex-wrap items-center justify-center gap-3 rounded-lg border border-warm bg-surface-raised px-4 py-2 text-sm text-text"
      >
        <p>{t("connection.replaced.body")}</p>
        <button type="button" onClick={replaced.useHere} className={`${buttonClass("secondary")} min-h-10`}>
          {t("connection.replaced.useHere")}
        </button>
      </div>
    );
  }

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
