import { http } from "@/shared/api/http";
import type { components } from "@/shared/api/http";

/** Temporary M16 REST DTOs; replace aliases here with generated social schemas when S1 lands. */
export type FriendUser = { userId: string; nickname: string; tag: string; avatar: components["schemas"]["ViewerAvatar"] | null };
export type FriendPresence = { status: "ONLINE" | "AWAY" | "OFFLINE"; floor: { id: string; number: number } | null; studio: { id: string; name: string; locked: boolean } | null };
export type Friend = { user: FriendUser; presence: FriendPresence; studio: { id: string; name: string; floorNumber: number; locked: boolean } | null };
export type FriendRequest = { user: FriendUser; createdAt: string };
export type FriendSettings = { acceptsRequests: boolean };
export type FriendsSnapshot = FriendSettings & { friends: Friend[]; received: FriendRequest[]; sent: FriendRequest[] };
export type RequestFriend = { handle: string; userId?: never } | { userId: string; handle?: never };
export type RequestFriendResult = { result: "SENT" | "FRIENDS" };
const target = (userId: string) => `/api/friends/requests/${encodeURIComponent(userId)}`;
export const friendsApi = {
  list: (signal?: AbortSignal) => http.get<FriendsSnapshot>("/api/friends", { signal }),
  request: (body: RequestFriend) => http.post<RequestFriendResult>("/api/friends/requests", body),
  accept: (id: string) => http.post<void>(`${target(id)}/accept`),
  decline: (id: string) => http.post<void>(`${target(id)}/decline`),
  cancel: (id: string) => http.delete<void>(target(id)),
  remove: (id: string) => http.delete<void>(`/api/friends/${encodeURIComponent(id)}`),
  settings: (signal?: AbortSignal) => http.get<FriendSettings>("/api/me/friend-settings", { signal }),
  updateSettings: (body: FriendSettings) => http.put<FriendSettings>("/api/me/friend-settings", body),
};
