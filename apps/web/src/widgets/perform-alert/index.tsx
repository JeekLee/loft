import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { isLivePerform, notificationItems, subscribePerformAlerts, useNotifications, type NotificationItem } from "@/entities/notification";
import { useVisitPerformingFriend } from "@/features/friend-visit";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { tokens } from "@/shared/ui/tokens";

/** M22 R20c: how long a friend perform toast stays (fake-clock tested). */
export const PERFORM_TOAST_MS = 8_000;

/**
 * The friend perform toast (mockup ①, ⑦): only a pushed, newly seen, live FRIEND_PERFORM_STARTED id, one at a time
 * (a newer one replaces it), gone after 8 s, on ✕, on "작업실로 가기 ›" or as soon as its item turns ended. Mounted in
 * the shell overlay: centred in the map viewport under the HUD on desktop, full width under the HUD on phones.
 * Approved exception to the M11b "no top toast" rule for this kind only.
 */
export function PerformAlertToast() {
  const { t } = useTranslation();
  const client = useQueryClient();
  const visit = useVisitPerformingFriend();
  const phone = usePhoneLayout() !== "desktop";
  const [alert, setAlert] = useState<NotificationItem | null>(null);
  const inbox = useNotifications();
  useEffect(() => subscribePerformAlerts(client, item => { if (item.actor?.displayName != null) setAlert(item); }), [client]);
  useEffect(() => {
    if (!alert) return;
    const timer = setTimeout(() => setAlert(null), PERFORM_TOAST_MS);
    return () => clearTimeout(timer);
  }, [alert]);
  const current = alert ? notificationItems(inbox.data).find(item => item.id === alert.id) ?? alert : null;
  const live = isLivePerform(current ?? undefined);
  useEffect(() => { if (alert && !live) setAlert(null); }, [alert, live]);
  if (!current || !live || !current.actor?.displayName || !current.perform) return null;
  const name = current.actor.displayName;
  const sentence = t("notification.performToast", { name });
  const at = sentence.indexOf(name);
  const friend = { userId: current.actor.userId, displayName: name };
  const floor = current.perform.floor;
  const target = phone ? "min-h-12" : "min-h-10";
  return <div role="status" data-perform-toast={current.id} className="pointer-events-auto flex w-full items-center gap-3 border border-live bg-surface-raised px-4 py-3.5 text-text" style={{ boxShadow: tokens.shadow.floating }}>
    <span aria-hidden="true" className="flex size-8 shrink-0 items-center justify-center border border-live bg-bg text-live"><svg className="size-4" viewBox="0 0 10 10" fill="currentColor" shapeRendering="crispEdges"><path d="M5 0h4v2H7v6H6V9H2V6h3z" /></svg></span>
    <p className="min-w-0 flex-1 text-sm" style={{ wordBreak: "keep-all" }}>{at < 0 ? sentence : <>{sentence.slice(0, at)}<strong className="font-semibold">{name}</strong>{sentence.slice(at + name.length)}</>}</p>
    <button type="button" className={`${target} shrink-0 whitespace-nowrap bg-live px-3.5 text-sm font-semibold text-primary-on hover:brightness-110`} onClick={() => { visit(friend, floor); setAlert(null); }}>{t("notification.performVisit")}</button>
    <button type="button" aria-label={t("notification.performToastClose")} className={`${target} w-8 shrink-0 text-text-muted hover:text-text`} onClick={() => setAlert(null)}><svg aria-hidden="true" className="mx-auto size-3" viewBox="0 0 10 10" stroke="currentColor" strokeWidth="2"><path d="M1 1l8 8M9 1L1 9" /></svg></button>
  </div>;
}
