// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { friendsApi } from "@/shared/api/friends";
import { createFriendsMock, mockFriendsSnapshot } from "./friends";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());
it("implements every endpoint and never exposes a decline in sent entries", async () => {
  const mock = createFriendsMock(); server.use(...mock.handlers);
  expect((await friendsApi.list()).received).toHaveLength(2);
  await friendsApi.decline("star");
  expect((await friendsApi.list()).received).toHaveLength(1);
  expect((await friendsApi.list()).sent[0]).toEqual(mockFriendsSnapshot().sent[0]);
  await friendsApi.accept("sunset");
  expect((await friendsApi.list()).friends.some(({ user }) => user.userId === "sunset")).toBe(true);
  await friendsApi.cancel("haram");
  expect((await friendsApi.list()).sent).toHaveLength(0);
  expect(await friendsApi.request({ userId: "dawn" })).toEqual({ result: "SENT" });
  expect(await friendsApi.request({ handle: "새벽노래#2620" })).toEqual({ result: "SENT" });
  expect((await friendsApi.list()).sent).toHaveLength(1);
  await friendsApi.remove("mint");
  expect((await friendsApi.list()).friends.some(({ user }) => user.userId === "mint")).toBe(false);
  expect(await friendsApi.settings()).toEqual({ acceptsRequests: true });
  expect(await friendsApi.updateSettings({ acceptsRequests: false })).toEqual({ acceptsRequests: false });
  expect(await friendsApi.settings()).toEqual({ acceptsRequests: false });
});
it("blocked and missing users return identical errors", async () => {
  server.use(...createFriendsMock({ blockedIds: ["dawn"] }).handlers);
  await expect(friendsApi.request({ userId: "dawn" })).rejects.toMatchObject({ code: "SOC-002", status: 404 });
  await expect(friendsApi.request({ userId: "unknown" })).rejects.toMatchObject({ code: "SOC-002", status: 404 });
});
