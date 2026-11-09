import { useQuery } from "@tanstack/react-query";
import { features } from "@/shared/config/features";
import { friendsQueryOptions } from "../api/friends.queries";
/** Observes the one shared snapshot without adding presence polling to people rows. */
export function useFriendRelationship(userId: string) {
  const { data } = useQuery({ ...friendsQueryOptions(), enabled: features.friends, refetchOnMount: false, refetchOnWindowFocus: false });
  const friend = features.friends ? data?.friends.find(friend => friend.user.userId === userId) : undefined;
  const relation = !features.friends ? "none" : friend ? "friend" : data?.sent.some(request => request.user.userId === userId) ? "sent" : data?.received.some(request => request.user.userId === userId) ? "received" : "none";
  return { friend, relation } as const;
}
