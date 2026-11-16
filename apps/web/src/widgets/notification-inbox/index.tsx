import { useEffect, useId, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { acknowledgeNotificationVisit, subscribeNotificationPushes, notificationItems, notificationRelativeTime, notificationSentence, notificationsQueryKey, useNotifications, useReadNotifications, type NotificationItem } from "@/entities/notification";
import { refreshFriends, useFriendMutations } from "@/entities/friend";
import { useVisitPerformingFriend } from "@/features/friend-visit";
import { openMessages } from "@/features/game-shell";
import { features } from "@/shared/config/features";
import { useMyStudio } from "@/entities/studio";
import { useWorld, useWorldState } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { Modal } from "@/shared/ui/modal";
import { afterPhoneSheetClose } from "@/shared/ui/overlay";
import { buttonClass } from "@/shared/ui/button";
import { CountBadge } from "@/shared/ui/count-badge";
import { tokens } from "@/shared/ui/tokens";
import "./notification-inbox.css";

export function NotificationInbox({ onOpenFriends }: { onOpenFriends: () => void }) {
  const { t } = useTranslation();
  const query = useNotifications();
  const read = useReadNotifications();
  const client = useQueryClient();
  const openRef = useRef(false);
  const arrivals = useRef(new Set<string>());
  const [emphasis, setEmphasis] = useState(new Set<string>());
  const [open, setOpen] = useState(false);
  const phone = usePhoneLayout() !== "desktop";
  const root = useRef<HTMLDivElement>(null);
  const bell = useRef<HTMLButtonElement>(null);
  const dialog = useRef<HTMLElement>(null);
  const id = useId();
  const items = notificationItems(query.data).filter(shown);
  // The set is a snapshot of loaded ids at open. Push arrivals never enter it.
  const eligible = useRef(new Set<string>());
  const attempted = useRef(new Set<string>());

  const markLoaded = (ids: string[]) => {
    const unread = ids.filter(id => !attempted.current.has(id));
    unread.forEach(id => attempted.current.add(id));
    if (unread.length) {
      setEmphasis(previous => new Set([...previous, ...unread]));
      read.mutate(unread);
    }
  };
  const toggle = () => {
    if (!open) {
      eligible.current = new Set(items.filter(i => !i.read).map(i => i.id));
      attempted.current = new Set();
      arrivals.current = new Set();
      setEmphasis(new Set());
      markLoaded([...eligible.current]);
    }
    openRef.current = !open;
    setOpen(!open);
  };
  const markRef = useRef(markLoaded);
  markRef.current = markLoaded;
  useEffect(() => {
    const offPush = subscribeNotificationPushes(client, items => {
      if (!openRef.current) return;
      const unread = items.filter(item => !item.read);
      for (const item of unread) if (!attempted.current.has(item.id)) arrivals.current.add(item.id);
      if (unread.length) setEmphasis(previous => new Set([...previous, ...unread.map(item => item.id)]));
    });
    const offFetch = client.getQueryCache().subscribe(event => {
      if (!openRef.current || event.type !== "updated" || event.query.queryKey.length !== notificationsQueryKey.length || event.query.queryKey.some((key: unknown, index: number) => key !== notificationsQueryKey[index]) || event.action.type !== "success" || event.action.manual) return;
      const data = event.query.state.data as typeof query.data;
      markRef.current(notificationItems(data).filter(shown).filter(item => !item.read && !arrivals.current.has(item.id)).map(item => item.id));
    });
    return () => { offPush(); offFetch(); };
  }, [client]);
  useEffect(() => {
    if (!open || phone) return;
    dialog.current?.focus();
    const outside = (event: PointerEvent) => { if (!root.current?.contains(event.target as Node)) { openRef.current = false; setOpen(false); } };
    const escape = (event: KeyboardEvent) => { if (event.key === "Escape") { event.stopPropagation(); openRef.current = false; setOpen(false); bell.current?.focus(); } };
    document.addEventListener("pointerdown", outside);
    document.addEventListener("keydown", escape);
    return () => { document.removeEventListener("pointerdown", outside); document.removeEventListener("keydown", escape); };
  }, [open, phone]);
  const close = () => { openRef.current = false; setOpen(false); bell.current?.focus(); };
  const content = <>
    {read.isError || query.isError ? <p role="alert" className="px-4 py-3 text-sm text-danger">{t("notification.loadFailed")}</p> : null}
    <div className="min-h-0 overflow-y-auto" style={{ maxHeight: tokens.layout.notification.maxHeight }} onScroll={event => {
      const target = event.currentTarget;
      if (target.scrollHeight - target.scrollTop - target.clientHeight < parseFloat(tokens.spacing[12]) && query.hasNextPage && !query.isFetchingNextPage) void query.fetchNextPage();
    }}>
      {items.length ? <ul>{items.map(item => <NotificationRow key={item.id} item={item} emphasized={emphasis.has(item.id)} onClose={close} onOpenFriends={onOpenFriends} />)}</ul> : <p className="px-4 py-16 text-center text-sm text-text-muted">{t(query.isPending ? "notification.loading" : "notification.empty")}</p>}
    </div>
  </>;
  return <div ref={root} className="notification-inbox relative">
    <button ref={bell} type="button" aria-label={t("notification.badge", { count: query.data?.pages[0]?.unreadCount ?? 0 })} aria-expanded={open} aria-controls={open ? id : undefined} onClick={toggle} className={`relative flex size-12 items-center justify-center border bg-surface text-text hover:border-primary ${open ? "border-primary" : "border-border"}`}>
      <svg aria-hidden="true" className="size-5" viewBox="0 0 10 10" shapeRendering="crispEdges" fill="currentColor"><path d="M4 0h2v1H4zM3 1h4v1H3zM2 2h6v4H2zM1 6h8v1H1zM0 7h10v1H0zM4 8h2v2H4z" /></svg>
      <CountBadge count={query.data?.pages[0]?.unreadCount ?? 0} />
    </button>
    {open ? phone ? <Modal title={t("notification.title")} onClose={close} phoneSheet closeInHeader headerDetail={{ leading: null, subtitle: t("notification.retention"), handle: true }}><div id={id}>{content}</div></Modal> : <section ref={dialog} id={id} tabIndex={-1} role="dialog" aria-label={t("notification.title")} className="absolute right-0 top-full mt-2 border border-border border-t-primary bg-surface-raised text-text outline-none" style={{ width: tokens.layout.notification.width, maxWidth: `calc(100vw - ${tokens.spacing[6]})`, boxShadow: tokens.shadow.floating }}>
      <header className="flex min-h-12 items-center justify-between gap-2 border-b border-border px-4"><h2 className="font-semibold">{t("notification.title")}</h2><span className="text-xs text-text-muted">{t("notification.retention")}</span></header>{content}
    </section> : null}
  </div>;
}

// M22 R4: with the messages flag off the server creates no message items; never show (or mark read) one anyway.
const shown = (item: NotificationItem): boolean => features.messages || item.kind !== "MESSAGE_RECEIVED";
const icons = { STUDIO_APPROVED: "M1 5h2v2h2V5h2V3h2V1H7v2H5v2H3V3H1z", STUDIO_REJECTED: "M1 1h2v2h2V1h2v2H5v2h2v2H5V5H3v2H1V5h2V3H1z", STUDIO_REVOKED: "M3 0h2v5H3zM3 7h2v2H3z", FRIEND_REQUEST_RECEIVED: "M3 0h2v3h3v2H5v3H3V5H0V3h3z", FRIEND_REQUEST_ACCEPTED: "M0 1h3v1h2V1h3v4H6v2H5v1H3V7H2V5H0z", FRIEND_PERFORM_STARTED: "M5 0h4v2H7v6H6V9H2V6h3z", MESSAGE_RECEIVED: "M0 2h10v1H0zM0 3h1v5H0zM9 3h1v5H9zM0 8h10v1H0zM1 3h1v1H1zM2 4h2v1H2zM4 5h2v1H4zM6 4h2v1H6zM8 3h1v1H8z" };
const colors = { STUDIO_APPROVED: "text-live", STUDIO_REJECTED: "text-danger", STUDIO_REVOKED: "text-warm", FRIEND_REQUEST_RECEIVED: "text-primary", FRIEND_REQUEST_ACCEPTED: "text-accent", FRIEND_PERFORM_STARTED: "text-live", MESSAGE_RECEIVED: "text-message" };
function NotificationRow({ item, emphasized, onClose, onOpenFriends }: { item: NotificationItem; emphasized: boolean; onClose: () => void; onOpenFriends: () => void }) {
  const { t } = useTranslation();
  const read = useReadNotifications();
  const unreadLook = !item.read || emphasized;
  const world = useWorld();
  const currentStudio = useWorldState(s => s.studio?.studioId);
  const mine = useMyStudio().data?.studio;
  const client = useQueryClient();
  const mutations = useFriendMutations();
  const visitFriend = useVisitPerformingFriend();
  const [expanded, setExpanded] = useState(false);
  const [optimistic, setOptimistic] = useState<{ source: NotificationItem; state: "ACCEPTED" | "DECLINED" } | null>(null);
  const state = optimistic !== null && optimistic.source.friendRequest?.state === item.friendRequest?.state ? optimistic.state : item.friendRequest?.state;
  const actorActive = item.actor?.displayName != null;
  const pending = mutations.accept.isPending || mutations.decline.isPending;
  const canVisit = item.kind === "STUDIO_APPROVED" && item.studio?.floor != null && item.studio.slot != null && mine && mine.id !== currentStudio;
  const decide = (accept: boolean) => {
    if (!item.actor || pending) return;
    setOptimistic({ source: item, state: accept ? "ACCEPTED" : "DECLINED" });
    (accept ? mutations.accept : mutations.decline).mutate(item.actor.userId, { onError: () => {
      // Disable the stale buttons while REST resolves the authoritative final state.
      void Promise.all([client.refetchQueries({ queryKey: notificationsQueryKey }), refreshFriends(client)]).finally(() => setOptimistic(null));
    } });
  };
  const sentence = notificationSentence(item);
  const name = item.actor?.displayName ?? t("notification.deletedActor");
  const strongText = item.actor ? name : item.studio?.floor != null && item.studio.slot != null ? t("notification.location", { floor: item.studio.floor, slot: item.studio.slot }) : "";
  const index = strongText ? sentence.indexOf(strongText) : -1;
  const performEnded = item.kind === "FRIEND_PERFORM_STARTED" && item.perform?.live === false;
  const messageCount = item.kind === "MESSAGE_RECEIVED" && item.message && item.message.count >= 2 ? item.message.count : null;
  const text = <>{index < 0 ? sentence : <>{sentence.slice(0, index)}<strong className="font-semibold">{strongText}</strong>{sentence.slice(index + strongText.length)}</>}{performEnded ? <span className="text-text-muted">{` ${t("notification.performEnded")}`}</span> : null}{messageCount ? <span className="text-text-muted">{` ${t("notification.messageCount", { count: messageCount })}`}</span> : null}</>;
  // R15/R30: one plain-text line; a deleted sender's preview is blank (no line) and the conversation is gone (no button).
  const messagePreview = item.kind === "MESSAGE_RECEIVED" && item.message?.preview ? item.message.preview : null;
  const messageConversation = item.kind === "MESSAGE_RECEIVED" && actorActive ? item.message?.conversationId ?? null : null;
  const perform = item.kind === "FRIEND_PERFORM_STARTED" && item.perform?.live && item.actor?.displayName != null ? { actor: { userId: item.actor.userId, displayName: item.actor.displayName }, floor: item.perform.floor } : null;
  return <li data-notification-id={item.id} data-unread={unreadLook || undefined} className={`notification-row wrap-anywhere flex gap-2.5 border-b border-border px-3 py-3 text-sm ${!unreadLook ? "text-text-muted" : "bg-primary/10 text-text"}`} style={{ wordBreak: "keep-all" }}>
    <span aria-hidden="true" className={`mt-3 size-2 shrink-0 ${!unreadLook ? "" : "bg-primary"}`} />
    <span aria-hidden="true" className={`flex size-8 shrink-0 items-center justify-center border border-current bg-bg ${colors[item.kind]}`}><svg className="size-4" viewBox="0 0 10 10" fill="currentColor" shapeRendering="crispEdges"><path d={icons[item.kind]} /></svg></span>
    <div className="flex min-w-0 flex-1 flex-col gap-1">
      {item.kind === "FRIEND_REQUEST_ACCEPTED" && actorActive ? <button type="button" className="min-h-8 text-left hover:text-primary" onClick={() => { onClose(); onOpenFriends(); }}>{text}</button> : <p>{text}</p>}
      {messagePreview ? <p data-message-preview className="truncate text-text-muted" style={{ wordBreak: "normal" }}>{t("notification.messagePreview", { preview: messagePreview })}</p> : null}
      {messageConversation ? <button type="button" className="inline-flex min-h-8 items-center self-start border border-primary px-3 text-sm text-primary hover:bg-primary/10" onClick={() => afterPhoneSheetClose(onClose, () => openMessages({ conversationId: messageConversation }))}>{t("notification.messageRead")}</button> : null}
      {perform ? <button type="button" className="inline-flex min-h-8 items-center self-start border border-live px-3 text-sm text-live hover:bg-live/10" onClick={() => { visitFriend(perform.actor, perform.floor); onClose(); }}>{t("notification.performVisit")}</button> : null}
      {canVisit ? <button type="button" className={`${buttonClass("secondary")} min-h-8 self-start`} onClick={() => { acknowledgeNotificationVisit(() => world.visitOwnStudio(), () => read.mutate([item.id])); onClose(); }}>{t("notification.visit")}</button> : null}
      {item.kind === "STUDIO_REJECTED" || item.kind === "STUDIO_REVOKED" ? <>
        <button type="button" aria-expanded={expanded} className="min-h-8 self-start text-primary" onClick={() => setExpanded(!expanded)}>{t("notification.reason")}<svg aria-hidden="true" className="ml-1 inline size-3" viewBox="0 0 10 10" fill="none" stroke="currentColor"><path d={expanded ? "m2 7 3-3 3 3" : "m2 3 3 3 3-3"} /></svg></button>
        {expanded ? <p className="whitespace-pre-wrap border border-border bg-bg p-3 text-text-muted">{item.studio?.reason}</p> : null}
      </> : null}
      {item.kind === "FRIEND_REQUEST_RECEIVED" && actorActive ? state === "PENDING" ? <div className="flex gap-2"><button type="button" disabled={pending} className={`${buttonClass("primary")} min-h-8`} onClick={() => decide(true)}>{t("notification.accept")}</button><button type="button" disabled={pending} className={`${buttonClass("secondary")} min-h-8`} onClick={() => decide(false)}>{t("notification.decline")}</button></div> : state ? <p className="text-text-muted">{t(`notification.state.${state}`)}</p> : null : null}
      <time dateTime={item.createdAt} className="text-xs text-text-muted">{notificationRelativeTime(item.createdAt, world.now)}</time>
    </div>
  </li>;
}
