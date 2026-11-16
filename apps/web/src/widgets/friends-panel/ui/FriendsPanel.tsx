import { useEffect, useLayoutEffect, useId, useRef, useState, type ReactNode } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { AvatarPreview, useAvatarManifest } from "@/entities/avatar";
import { moderationErrorKey, useBlockUser } from "@/entities/block";
import { type Friend, type FriendUser, friendErrorKey, useFriends, useFriendMutations, refreshFriends } from "@/entities/friend";
import { FriendRequestForm } from "@/features/friend-request";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { useMenuKeyboard } from "@/shared/ui/menu";
import { afterPhoneSheetClose } from "@/shared/ui/overlay";
import { Modal } from "@/shared/ui/modal";
import { usePanelOpen } from "@/shared/ui/panel-disclosure";

const control = "min-h-12 min-w-12 border border-border px-2 text-xs hover:border-primary disabled:opacity-50";
export function FriendsPanel({ onVisit = () => {}, now }: { onVisit?: (friend: Friend) => void; now: () => number }) {
  const { t } = useTranslation();
  const panelOpen = usePanelOpen();
  const query = useFriends(panelOpen);
  const [expanded, setExpanded] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const mutations = useFriendMutations();
  const block = useBlockUser(now);
  const client = useQueryClient();
  const requestsId = useId();
  const data = query.data;
  const fail = (error: unknown) => setError(t(friendErrorKey(error)));
  const groups = ["online", "offline"] as const;
  const online = data?.friends.filter((friend) => friend.presence.status !== "OFFLINE") ?? [];
  const offline = data?.friends.filter((friend) => friend.presence.status === "OFFLINE") ?? [];
  return <div className="h-full overflow-y-auto font-sans text-text">
    <FriendRequestForm />
    {query.isPending ? <p role="status" className="p-3 text-sm text-text-muted">{t("friends.loading")}</p> : null}
    {query.isError ? <div role="alert" className="p-3 text-sm text-danger">{t(friendErrorKey(query.error))}<button className={control} onClick={() => void query.refetch()}>{t("friends.retry")}</button></div> : null}
    {error ? <p role="alert" className="p-3 text-sm text-danger">{error}</p> : null}
    {data && data.received.length + data.sent.length > 0 ? <>
      <button type="button" aria-expanded={expanded} aria-controls={requestsId} onClick={() => setExpanded((value) => !value)} className="flex min-h-12 w-full items-center gap-2 border-b border-border bg-surface-raised px-3 text-left text-xs text-primary">
        <span>{t("friends.requests.summary", { received: data.received.length, sent: data.sent.length })}</span><span className="ml-auto shrink-0">{t(expanded ? "friends.requests.collapse" : "friends.requests.expand")}</span>
      </button>
      {expanded ? <div id={requestsId}>
        {data.received.length > 0 ? <RequestGroup title={t("friends.requests.received")}>{data.received.map(({ user }) => <li key={user.userId} className="flex items-center gap-2 border-b border-border px-3 py-1">
          <UserIdentity user={user} />
          <button type="button" disabled={mutations.decline.isPending} className={control} onClick={() => mutations.decline.mutate(user.userId, { onError: fail })}>{t("friends.requests.decline")}</button>
          <button type="button" disabled={mutations.accept.isPending} className={`${control} bg-primary font-semibold text-primary-on`} onClick={() => mutations.accept.mutate(user.userId, { onError: fail })}>{t("friends.requests.accept")}</button>
        </li>)}</RequestGroup> : null}
        {data.sent.length > 0 ? <RequestGroup title={t("friends.requests.sent")}>{data.sent.map(({ user }) => <li key={user.userId} className="flex items-center gap-2 border-b border-border px-3 py-1">
          <UserIdentity user={user} subtitle={t("friends.requests.waiting")} />
          <button type="button" disabled={mutations.cancel.isPending} className={control} onClick={() => mutations.cancel.mutate(user.userId, { onError: fail })}>{t("friends.requests.cancel")}</button>
        </li>)}</RequestGroup> : null}
      </div> : null}
    </> : null}
    {data?.friends.length === 0 ? <p className="p-4 text-sm text-text-muted">{t("friends.empty")}</p> : null}
    {groups.map((key) => { const friends = key === "online" ? online : offline; return friends.length > 0 ? <RequestGroup key={key} title={t(key === "online" ? "friends.online" : "friends.offline", { count: friends.length })}>
      {friends.map((friend) => <FriendRow key={friend.user.userId} friend={friend} onVisit={() => onVisit(friend)} onRemove={() => mutations.remove.mutate(friend.user.userId, { onError: fail })} onBlock={() => block.mutate({ userId: friend.user.userId, name: friend.user.nickname, tag: friend.user.tag }, { onSuccess: () => void refreshFriends(client), onError: (error) => setError(t(moderationErrorKey(error))) })} />)}
    </RequestGroup> : null; })}
  </div>;
}
function RequestGroup({ title, children }: { title: string; children: ReactNode }) {
  return <section aria-label={title}><h3 className="px-3 pb-1 pt-3 text-xs font-normal text-text-muted">{title}</h3><ul>{children}</ul></section>;
}
const avatarDirection = "down" as const;
function UserAvatar({ user, status }: { user: FriendUser; status?: Friend["presence"]["status"] }) {
  const { data: manifest } = useAvatarManifest();
  return <span aria-hidden="true" className="relative block size-8 shrink-0 bg-surface-raised">
    {manifest && user.avatar ? <AvatarPreview compact manifest={manifest} look={user.avatar} direction={avatarDirection} label={user.nickname} /> : null}
    {status && status !== "OFFLINE" ? <span className={`absolute bottom-0 right-0 size-3 border-2 border-surface ${status === "ONLINE" ? "bg-live" : "bg-warm"}`} /> : null}
  </span>;
}
function UserIdentity({ user, subtitle, status, live = false }: { user: FriendUser; subtitle?: string; status?: Friend["presence"]["status"]; live?: boolean }) {
  return <><UserAvatar user={user} status={status} /><span className="min-w-0 flex-1 text-left"><span className="block truncate text-sm">{user.nickname}<span className="text-text-muted">{`#${user.tag}`}</span></span>{subtitle ? <span data-friend-performing={live || undefined} className={`block truncate text-xs ${live ? "text-live" : "text-text-muted"}`}>{subtitle}</span> : null}</span></>;
}
function FriendRow({ friend, onVisit, onRemove, onBlock }: { friend: Friend; onVisit: () => void; onRemove: () => void; onBlock: () => void }) {
  const { t } = useTranslation();
  const phone = usePhoneLayout() !== "desktop";
  const [open, setOpen] = useState(false);
  const container = useRef<HTMLLIElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const id = useId();
  const keyboard = useMenuKeyboard({ open, setOpen, trigger, menu, enabled: !phone });
  const [dropUp, setDropUp] = useState(false);
  useLayoutEffect(() => {
    if (!open || phone || !menu.current || !trigger.current) { setDropUp(false); return; }
    let bottom = window.innerHeight, top = 0;
    for (let node = container.current?.parentElement; node; node = node.parentElement) {
      if (["auto", "scroll"].includes(getComputedStyle(node).overflowY)) { const rect = node.getBoundingClientRect(); bottom = rect.bottom; top = rect.top; break; }
    }
    const bounds = menu.current.getBoundingClientRect();
    setDropUp(bounds.bottom > bottom && trigger.current.getBoundingClientRect().top - bounds.height >= top);
  }, [open, phone]);
  const presence = friend.presence;
  const status = t(presence.status === "OFFLINE" ? "friends.status.offline" : presence.status === "AWAY" ? "friends.status.away" : "friends.status.online");
  // M22 R20a: a friend performing live in their own studio says where, in the live colour.
  const performing = presence.status !== "OFFLINE" ? presence.performing : null;
  const subtitle = performing ? t("friends.status.performing", { floor: performing.floor, slot: performing.slot }) : presence.status === "OFFLINE" || !presence.floor ? status : t("friends.status.location", { status, floor: presence.floor.number, studio: presence.studio ? ` ${presence.studio.name}${presence.studio.locked ? t("friends.status.locked") : ""}` : "" });
  const close = keyboard.close;
  useEffect(() => {
    if (!open || phone) return;
    const outside = (event: PointerEvent) => { if (!container.current?.contains(event.target as Node)) setOpen(false); };
    document.addEventListener("pointerdown", outside);
    return () => document.removeEventListener("pointerdown", outside);
  }, [open, phone]);
  const actions = <>
    {friend.studio ? <button type="button" role={phone ? undefined : "menuitem"} tabIndex={phone ? undefined : -1} className={`min-h-12 px-3 text-left text-sm ${phone ? "bg-primary font-semibold text-primary-on" : "text-text hover:bg-surface"}`} onClick={() => { if (phone) afterPhoneSheetClose(close, onVisit); else { close(); onVisit(); } }}>{t("friends.visitStudio")}</button> : null}
    <button type="button" role={phone ? undefined : "menuitem"} tabIndex={phone ? undefined : -1} className="min-h-12 px-3 text-left text-sm text-text hover:bg-surface" onClick={() => { close(); onRemove(); }}>{t("friends.remove")}</button>
    <button type="button" role={phone ? undefined : "menuitem"} tabIndex={phone ? undefined : -1} className="min-h-12 border-t border-border px-3 text-left text-sm text-danger hover:bg-surface" onClick={() => { close(); onBlock(); }}>{t("world.people.menu.block")}</button>
  </>;
  return <li ref={container} className="relative flex items-center gap-2 border-b border-border px-3 py-1">
    {phone ? <button type="button" className="flex min-h-12 min-w-0 flex-1 items-center gap-2" onClick={() => setOpen(true)}><UserIdentity user={friend.user} subtitle={subtitle} status={presence.status} live={!!performing} /></button> : <UserIdentity user={friend.user} subtitle={subtitle} status={presence.status} live={!!performing} />}
    {!phone && friend.studio ? <button type="button" className={`${control} border-primary text-primary`} onClick={onVisit}>{t("friends.visit")}</button> : null}
    <button ref={trigger} type="button" aria-label={t("world.people.menu.open", { name: friend.user.nickname })} aria-expanded={open} aria-haspopup={phone ? "dialog" : "menu"} aria-controls={open && !phone ? id : undefined} className={phone ? "flex size-12 shrink-0 items-center justify-center text-text-muted" : control} onClick={keyboard.onTriggerClick} onKeyDown={keyboard.onTriggerKeyDown}><svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true" className="size-5"><circle cx="5" cy="12" r="1.5"/><circle cx="12" cy="12" r="1.5"/><circle cx="19" cy="12" r="1.5"/></svg></button>
    {open && phone ? <Modal title={`${friend.user.nickname}#${friend.user.tag}`} phoneSheet hideCloseButton headerDetail={{ leading: <UserAvatar user={friend.user} />, subtitle, handle: true }} onClose={close}><div className="flex flex-col gap-2">{actions}</div></Modal> : null}
    {open && !phone ? <div id={id} ref={menu} role="menu" aria-label={t("world.people.menu.label", { name: friend.user.nickname })} className={`absolute right-0 ${dropUp ? "bottom-full" : "top-full"} z-10 flex min-w-48 flex-col border border-primary bg-surface-raised shadow-lg`} onKeyDown={keyboard.onMenuKeyDown}>{actions}</div> : null}
  </li>;
}
