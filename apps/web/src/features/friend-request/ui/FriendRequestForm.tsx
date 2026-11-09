import { useState } from "react";
import { friendErrorKey, useFriendMutations } from "@/entities/friend";
import { useTranslation } from "@/shared/lib/i18n";

export function FriendRequestForm() {
  const { t } = useTranslation();
  const [handle, setHandle] = useState("");
  const [result, setResult] = useState<{ handle: string; friends: boolean } | null>(null);
  const { request } = useFriendMutations();
  return <div className="border-b border-border p-3">
    <form className="flex items-end gap-2" onSubmit={(event) => {
      event.preventDefault();
      setResult(null);
      const submitted = handle.trim();
      request.mutate({ handle: submitted }, { onSuccess: (data) => setResult({ handle: submitted, friends: data.result === "FRIENDS" }) });
    }}>
      <label className="flex min-w-0 flex-1 flex-col gap-1 text-xs text-text-muted">{t("friends.request.label")}
        <input value={handle} onChange={(event) => setHandle(event.target.value)} placeholder={t("friends.request.placeholder")} className="min-h-12 min-w-0 border border-border bg-bg px-2 text-base text-text" />
      </label>
      <button type="submit" disabled={request.isPending} className="min-h-12 shrink-0 bg-primary px-3 text-sm font-semibold text-primary-on disabled:opacity-50">{t("friends.request.submit")}</button>
    </form>
    {request.isError ? <p role="alert" className="mt-2 text-xs text-danger">{t(friendErrorKey(request.error))}</p> : null}
    {result ? <p role="status" className="mt-2 text-xs text-live">{t(result.friends ? "friends.request.friends" : "friends.request.sent", { handle: result.handle })}</p> : null}
  </div>;
}
