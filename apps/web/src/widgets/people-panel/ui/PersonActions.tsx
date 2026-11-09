import { useQueryClient } from "@tanstack/react-query";
import { moderationErrorKey, useBlockUser, useIsBlocked, useUnblockUser } from "@/entities/block";
import { friendErrorKey, refreshFriends, useFriendMutations, useFriendRelationship } from "@/entities/friend";
import { useIsMuted, useVoice } from "@/entities/voice";
import { useWorld, type WorldPerson } from "@/entities/world";
import { useVisitFriend } from "@/features/friend-visit";
import { openReport } from "@/features/report-user";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { afterPhoneSheetClose } from "@/shared/ui/overlay";
import { showToast } from "@/shared/ui/toast";

/** One action implementation for people menus and avatar popovers/sheets. */
export function PersonActions({ person, onDone, menu = false, sheet = false }: { person: WorldPerson; onDone: () => void; menu?: boolean; sheet?: boolean }) {
  const { t } = useTranslation();
  const world = useWorld();
  const voice = useVoice();
  const muted = useIsMuted(person.userId), blocked = useIsBlocked(person.userId);
  const block = useBlockUser(world.now), unblock = useUnblockUser();
  const client = useQueryClient();
  const { relation, friend } = useFriendRelationship(person.userId);
  const mutations = useFriendMutations();
  const visit = useVisitFriend();
  const fail = (error: unknown) => showToast(t(friendErrorKey(error)), "error");
  const moderationFail = (error: unknown) => showToast(t(moderationErrorKey(error)), "error");
  const actions: { key: string; label: string; danger?: boolean; primary?: boolean; run: () => void }[] = [];
  if (features.friends) {
    actions.push(relation === "friend" ? { key: "remove", label: t("friends.remove"), run: () => void mutations.remove.mutateAsync(person.userId).catch(fail) }
      : relation === "sent" ? { key: "cancel", label: t("friends.person.cancel"), run: () => void mutations.cancel.mutateAsync(person.userId).catch(fail) }
      : relation === "received" ? { key: "accept", label: t("friends.requests.accept"), primary: true, run: () => void mutations.accept.mutateAsync(person.userId).catch(fail) }
      : { key: "request", label: t("friends.person.request"), primary: true, run: () => void mutations.request.mutateAsync({ userId: person.userId }).catch(fail) });
    if (friend?.studio) actions.push({ key: "visit", label: t("friends.visitStudio"), run: () => { visit(friend); } });
  }
  if (voice) actions.push({ key: "mute", label: t(muted ? "world.people.menu.unmute" : "world.people.menu.mute"), run: () => voice.setMuted(person.userId, !muted) });
  actions.push({ key: "block", label: t(blocked ? "world.people.menu.unblock" : "world.people.menu.block"), danger: !blocked, run: () => {
    if (blocked) void unblock.mutateAsync(person.userId).catch(moderationFail);
    else void block.mutateAsync({ userId: person.userId, name: person.name, tag: person.tag }).then(() => refreshFriends(client)).catch(moderationFail);
  } });
  actions.push({ key: "report", label: t("world.people.menu.report"), danger: true, run: () => openReport({ userId: person.userId, name: person.name }) });
  return <>{actions.map(action => <button key={action.key} type="button" role={menu ? "menuitem" : undefined} tabIndex={menu ? -1 : undefined}
    onClick={() => { if (sheet && (action.key === "visit" || action.key === "report")) afterPhoneSheetClose(onDone, action.run); else { onDone(); action.run(); } }}
    className={`flex ${features.friends ? "min-h-12" : "min-h-10"} w-full items-center whitespace-nowrap rounded-md px-3 text-left text-sm transition-colors focus:outline-none ${features.friends ? "focus:ring-2 focus:ring-primary" : ""} ${!menu && action.primary ? "bg-primary font-semibold text-primary-on hover:bg-primary/90 focus:bg-primary" : `hover:bg-surface focus:bg-surface ${action.danger ? "text-danger" : "text-text"}`}`}>
    {action.label}
  </button>)}</>;
}
export function RelationChip({ userId }: { userId: string }) {
  const { t } = useTranslation();
  const { relation } = useFriendRelationship(userId);
  return features.friends && (relation === "friend" || relation === "sent") ? <span className={`shrink-0 rounded border px-1 text-xs ${relation === "friend" ? "border-live text-live" : "border-warm text-warm"}`}>{t(relation === "friend" ? "friends.person.friend" : "friends.person.sent")}</span> : null;
}
