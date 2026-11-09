import { http } from "@/shared/api/http";
import type { components } from "@/shared/api/http";

/** Social REST DTOs generated from S1's OpenAPI contract. */
export type FriendUser = components["schemas"]["FriendUser"];
export type FriendPresence = components["schemas"]["FriendPresence"];
export type Friend = components["schemas"]["Friend"];
export type FriendRequest = components["schemas"]["FriendPendingRequest"];
export type FriendSettings = components["schemas"]["FriendSettings"];
export type FriendsSnapshot = components["schemas"]["FriendsList"];
export type RequestFriend = components["schemas"]["FriendRequestCreate"];
export type RequestFriendResult = components["schemas"]["FriendRequestResult"];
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
