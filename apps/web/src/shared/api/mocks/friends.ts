import { http, HttpResponse } from "msw";
import type { Friend, FriendUser, FriendsSnapshot, RequestFriend } from "@/shared/api/friends";
import { defaultMockAvatar, errorBody } from "./identity";

const user = (userId: string, nickname: string, tag: string): FriendUser => ({ userId, nickname, tag, avatar: defaultMockAvatar() });
export const mockFriendUsers = [user("00000000-0000-4000-8000-000000000100", "민트", "0415"), user("00000000-0000-4000-8000-000000000101", "가람", "7781"), user("00000000-0000-4000-8000-000000000102", "솔", "3012"), user("00000000-0000-4000-8000-000000000103", "루나", "5520"), user("00000000-0000-4000-8000-000000000104", "하늘", "0907"), user("00000000-0000-4000-8000-000000000105", "별빛", "1204"), user("00000000-0000-4000-8000-000000000106", "노을", "8830"), user("00000000-0000-4000-8000-000000000107", "하람", "4471"), user("00000000-0000-4000-8000-000000000108", "새벽노래", "2620")];
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/iu;
const at = "2026-11-09T00:00:00Z";
const offline = (user: FriendUser): Friend => ({ user, presence: { status: "OFFLINE", floor: null, studio: null, performing: null }, studio: null });
export function mockFriendsSnapshot(): FriendsSnapshot {
  const [mint, garam, sol, luna, sky, star, sunset, haram] = mockFriendUsers as [FriendUser, FriendUser, FriendUser, FriendUser, FriendUser, FriendUser, FriendUser, FriendUser];
  return { acceptsRequests: true, friends: [
    { user: mint, presence: { status: "ONLINE", floor: { id: "2", number: 2 }, studio: { id: "mint-room", name: "민트의 작업실", locked: false }, performing: null }, studio: { id: "mint-room", name: "민트의 작업실", floorNumber: 2, locked: false } },
    { user: garam, presence: { status: "ONLINE", floor: { id: "3", number: 3 }, studio: { id: "garam-room", name: "루프탑 작업실", locked: true }, performing: null }, studio: { id: "garam-room", name: "루프탑 작업실", floorNumber: 3, locked: true } },
    { user: sol, presence: { status: "AWAY", floor: { id: "1", number: 1 }, studio: { id: "public-1", name: "공개 작업실 1", locked: false }, performing: null }, studio: null },
    { ...offline(luna), studio: { id: "luna-room", name: "루나의 작업실", floorNumber: 2, locked: false } }, offline(sky),
  ], received: [star, sunset].map((user) => ({ user, createdAt: at })), sent: [{ user: haram, createdAt: at }] };
}
type Route = "list" | "request" | "accept" | "decline" | "cancel" | "remove" | "settings" | "updateSettings";
export type FriendsMockOptions = {
  snapshot?: FriendsSnapshot;
  /** Shared per-user server state for multi-user contract scenarios. */
  network?: Map<string, FriendsSnapshot>;
  selfUserId?: string;
  users?: FriendUser[];
  blockedIds?: string[];
  closedIds?: string[];
  failures?: Partial<Record<Route, { status: number; code: string }[]>>;
};
/** Stateful REST fake. Sent entries deliberately contain no declined status (R5). */
export function createFriendsMock(options: FriendsMockOptions = {}) {
  const network = options.network;
  const selfId = options.selfUserId;
  const state = selfId && network?.has(selfId) ? network.get(selfId)! : structuredClone(options.snapshot ?? mockFriendsSnapshot());
  if (selfId) network?.set(selfId, state);
  const users = options.users ?? mockFriendUsers;
  const calls: string[] = [];
  const failures = structuredClone(options.failures ?? {});
  const error = (code: string, status: number) => HttpResponse.json(errorBody(code), { status });
  const scripted = (route: Route, method: string, path: string) => {
    calls.push(`${method} ${path}`);
    const failure = failures[route]?.shift();
    return failure ? error(failure.code, failure.status) : null;
  };
  const removeUser = (id: string) => {
    state.friends = state.friends.filter((friend) => friend.user.userId !== id);
    state.received = state.received.filter(({ user }) => user.userId !== id);
    state.sent = state.sent.filter(({ user }) => user.userId !== id);
  };
  const befriend = (user: FriendUser) => {
    removeUser(user.userId); state.friends.push(offline(user));
    const peer = network?.get(user.userId), self = users.find((user) => user.userId === selfId);
    if (peer && self) {
      peer.received = peer.received.filter(({ user }) => user.userId !== selfId);
      peer.sent = peer.sent.filter(({ user }) => user.userId !== selfId);
      peer.friends = [...peer.friends.filter(({ user }) => user.userId !== selfId), offline(self)];
    }
  };
  const handlers = [
    http.get("*/api/friends", () => scripted("list", "GET", "/api/friends") ?? HttpResponse.json(state)),
    http.post("*/api/friends/requests", async ({ request }) => {
      const failure = scripted("request", "POST", "/api/friends/requests");
      if (failure) return failure;
      const body = await request.json() as RequestFriend;
      if (body.userId !== undefined && !uuid.test(body.userId)) return error("COM-400", 400);
      if ((body.handle == null) === (body.userId == null)) return error("SOC-001", 400);
      if (body.handle !== undefined && !/^.+#\d{4}$/u.test(body.handle.trim())) return error("SOC-001", 400);
      const target = users.find((user) => body.userId !== undefined ? user.userId === body.userId : `${user.nickname}#${user.tag}`.normalize("NFKC") === body.handle?.trim().normalize("NFKC"));
      if (!target || options.blockedIds?.includes(target.userId)) return error("SOC-002", 404);
      if (target.userId === options.selfUserId) return error("SOC-004", 400);
      if (state.friends.some(({ user }) => user.userId === target.userId)) return error("SOC-005", 409);
      if (state.sent.some(({ user }) => user.userId === target.userId)) return HttpResponse.json({ result: "SENT" });
      if (state.friends.length >= 200) return error("SOC-006", 409);
      if (state.received.some(({ user }) => user.userId === target.userId) || network?.get(target.userId)?.sent.some(({ user }) => user.userId === selfId)) { befriend(target); return HttpResponse.json({ result: "FRIENDS" }, { status: 201 }); }
      if (options.closedIds?.includes(target.userId)) return error("SOC-003", 403);
      if (state.sent.length >= 50) return error("SOC-007", 409);
      state.sent.push({ user: target, createdAt: at });
      const requester = users.find((user) => user.userId === selfId);
      if (requester) network?.get(target.userId)?.received.push({ user: requester, createdAt: at });
      return HttpResponse.json({ result: "SENT" }, { status: 201 });
    }),
    http.post("*/api/friends/requests/:userId/accept", ({ params }) => {
      if (!uuid.test(String(params.userId))) return error("COM-400", 400);
      const failure = scripted("accept", "POST", `/api/friends/requests/${String(params.userId)}/accept`);
      if (failure) return failure;
      const entry = state.received.find(({ user }) => user.userId === params.userId);
      if (!entry) return error("SOC-009", 404);
      befriend(entry.user);
      return new HttpResponse(null, { status: 200 });
    }),
    http.post("*/api/friends/requests/:userId/decline", ({ params }) => {
      if (!uuid.test(String(params.userId))) return error("COM-400", 400);
      const failure = scripted("decline", "POST", `/api/friends/requests/${String(params.userId)}/decline`);
      if (failure) return failure;
      if (!state.received.some(({ user }) => user.userId === params.userId)) return error("SOC-009", 404);
      state.received = state.received.filter(({ user }) => user.userId !== params.userId);
      return new HttpResponse(null, { status: 204 });
    }),
    http.delete("*/api/friends/requests/:userId", ({ params }) => {
      if (!uuid.test(String(params.userId))) return error("COM-400", 400);
      const failure = scripted("cancel", "DELETE", `/api/friends/requests/${String(params.userId)}`);
      if (failure) return failure;
      if (!state.sent.some(({ user }) => user.userId === params.userId)) return error("SOC-009", 404);
      state.sent = state.sent.filter(({ user }) => user.userId !== params.userId);
      const peer = network?.get(String(params.userId));
      if (peer) peer.received = peer.received.filter(({ user }) => user.userId !== selfId);
      return new HttpResponse(null, { status: 204 });
    }),
    http.delete("*/api/friends/:userId", ({ params }) => {
      if (!uuid.test(String(params.userId))) return error("COM-400", 400);
      const failure = scripted("remove", "DELETE", `/api/friends/${String(params.userId)}`);
      if (failure) return failure;
      if (!state.friends.some(({ user }) => user.userId === params.userId)) return error("SOC-009", 404);
      state.friends = state.friends.filter(({ user }) => user.userId !== params.userId);
      const peer = network?.get(String(params.userId));
      if (peer) peer.friends = peer.friends.filter(({ user }) => user.userId !== selfId);
      return new HttpResponse(null, { status: 204 });
    }),
    http.get("*/api/me/friend-settings", () => scripted("settings", "GET", "/api/me/friend-settings") ?? HttpResponse.json({ acceptsRequests: state.acceptsRequests })),
    http.put("*/api/me/friend-settings", async ({ request }) => {
      const failure = scripted("updateSettings", "PUT", "/api/me/friend-settings");
      if (failure) return failure;
      const body = await request.json() as { acceptsRequests: boolean };
      state.acceptsRequests = body.acceptsRequests;
      return HttpResponse.json(body);
    }),
  ];
  return { handlers, calls, snapshot: () => structuredClone(state), removeUser };
}
