import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useId, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { moderationErrorKey, useBlockUser, useIsBlocked } from "@/entities/block";
import { friendErrorKey, refreshFriends, useFriendMutations, useFriendRelationship } from "@/entities/friend";
import {
  conversationItems, conversationsQueryKey, messageTime, threadMessages, useConversations, useConversationWith, useMarkThreadRead, useThread,
  type ConversationSummary, type Counterpart, type MessageItem, type RecipientCounterpart,
} from "@/entities/message";
import { notificationRelativeTime } from "@/entities/notification";
import { useWorld, useWorldState } from "@/entities/world";
import { closeMessages, openMessages, showMessageList, useMessagesWindow } from "@/features/game-shell";
import { openReport } from "@/features/report-user";
import { Composer, NewMessageDialog } from "@/features/send-message";
import { useTranslation } from "@/shared/lib/i18n";
import { usePhoneLayout } from "@/shared/lib/media";
import { buttonClass } from "@/shared/ui/button";
import { CloseIcon } from "@/shared/ui/icons";
import { useMenuKeyboard } from "@/shared/ui/menu";
import { OverlayPanel } from "@/shared/ui/overlay-panel";
import { showToast } from "@/shared/ui/toast";
import { tokens } from "@/shared/ui/tokens";
import { features } from "@/shared/config/features";
import { GatheringInviteCard } from "./GatheringInviteCard";
import "./messages-window.css";

/** Mounted once by the home page; opens from the ✉ button, the avatar popover, the people ⋯ menu or the inbox. */
export function MessagesWindow() {
  const state = useMessagesWindow();
  return state.open ? <MessagesFrame conversationId={state.conversationId} userId={state.userId} /> : null;
}

function MessagesFrame({ conversationId, userId }: { conversationId: string | null; userId: string | null }) {
  const { t } = useTranslation();
  const phone = usePhoneLayout() !== "desktop";
  const titleId = useId();
  const [composing, setComposing] = useState(false);
  const withUser = useConversationWith(conversationId ? null : userId);
  // A person without a conversation yet: an empty thread until the first send creates one (R10).
  const selectedId = conversationId ?? withUser.data?.conversation?.id ?? null;
  const person = conversationId ? null : withUser.data?.counterpart ?? null;
  const threadOpen = selectedId !== null || person !== null || (userId !== null && withUser.isPending);
  const closeButton = <button type="button" onClick={closeMessages} aria-label={t("message.close")}
    className="flex min-h-12 min-w-12 shrink-0 items-center justify-center gap-2 border border-border px-3 text-sm text-text hover:border-primary">
    <CloseIcon />{phone ? null : <kbd className="font-sans text-xs text-text-muted">{t("common.escapeKey")}</kbd>}
  </button>;
  const newButton = <button type="button" onClick={() => setComposing(true)} className={`${buttonClass("primary")} min-h-12 shrink-0 px-4`}>{t("message.new")}</button>;
  const thread = <ThreadPane key={selectedId ?? userId ?? "none"} conversationId={selectedId} person={person} loading={userId !== null && withUser.isPending}
    failed={withUser.isError} phone={phone} covered={composing} closeButton={closeButton} />;
  return <>
    <OverlayPanel labelledBy={titleId} width={tokens.layout.messages.width} height={tokens.layout.messages.height} onClose={closeMessages}>
      {phone && threadOpen ? <h2 id={titleId} className="sr-only">{t("message.title")}</h2> : <header className={`flex shrink-0 items-center gap-3 border-b border-border ${phone ? "min-h-16 px-3" : "min-h-16 px-6"}`}>
        <h2 id={titleId} className="text-xl font-semibold">{t("message.title")}</h2>
        {phone ? null : <span className="text-xs text-text-muted">{t("message.retention")}</span>}
        <div className="ml-auto flex items-center gap-2">{newButton}{closeButton}</div>
      </header>}
      <div className="flex min-h-0 flex-1">
        {!phone || !threadOpen ? <ConversationList selectedId={selectedId} phone={phone} /> : null}
        {!phone || threadOpen ? thread : null}
      </div>
    </OverlayPanel>
    {composing ? <NewMessageDialog onClose={() => setComposing(false)} onSent={id => { setComposing(false); openMessages({ conversationId: id }); }} /> : null}
  </>;
}

function ConversationList({ selectedId, phone }: { selectedId: string | null; phone: boolean }) {
  const { t } = useTranslation();
  const world = useWorld();
  const query = useConversations();
  const items = conversationItems(query.data);
  return <div className={`flex min-h-0 flex-col overflow-y-auto ${phone ? "flex-1" : "shrink-0 border-r border-border"}`} style={phone ? undefined : { width: tokens.layout.messages.list }}
    onScroll={event => {
      const target = event.currentTarget;
      if (target.scrollHeight - target.scrollTop - target.clientHeight < parseFloat(tokens.spacing[12]) && query.hasNextPage && !query.isFetchingNextPage) void query.fetchNextPage();
    }}>
    {query.isError ? <p role="alert" className="px-4 py-3 text-sm text-danger">{t("message.loadFailed")}</p> : null}
    {items.length ? <ul aria-label={t("message.list")}>
      {items.map(item => <ConversationRow key={item.id} item={item} selected={item.id === selectedId} now={world.now} />)}
    </ul> : query.isError ? null : <p className="px-4 py-16 text-center text-sm text-text-muted">{t(query.isPending ? "message.loading" : "message.empty")}</p>}
  </div>;
}

/** R13: a deleted account has no name; the existing "탈퇴한 사용자" stands in. */
const displayName = (counterpart: Counterpart | undefined | null, deleted: string): string =>
  !counterpart || counterpart.deleted || !counterpart.displayName ? deleted : counterpart.displayName;

function ConversationRow({ item, selected, now }: { item: ConversationSummary; selected: boolean; now: () => number }) {
  const { t } = useTranslation();
  const unread = item.unreadCount > 0;
  const name = displayName(item.counterpart, t("message.deletedName"));
  return <li className="border-b border-border">
    <button type="button" aria-current={selected || undefined} data-conversation-id={item.id} onClick={() => openMessages({ conversationId: item.id })}
      className={`flex w-full items-center gap-3 border-l-2 px-3 text-left hover:bg-surface-raised min-h-16 ${selected ? "border-l-primary bg-surface-raised" : "border-l-transparent"}`}>
      <span aria-hidden="true" className="size-8 shrink-0 border border-border bg-bg" />
      <span className="flex min-w-0 flex-1 flex-col gap-1 py-2">
        <span className="flex min-w-0 items-center gap-2 text-sm">
          <span className={`min-w-0 truncate ${unread ? "font-semibold" : ""}`}>{name}</span>
          {!item.counterpart.friend && !item.counterpart.deleted ? <span className="shrink-0 border border-border px-1 text-xs text-text-muted">{t("message.notFriend")}</span> : null}
          {item.lastMessage ? <time dateTime={item.lastMessage.createdAt} className="ml-auto shrink-0 text-xs text-text-muted">{notificationRelativeTime(item.lastMessage.createdAt, now)}</time> : null}
        </span>
        <span className="flex min-w-0 items-center gap-2 text-xs">
          <span className={`min-w-0 flex-1 truncate ${unread ? "text-text" : "text-text-muted"}`}>{item.lastMessage?.preview ?? ""}</span>
          {unread ? <span className="flex h-5 min-w-5 shrink-0 items-center justify-center bg-accent px-1 text-xs font-semibold text-primary-on"><span aria-hidden="true">{item.unreadCount}</span><span className="sr-only">{t("message.unread", { count: item.unreadCount })}</span></span> : null}
        </span>
      </span>
    </button>
  </li>;
}

/** "1F 홀 · 온라인" when known: the same floor or studio from the world, else a friend's presence (mockup ⑤). */
function usePlace(counterpart: Counterpart | null): string | null {
  const { t } = useTranslation();
  const here = useWorldState(s => (counterpart ? s.people[counterpart.userId] !== undefined : false));
  const floor = useWorldState(s => s.floor?.number);
  const studio = useWorldState(s => s.studio?.name);
  const { friend } = useFriendRelationship(counterpart?.userId ?? "");
  if (!counterpart || counterpart.deleted) return null;
  const label = (number: number, room: string | undefined) => `${number}F${room ? ` ${room}` : number === 1 ? ` ${t("message.hall")}` : ""}`;
  if (here && floor !== undefined) return t("message.headerPlace", { place: label(floor, studio), status: t("message.online") });
  const presence = friend?.presence;
  if (presence && presence.status !== "OFFLINE" && presence.floor) return t("message.headerPlace", { place: label(presence.floor.number, presence.studio?.name), status: t("message.online") });
  return null;
}

function ThreadPane({ conversationId, person, loading, failed, phone, covered, closeButton }: {
  conversationId: string | null; person: RecipientCounterpart | null; loading: boolean; failed: boolean; phone: boolean; covered: boolean; closeButton: ReactNode;
}) {
  const { t } = useTranslation();
  const world = useWorld();
  const query = useThread(conversationId);
  const list = useConversations();
  const summary = query.data?.pages[0]?.conversation ?? conversationItems(list.data).find(item => item.id === conversationId) ?? null;
  const counterpart = summary?.counterpart ?? person;
  // M5: the 새 쪽지 dialog (also modal) covers the thread: nothing arriving then is seen.
  useMarkThreadRead(conversationId, conversationId !== null && !covered);
  const place = usePlace(counterpart);
  if (!counterpart) {
    return <section className="flex min-w-0 flex-1 flex-col">
      {phone ? <PhoneThreadHeader name={null} closeButton={closeButton} /> : null}
      {failed ? <p role="alert" className="px-4 py-3 text-sm text-danger">{t("message.loadFailed")}</p> : loading || (conversationId && query.isPending) ? <p className="px-4 py-16 text-center text-sm text-text-muted">{t("message.loading")}</p> : null}
    </section>;
  }
  const name = displayName(counterpart, t("message.deletedName"));
  return <section aria-label={name} className="flex min-w-0 flex-1 flex-col">
    {phone ? <PhoneThreadHeader name={name} closeButton={closeButton} /> : <div className="flex min-h-16 shrink-0 items-center gap-3 border-b border-border px-5">
      <b className="text-base">{name}</b>
      {place ? <span className="text-xs text-live">{place}</span> : null}
    </div>}
    {!counterpart.deleted && !counterpart.friend ? <NonFriendBar counterpart={counterpart} name={name} newestReceived={threadMessages(query.data).find(message => message.senderId === counterpart.userId) ?? null} /> : null}
    {counterpart.deleted
      ? <p className="flex flex-1 items-center justify-center px-6 text-center text-sm text-text-muted" style={{ wordBreak: "keep-all" }}>{t("message.tombstone")}</p>
      : <Bubbles conversationId={conversationId} counterpart={counterpart} name={name} phone={phone} now={world.now} />}
    {counterpart.deleted ? null : <Composer key={counterpart.userId} recipientId={counterpart.userId} reach={summary ?? person} />}
  </section>;
}

function PhoneThreadHeader({ name, closeButton }: { name: string | null; closeButton: ReactNode }) {
  const { t } = useTranslation();
  return <div className="flex min-h-16 shrink-0 items-center gap-2 border-b border-border px-3">
    <button type="button" onClick={showMessageList} aria-label={t("message.back")} className="flex min-h-12 min-w-12 items-center justify-center border border-border text-lg">‹</button>
    {name ? <b className="min-w-0 truncate text-base">{name}</b> : null}
    <div className="ml-auto">{closeButton}</div>
  </div>;
}

/** R26: the existing report dialog, in its message mode: the sender is the person, the text is quoted (R36). */
const reportMessage = (message: MessageItem, name: string) =>
  openReport({ kind: "MESSAGE", messageId: message.id, userId: message.senderId, name, body: message.body });

/**
 * ⑨: 친구 신청, 차단 and 신고 reuse the existing friend, block and report flows. 신고 reports the newest received message
 * among those loaded (disabled when there is none); a single message is reported from its bubble's ⋯ menu.
 */
function NonFriendBar({ counterpart, name, newestReceived }: { counterpart: Counterpart; name: string; newestReceived: MessageItem | null }) {
  const { t } = useTranslation();
  const world = useWorld();
  const client = useQueryClient();
  const { relation } = useFriendRelationship(counterpart.userId);
  const mutations = useFriendMutations();
  const blocked = useIsBlocked(counterpart.userId);
  const block = useBlockUser(world.now);
  if (relation === "friend") return null;
  const small = "min-h-12 border border-border px-3 text-xs hover:border-primary disabled:opacity-60";
  return <div className="flex shrink-0 flex-wrap items-center gap-2 border-b border-border bg-bg px-3 py-2">
    <span className="min-w-0 flex-1 text-xs text-text-muted" style={{ wordBreak: "keep-all" }}>{t("message.nonFriendBar")}</span>
    {relation === "received"
      ? <button type="button" className={`${small} text-text`} onClick={() => void mutations.accept.mutateAsync(counterpart.userId).catch(error => showToast(t(friendErrorKey(error)), "error"))}>{t("friends.requests.accept")}</button>
      : <button type="button" className={`${small} text-text`} disabled={relation === "sent" || mutations.request.isPending}
        onClick={() => void mutations.request.mutateAsync({ userId: counterpart.userId }).catch(error => showToast(t(friendErrorKey(error)), "error"))}>{t(relation === "sent" ? "message.friendRequestSent" : "message.friendRequest")}</button>}
    {blocked ? null : <button type="button" className={`${small} text-text-muted`} disabled={block.isPending} onClick={() => {
      void block.mutateAsync({ userId: counterpart.userId, name: counterpart.displayName ?? "", tag: counterpart.tag ?? "" })
        .then(() => Promise.all([refreshFriends(client), client.invalidateQueries({ queryKey: conversationsQueryKey })]))
        .catch(error => showToast(t(moderationErrorKey(error)), "error"));
    }}>{t("message.block")}</button>}
    <button type="button" className={`${small} text-text-muted`} disabled={newestReceived === null}
      onClick={() => { if (newestReceived !== null) reportMessage(newestReceived, name); }}>{t("message.report")}</button>
  </div>;
}

/** Oldest at the top; scrolling up loads older pages without moving what is on screen; new messages stick to the bottom. */
function Bubbles({ conversationId, counterpart, name, phone, now }: { conversationId: string | null; counterpart: Counterpart; name: string; phone: boolean; now: () => number }) {
  const { t } = useTranslation();
  const query = useThread(conversationId);
  const scroller = useRef<HTMLDivElement>(null);
  const content = useRef<HTMLDivElement>(null);
  const reading = useRef<{ id: string; top: number } | null>(null);
  const rememberReading = () => {
    const el = scroller.current;
    if (!el) return;
    const viewport = el.getBoundingClientRect();
    const rows = Array.from(el.querySelectorAll<HTMLElement>('[data-message-id]'));
    // Preserve the last fully visible message: it stays put when an earlier card grows or shrinks.
    const row = rows.findLast(row => { const box = row.getBoundingClientRect(); return box.top >= viewport.top && box.bottom <= viewport.bottom; }) ?? rows.find(row => row.getBoundingClientRect().bottom > viewport.top);
    reading.current = row ? { id: row.dataset.messageId!, top: row.getBoundingClientRect().top } : null;
  };
  const messages = threadMessages(query.data).slice().reverse();
  const readUpTo = query.data?.pages[0]?.counterpartReadUpTo ?? null;
  const anchor = useRef<{ first: string | null; last: string | null; height: number; bottom: boolean }>({ first: null, last: null, height: 0, bottom: true });
  const first = messages[0]?.id ?? null, last = messages.at(-1)?.id ?? null;
  const newestOwn = messages.at(-1)?.senderId !== undefined && messages.at(-1)?.senderId !== counterpart.userId;
  // R34: "읽음" once, under the newest of my messages the counterpart has read.
  const readMark = readUpTo === null ? null : messages.findLast(message => message.senderId !== counterpart.userId && message.id <= readUpTo)?.id ?? null;
  useLayoutEffect(() => {
    const el = scroller.current;
    if (!el) return;
    const previous = anchor.current;
    if (previous.last !== null && previous.first !== first && previous.last === last) el.scrollTop += el.scrollHeight - previous.height;
    // M1: a new message follows the bottom only if I was there (or it is mine); reading history is never interrupted.
    else if (previous.last === null || previous.bottom || (previous.last !== last && newestOwn)) el.scrollTop = el.scrollHeight;
    anchor.current = { first, last, height: el.scrollHeight, bottom: el.scrollHeight - el.scrollTop - el.clientHeight < 8 };
    rememberReading();
  }, [first, last, newestOwn]);
  useEffect(() => {
    const el = scroller.current, list = content.current;
    if (!el || !list || typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(() => {
      if (anchor.current.bottom) el.scrollTop = el.scrollHeight;
      else if (reading.current) {
        const saved = reading.current;
        const row = Array.from(list.querySelectorAll<HTMLElement>('[data-message-id]')).find(row => row.dataset.messageId === saved.id);
        if (row) el.scrollTop += row.getBoundingClientRect().top - saved.top;
      }
      anchor.current = { ...anchor.current, height: el.scrollHeight, bottom: el.scrollHeight - el.scrollTop - el.clientHeight < 8 };
      rememberReading();
    });
    observer.observe(list);
    observer.observe(el);
    return () => observer.disconnect();
  }, []);
  const menuOrdinals = new Map<string, number>();
  return <div ref={scroller} data-message-thread className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto px-5 py-4"
    onScroll={event => {
      const el = event.currentTarget;
      // A shrink can clamp scrollTop before ResizeObserver runs. Keep the pre-resize reading
      // anchor in that case, rather than treating the browser's clamp as a user scroll.
      if (el.scrollHeight === anchor.current.height) {
        anchor.current = { ...anchor.current, bottom: el.scrollHeight - el.scrollTop - el.clientHeight < 8 };
        rememberReading();
      }
      if (el.scrollTop < parseFloat(tokens.spacing[12]) && query.hasNextPage && !query.isFetchingNextPage) void query.fetchNextPage();
    }}>
    {query.isError ? <p role="alert" className="text-sm text-danger">{t("message.loadFailed")}</p> : null}
    {query.isFetchingNextPage ? <p className="text-center text-xs text-text-muted">{t("message.loadingOlder")}</p> : null}
    <div ref={content} className="mt-auto flex shrink-0 flex-col gap-3">
    {messages.map(message => {
      const own = message.senderId !== counterpart.userId;
      const time = messageTime(message.createdAt, now);
      // FWW review M2: the ⋯ is named by its minute; later received bubbles in the same minute get an ordinal.
      const ordinal = own ? 1 : (menuOrdinals.get(time) ?? 0) + 1;
      if (!own) menuOrdinals.set(time, ordinal);
      return <Bubble key={message.id} message={message} own={own} read={message.id === readMark} time={time} ordinal={ordinal} name={name} phone={phone} />;
    })}
    </div>
  </div>;
}

function Bubble({ message, own, read, time, ordinal, name, phone }: { message: MessageItem; own: boolean; read: boolean; time: string; ordinal: number; name: string; phone: boolean }) {
  const { t } = useTranslation();
  const text = features.studioEvents && message.kind === "GATHERING_INVITE" && message.gatheringId ? <GatheringInviteCard gatheringId={message.gatheringId} body={message.body} /> : <p style={{ maxWidth: "72%" }} className={`message-bubble-text border px-3 py-2 text-sm leading-normal ${own ? "border-primary/50 bg-primary/20" : "border-border bg-surface-raised"}`}>{message.body || (message.kind === "GATHERING_INVITE" ? t("message.invite.label") : "")}</p>;
  return <div data-message-id={message.id} data-own={own || undefined} className={`group flex flex-col ${own ? "items-end" : "items-start"}`}>
    {own ? text : <div className="flex w-full items-center gap-1">{text}<BubbleMenu message={message} name={name} phone={phone} label={ordinal > 1 ? t("message.bubbleMenuForNth", { time, n: ordinal }) : t("message.bubbleMenuFor", { time })} /></div>}
    <time dateTime={message.createdAt} className="mt-1 text-xs text-text-muted">{own && read ? t("message.ownTime", { time }) : time}</time>
  </div>;
}

/**
 * R26/R36: a received bubble's ⋯ (쪽지 메뉴) with one item, 신고. Desktop shows it on hover or keyboard focus, a touch
 * screen without hover (FWW m6, `messages-window.css`) and the phone always (48 px target, like the window's other phone targets); it is always in the tab order. Menu keys are the shared menu pattern (people/friends ⋯).
 */
function BubbleMenu({ message, name, phone, label: triggerLabel }: { message: MessageItem; name: string; phone: boolean; label: string }) {
  const { t } = useTranslation();
  const [open, setOpen] = useState(false);
  const menuId = useId();
  const container = useRef<HTMLDivElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const keyboard = useMenuKeyboard({ open, setOpen, trigger, menu });
  useEffect(() => {
    if (!open) return;
    const onPointerDown = (event: PointerEvent) => {
      if (!container.current?.contains(event.target as Node)) setOpen(false);
    };
    document.addEventListener("pointerdown", onPointerDown);
    return () => document.removeEventListener("pointerdown", onPointerDown);
  }, [open]);
  const label = t("message.bubbleMenu");
  return <div ref={container} className="relative shrink-0">
    <button ref={trigger} type="button" aria-haspopup="menu" aria-expanded={open} aria-controls={open ? menuId : undefined} aria-label={triggerLabel}
      onClick={keyboard.onTriggerClick} onKeyDown={keyboard.onTriggerKeyDown}
      className={`flex items-center justify-center text-text-muted hover:bg-surface-raised hover:text-text aria-expanded:bg-surface-raised aria-expanded:text-text ${phone ? "size-12" : "message-bubble-menu size-8 opacity-0 focus:opacity-100 group-hover:opacity-100 aria-expanded:opacity-100"}`}>
      <svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true" className="size-4">
        <rect x="4" y="11" width="3" height="3" />
        <rect x="10.5" y="11" width="3" height="3" />
        <rect x="17" y="11" width="3" height="3" />
      </svg>
    </button>
    {open ? <div ref={menu} id={menuId} role="menu" aria-label={label} onKeyDown={keyboard.onMenuKeyDown}
      className="absolute right-0 top-full z-10 mt-1 flex min-w-24 flex-col border border-border bg-surface-raised p-1 shadow-lg">
      <button type="button" role="menuitem" className={`flex items-center px-3 text-left text-sm text-text hover:bg-surface ${phone ? "min-h-12" : "min-h-10"}`}
        onClick={() => { keyboard.close(); reportMessage(message, name); }}>{t("message.report")}</button>
    </div> : null}
  </div>;
}
