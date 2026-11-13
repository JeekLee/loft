import { useQuery } from "@tanstack/react-query";
import { friendsQueryOptions } from "../api/friends.queries";
/** Observes the one shared snapshot without adding presence polling to people rows. */
export function useFriendRelationship(userId: string) {
  const { data } = useQuery({ ...friendsQueryOptions(), refetchOnMount: false, refetchOnWindowFocus: false });
  const friend = data?.friends.find(friend => friend.user.userId === userId);
  const relation = friend ? "friend" : data?.sent.some(request => request.user.userId === userId) ? "sent" : data?.received.some(request => request.user.userId === userId) ? "received" : "none";
  return { friend, relation } as const;
}
