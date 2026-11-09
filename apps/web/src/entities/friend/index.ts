export { friendsApi, type Friend, type FriendUser, type FriendRequest, type FriendsSnapshot, type FriendPresence, type FriendSettings, type RequestFriend, type RequestFriendResult } from "@/shared/api/friends";
export { friendsQueryKey, friendsQueryOptions, friendSettingsQueryKey, friendSettingsQueryOptions, useFriends, useFriendBadge, useFriendSettings, useUpdateFriendSettings, useFriendMutations, refreshFriends } from "./api/friends.queries";
export { friendRequestStore, setReceivedRequestCount, useReceivedRequestCount } from "./model/badge";
export { friendErrorKey } from "./model/messages";
export { useFriendRelationship } from "./model/relationship";
