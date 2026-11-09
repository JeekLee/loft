import { useId } from "react";
import { friendErrorKey, useFriendSettings, useUpdateFriendSettings } from "@/entities/friend";
import { useTranslation } from "@/shared/lib/i18n";
export function FriendSettingsSection() {
  const { t } = useTranslation();
  const query = useFriendSettings();
  const update = useUpdateFriendSettings();
  const id = useId();
  return <section className="border border-border bg-surface p-4">
    <label className="flex min-h-12 items-start gap-4">
      <span className="flex-1"><span className="text-base font-medium text-text">{t("friends.settings.label")}</span><span id={id} className="mt-1 block text-sm text-text-muted">{t("friends.settings.description")}</span></span>
      <span className="flex min-h-12 min-w-12 items-center justify-center"><input type="checkbox" role="switch" checked={query.data?.acceptsRequests ?? true} disabled={!query.data || update.isPending} aria-describedby={id} aria-label={t("friends.settings.label")} onChange={(event) => update.mutate({ acceptsRequests: event.target.checked })} className="size-5 accent-primary" /></span>
    </label>
    {query.isError || update.isError ? <p role="alert" className="mt-2 text-sm text-danger">{t(friendErrorKey(query.error ?? update.error))}</p> : null}
    {query.isError ? <button type="button" className="min-h-12 border border-border px-3 text-sm text-text" onClick={() => void query.refetch()}>{t("friends.retry")}</button> : null}
  </section>;
}
