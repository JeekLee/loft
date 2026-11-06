import { type ReactNode, useEffect, useRef, useState } from "react";

import { useReplacedConnection } from "@/entities/connection";
import { useWorld, useWorldState, worldNoticeKey } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { showToast, Toaster } from "@/shared/ui/toast";
import { buttonClass } from "@/shared/ui/button";

/** Persistent connection state wins over acknowledgement cards, then the latest global transient. */
export function WorldNotice({ persistent, hasPersistent = false }: { persistent?: ReactNode; hasPersistent?: boolean } = {}) {
  const { t } = useTranslation();
  const world = useWorld();
  const status = useWorldState((s) => s.status);
  const notice = useWorldState((s) => s.notice);
  const replaced = useReplacedConnection();

  const recoveryPending = useRef(false);
  const [recovered, setRecovered] = useState(false);
  useEffect(() => {
    if (["offline", "resyncing"].includes(status)) recoveryPending.current = true;
    if (recoveryPending.current && status === "joined") { setRecovered(true); recoveryPending.current = false; }
    if (status !== "joined") setRecovered(false);
  }, [status]);
  useEffect(() => {
    if (!recovered) return;
    const timer = setTimeout(() => setRecovered(false), 1800);
    return () => clearTimeout(timer);
  }, [recovered]);
  useEffect(() => {
    if (notice === null || status === "rejected") return;
    if (!notice.anchor) {
      if (notice.code === "studio-kicked") showToast(t("management.notice.kicked"), "info", { detail: notice.minutes ? t("management.notice.kickedBan", { minutes: notice.minutes }) : undefined, dismissible: false });
      else if (notice.code === "STU-024" && notice.minutes) showToast(t("management.notice.banned", { minutes: notice.minutes }), "info", { dismissible: false });
      else showToast(t(worldNoticeKey(notice.code)));
      world.dismissNotice(notice.id);
      return;
    }
  }, [notice, status, world, t]);

  if (replaced !== null) {
    return (
      <div
        role="alert"
        data-global-notice className="centre-notice flex flex-wrap items-center justify-center gap-3 rounded-lg border border-warm bg-surface-raised/90 px-4 py-2 text-sm text-text"
      >
        <p>{t("connection.replaced.body")}</p>
        <button type="button" onClick={replaced.useHere} className={`${buttonClass("secondary")} pointer-events-auto min-h-10`}>
          {t("connection.replaced.useHere")}
        </button>
      </div>
    );
  }

  if (status === "rejected") {
    return (
      <div data-global-notice role="alert" className="centre-notice rounded-lg border border-danger bg-surface-raised/90 px-4 py-2 text-sm text-danger">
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
  const message = statusText ?? (recovered ? t("world.status.reconnected") : null);
  return <>
    <span aria-live="polite" className="sr-only">{notice?.anchor ? t(worldNoticeKey(notice.code)) : null}</span>
    {message ? <div key={message} data-global-notice role="status" aria-live="polite" className="centre-notice rounded-lg border border-border bg-surface-raised/90 px-4 py-2 text-sm text-text">{message}</div>
      : hasPersistent ? persistent : <Toaster embedded />}
  </>;
}
