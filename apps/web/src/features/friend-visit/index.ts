import { useQueryClient } from "@tanstack/react-query";
import { friendsQueryKey, type Friend, type FriendsSnapshot } from "@/entities/friend";
import { useWorld } from "@/entities/world";
/** UI metadata stays local; the bound socket sends the friend id, never a studio id. */
export function useVisitFriend() {
  const world = useWorld();
  return (friend: Friend) => {
    if (!friend.studio) return false;
    return world.visitFriendStudio({ userId: friend.user.userId, owner: friend.user.nickname, name: friend.studio.name, floorNumber: friend.studio.floorNumber });
  };
}
/**
 * M22: "작업실로 가기" from a friend perform alert. The same VisitFriendStudio path (the server re-checks friendship
 * and admission; a refusal shows the existing visit copy). The studio name only labels the pending entry, so the
 * friends cache supplies it when loaded and the friend's name stands in otherwise.
 */
export function useVisitPerformingFriend() {
  const world = useWorld();
  const client = useQueryClient();
  return (friend: { userId: string; displayName: string }, floor: number) => {
    const studio = client.getQueryData<FriendsSnapshot>(friendsQueryKey)?.friends.find(f => f.user.userId === friend.userId)?.studio;
    return world.visitFriendStudio({ userId: friend.userId, owner: friend.displayName, name: studio?.name ?? friend.displayName, floorNumber: studio?.floorNumber ?? floor });
  };
}
