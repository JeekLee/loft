// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createWorld, WorldProvider } from "@/entities/world";
import { notificationItems, notificationsQueryKey, type NotificationItem, type NotificationsData } from "@/entities/notification";
import { createFriendsMock, createNotificationMock, createStudioMock } from "@/shared/api/mocks";
import { NotificationInbox } from "@/widgets/notification-inbox";

/** M22 R4: with the messages flag off, a MESSAGE_RECEIVED row is never shown (the server cannot create one; defensive). */
vi.mock("@/shared/config/features", async importOriginal => {
  const actual = await importOriginal<typeof import("@/shared/config/features")>();
  return { features: { ...actual.features, messages: false } };
});
const server = setupServer();
const NOW = Date.parse("2026-11-12T01:00:00Z");
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterAll(() => server.close());
afterEach(() => { cleanup(); server.resetHandlers(); });

it("hides message rows and never marks them read by opening the inbox", async () => {
  const friend: NotificationItem = { id: "f1", kind: "FRIEND_REQUEST_ACCEPTED", createdAt: "2026-11-12T00:00:00Z", read: false, actor: { userId: "u1", displayName: "루나", tag: "1234" }, friendRequest: null, studio: null, perform: null, message: null };
  const message: NotificationItem = { ...friend, id: "m1", kind: "MESSAGE_RECEIVED", createdAt: "2026-11-12T00:30:00Z", message: { conversationId: "c1", count: 2, preview: "안녕" } };
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity }, mutations: { retry: false } } });
  server.use(...createNotificationMock({ items: [friend, message] }).handlers, ...createFriendsMock().handlers, ...createStudioMock().handlers);
  client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [{ items: [friend, message], unreadCount: 2, nextBefore: null }], pageParams: [null] });
  render(<QueryClientProvider client={client}><WorldProvider world={createWorld({ now: () => NOW })}><NotificationInbox onOpenFriends={() => {}} /></WorldProvider></QueryClientProvider>);
  fireEvent.click(screen.getByRole("button", { name: /^알림 \d+개$/ }));
  await waitFor(() => expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "f1")?.read).toBe(true));
  expect(document.querySelector('[data-notification-id="f1"]')).not.toBeNull();
  expect(document.querySelector('[data-notification-id="m1"]')).toBeNull();
  expect(notificationItems(client.getQueryData<NotificationsData>(notificationsQueryKey)).find(i => i.id === "m1")?.read).toBe(false);
});
