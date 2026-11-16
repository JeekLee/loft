// @vitest-environment jsdom
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { QueryClient } from "@tanstack/react-query";
import { setupServer } from "msw/node";
import { createNotificationMock } from "@/shared/api/mocks";
import { notificationApi, notificationsQueryOptions, type NotificationItem } from "./index";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterAll(() => server.close()); afterEach(() => server.resetHandlers());
const item = (n: number): NotificationItem => ({ id: String(n), kind: "STUDIO_REJECTED", createdAt: new Date(n * 1000).toISOString(), read: false, actor: null, studio: null, friendRequest: null, perform: null, message: null });
it("cursor pages list with limit and the shared query's next cursor", async () => {
  server.use(...createNotificationMock({ items: Array.from({ length: 23 }, (_, n) => item(n)) }).handlers);
  const first = await notificationApi.list({ limit: 2 });
  expect(first.items.map(i => i.id)).toEqual(["22", "21"]);
  expect(first.nextBefore).toBe("21");
  const second = await notificationApi.list({ limit: 2, before: first.nextBefore });
  expect(second.items.map(i => i.id)).toEqual(["20", "19"]);
  const client = new QueryClient();
  const data = await client.fetchInfiniteQuery(notificationsQueryOptions());
  expect(data.pages[0]?.items).toHaveLength(20);
  expect(data.pages[0]?.nextBefore).toBe("3");
  expect(notificationsQueryOptions().getNextPageParam!(data.pages[0]!, data.pages, null, [null])).toBe("3");
  expect(await notificationApi.read(["22", "21"])).toEqual({ unreadCount: 21 });
  expect((await notificationApi.list({ limit: 2 })).items.every(i => i.read)).toBe(true);
});
it("feature off endpoints return 404", async () => {
  server.use(...createNotificationMock({ enabled: false }).handlers);
  await expect(notificationApi.list()).rejects.toMatchObject({ status: 404 });
  await expect(notificationApi.read(["n1"])).rejects.toMatchObject({ status: 404 });
});
