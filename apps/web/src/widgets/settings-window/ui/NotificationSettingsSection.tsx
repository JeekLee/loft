import { useId } from "react";
import { useNotificationPreferences, useUpdateNotificationPreferences } from "@/entities/notification";
import { useTranslation } from "@/shared/lib/i18n";
/** Settings › 알림 (mockup ⑥): the friend studio perform alert switch. W2 adds 쪽지 받기 below it. */
export function NotificationSettingsSection() {
  const { t } = useTranslation();
  const query = useNotificationPreferences();
  const update = useUpdateNotificationPreferences();
  const id = useId();
  return <section className="border border-border bg-surface p-4">
    <label className="flex min-h-12 items-start gap-4">
      <span className="flex-1" style={{ wordBreak: "keep-all" }}><span className="text-base font-medium text-text">{t("notification.settings.friendPerform")}</span><span id={id} className="mt-1 block text-sm text-text-muted">{t("notification.settings.friendPerformHelp")}</span></span>
      <span className="flex min-h-12 min-w-12 items-center justify-center"><input type="checkbox" role="switch" checked={query.data?.friendPerform ?? true} disabled={!query.data || update.isPending} aria-describedby={id} aria-label={t("notification.settings.friendPerform")} onChange={(event) => update.mutate({ friendPerform: event.target.checked })} className="size-5 accent-primary" /></span>
    </label>
    {query.isError ? <p role="alert" className="mt-2 text-sm text-danger">{t("notification.settings.loadFailed")}</p> : update.isError ? <p role="alert" className="mt-2 text-sm text-danger">{t("notification.settings.failed")}</p> : null}
    {query.isError ? <button type="button" className="min-h-12 border border-border px-3 text-sm text-text" onClick={() => void query.refetch()}>{t("friends.retry")}</button> : null}
  </section>;
}
