// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import type { FriendsSnapshot } from "@/shared/api/friends";
import { friendsApi } from "@/shared/api/friends";
import { createFriendsMock, mockFriendsSnapshot, mockFriendUsers } from "./friends";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());
it("implements every endpoint and removes declined incoming requests from the receiver list", async () => {
  const mock = createFriendsMock(); server.use(...mock.handlers);
  expect((await friendsApi.list()).received).toHaveLength(2);
  await friendsApi.decline("00000000-0000-4000-8000-000000000105");
  expect((await friendsApi.list()).received).toHaveLength(1);
  expect((await friendsApi.list()).sent[0]).toEqual(mockFriendsSnapshot().sent[0]);
  await friendsApi.accept("00000000-0000-4000-8000-000000000106");
  expect((await friendsApi.list()).friends.some(({ user }) => user.userId === "00000000-0000-4000-8000-000000000106")).toBe(true);
  await friendsApi.cancel("00000000-0000-4000-8000-000000000107");
  expect((await friendsApi.list()).sent).toHaveLength(0);
  expect(await friendsApi.request({ userId: "00000000-0000-4000-8000-000000000108" })).toEqual({ result: "SENT" });
  expect(await friendsApi.request({ handle: "새벽노래#2620" })).toEqual({ result: "SENT" });
  expect((await friendsApi.list()).sent).toHaveLength(1);
  await friendsApi.remove("00000000-0000-4000-8000-000000000100");
  expect((await friendsApi.list()).friends.some(({ user }) => user.userId === "00000000-0000-4000-8000-000000000100")).toBe(false);
  expect(await friendsApi.settings()).toEqual({ acceptsRequests: true });
  expect(await friendsApi.updateSettings({ acceptsRequests: false })).toEqual({ acceptsRequests: false });
  expect(await friendsApi.settings()).toEqual({ acceptsRequests: false });
});
it("blocked and missing users return identical errors", async () => {
  server.use(...createFriendsMock({ blockedIds: ["00000000-0000-4000-8000-000000000108"] }).handlers);
  await expect(friendsApi.request({ userId: "00000000-0000-4000-8000-000000000108" })).rejects.toMatchObject({ code: "SOC-002", status: 404 });
  await expect(friendsApi.request({ userId: "00000000-0000-4000-8000-000000000999" })).rejects.toMatchObject({ code: "SOC-002", status: 404 });
});

it("two users: declining removes the receiver entry while the requester still waits until cancellation", async () => {
  const [sender, receiver] = [mockFriendUsers[5]!, mockFriendUsers[7]!];
  const network = new Map<string, FriendsSnapshot>();
  const empty = () => ({ friends: [], received: [], sent: [], acceptsRequests: true });
  const a = createFriendsMock({ selfUserId: sender.userId, snapshot: empty(), network });
  const b = createFriendsMock({ selfUserId: receiver.userId, snapshot: empty(), network });
  server.use(...a.handlers);
  await friendsApi.request({ userId: receiver.userId });
  server.resetHandlers(...b.handlers);
  expect((await friendsApi.list()).received).toEqual([{ user: sender, createdAt: "2026-11-09T00:00:00Z" }]);
  await friendsApi.decline(sender.userId);
  expect((await friendsApi.list()).received).toHaveLength(0);
  server.resetHandlers(...a.handlers);
  const sent = (await friendsApi.list()).sent;
  expect(sent).toEqual([{ user: receiver, createdAt: "2026-11-09T00:00:00Z" }]);
  expect(sent[0]).not.toHaveProperty("status");
  expect(await friendsApi.request({ userId: receiver.userId })).toEqual({ result: "SENT" });
  expect(b.snapshot().received).toHaveLength(0);
  await friendsApi.cancel(receiver.userId);
  expect((await friendsApi.list()).sent).toHaveLength(0);
});
it("matches server UUID binding and exactly-one-target validation", async () => {
  server.use(...createFriendsMock().handlers);
  await expect(friendsApi.request({ userId: "not-a-uuid" })).rejects.toMatchObject({ status: 400, code: "COM-400" });
  await expect(friendsApi.decline("not-a-uuid")).rejects.toMatchObject({ status: 400, code: "COM-400" });
  await expect(friendsApi.request({})).rejects.toMatchObject({ status: 400, code: "SOC-001" });
  await expect(friendsApi.request({ userId: mockFriendUsers[0]!.userId, handle: "민트#0415" })).rejects.toMatchObject({ status: 400, code: "SOC-001" });
});
