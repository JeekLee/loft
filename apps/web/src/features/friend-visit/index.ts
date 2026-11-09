import { type Friend } from "@/entities/friend";
import { useWorld } from "@/entities/world";
/** UI metadata stays local; the bound socket sends the friend id, never a studio id. */
export function useVisitFriend() {
  const world = useWorld();
  return (friend: Friend) => {
    if (!friend.studio) return false;
    return world.visitFriendStudio({ userId: friend.user.userId, owner: friend.user.nickname, name: friend.studio.name, floorNumber: friend.studio.floorNumber });
  };
}
