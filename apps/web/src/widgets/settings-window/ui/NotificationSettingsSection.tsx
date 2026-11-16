import { useId } from "react";
import { useNotificationPreferences, useUpdateNotificationPreferences } from "@/entities/notification";
import { useMessageSettings, useUpdateMessageSettings, type MessageReceive } from "@/entities/message";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { tokens } from "@/shared/ui/tokens";

/** Settings › 알림 (mockup ⑥): the friend studio perform alert switch (perform) and 쪽지 받기 (messages, R20b). */
export function NotificationSettingsSection() {
  return <section className="flex flex-col border border-border bg-surface px-4 [&>*+*]:border-t [&>*+*]:border-border">
    {features.perform ? <FriendPerformSetting /> : null}
    {features.messages ? <MessageReceiveSetting /> : null}
  </section>;
}

function FriendPerformSetting() {
  const { t } = useTranslation();
  const query = useNotificationPreferences();
  const update = useUpdateNotificationPreferences();
  const id = useId();
  return <div className="py-4">
    <label className="flex min-h-12 items-start gap-4">
      <span className="flex-1" style={{ wordBreak: "keep-all" }}><span className="text-base font-medium text-text">{t("notification.settings.friendPerform")}</span><span id={id} className="mt-1 block text-sm text-text-muted">{t("notification.settings.friendPerformHelp")}</span></span>
      <span className="flex min-h-12 min-w-12 items-center justify-center"><input type="checkbox" role="switch" checked={query.data?.friendPerform ?? true} disabled={!query.data || update.isPending} aria-describedby={id} aria-label={t("notification.settings.friendPerform")} onChange={(event) => update.mutate({ friendPerform: event.target.checked })} className="size-5 accent-primary" /></span>
    </label>
    {query.isError ? <p role="alert" className="mt-2 text-sm text-danger">{t("notification.settings.loadFailed")}</p> : update.isError ? <p role="alert" className="mt-2 text-sm text-danger">{t("notification.settings.failed")}</p> : null}
    {query.isError ? <button type="button" className="min-h-12 border border-border px-3 text-sm text-text" onClick={() => void query.refetch()}>{t("friends.retry")}</button> : null}
  </div>;
}

const receiveChoices: readonly MessageReceive[] = ["EVERYONE", "FRIENDS", "NOBODY"];

/**
 * 쪽지 받기: native radios sharing one name (the browser moves the choice with the arrow keys and Tab enters the group
 * once), drawn as the mockup's segmented buttons. Each choice saves at once, optimistic with rollback.
 */
function MessageReceiveSetting() {
  const { t } = useTranslation();
  const query = useMessageSettings();
  const update = useUpdateMessageSettings();
  const id = useId();
  const current = query.data?.receive ?? "EVERYONE";
  return <div className="py-4" style={{ wordBreak: "keep-all" }}>
    <span id={`${id}-label`} className="block text-base font-medium text-text">{t("message.settings.receive")}</span>
    <span id={`${id}-help`} className="mt-1 block text-sm text-text-muted">{t("message.settings.receiveHelp")}</span>
    <div role="radiogroup" aria-labelledby={`${id}-label`} aria-describedby={`${id}-help`} className="mt-3 flex flex-wrap gap-2">
      {receiveChoices.map(choice => <label key={choice} style={{ minHeight: tokens.target.windowControl }} className={`flex cursor-pointer items-center border px-4 text-sm has-[:focus-visible]:outline has-[:focus-visible]:outline-2 has-[:focus-visible]:outline-offset-2 has-[:focus-visible]:outline-primary has-[:disabled]:cursor-default ${current === choice ? "border-primary bg-surface-raised text-text" : "border-border text-text-muted hover:border-primary"}`}>
        <input type="radio" name={`${id}-receive`} value={choice} checked={current === choice} disabled={!query.data} onChange={() => update.mutate({ receive: choice })} className="sr-only" />
        {t(`message.settings.${choice}`)}
      </label>)}
    </div>
    {query.isError ? <p role="alert" className="mt-2 text-sm text-danger">{t("message.settings.loadFailed")}</p> : update.isError ? <p role="alert" className="mt-2 text-sm text-danger">{t("message.settings.failed")}</p> : null}
    {query.isError ? <button type="button" className="mt-2 min-h-12 border border-border px-3 text-sm text-text" onClick={() => void query.refetch()}>{t("friends.retry")}</button> : null}
  </div>;
}
