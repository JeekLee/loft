// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, renderHook, waitFor } from "@testing-library/react";
import { type ReactNode } from "react";
import { afterEach, expect, it, vi } from "vitest";
import { features } from "@/shared/config/features";
import { friendsApi } from "@/shared/api/friends";
import { mockFriendsSnapshot } from "@/shared/api/mocks";
import { useFriendBadge, useFriends, refreshFriends } from "./friends.queries";
import { friendRequestStore } from "../model/badge";
const notificationsEnabled = features.notifications;
afterEach(() => { cleanup(); Reflect.set(features, "notifications", notificationsEnabled); vi.useRealTimers(); vi.restoreAllMocks(); });
function setup(active = true) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>;
  const hook = renderHook(({ active }) => { useFriendBadge(); return useFriends(active); }, { wrapper, initialProps: { active } });
  return { ...hook, client };
}
it.each([false, true])("uses visible mounted polling and focus refetch with notifications=%s", async (notifications) => {
  Reflect.set(features, "notifications", notifications);
  const interval = notifications ? 300_000 : 20_000;
  let visibility = "visible";
  vi.spyOn(document, "visibilityState", "get").mockImplementation(() => visibility as DocumentVisibilityState);
  const list = vi.spyOn(friendsApi, "list").mockResolvedValue(mockFriendsSnapshot());
  const { result, rerender, unmount } = setup();
  await waitFor(() => expect(result.current.isSuccess).toBe(true));
  expect(friendRequestStore.getState().receivedCount).toBe(2);
  vi.useFakeTimers();
  rerender({ active: false });
  rerender({ active: true });
  await act(async () => {});
  list.mockClear();
  await act(async () => { await vi.advanceTimersByTimeAsync(20_000); });
  if (notifications) {
    expect(list).not.toHaveBeenCalled();
    await act(async () => { await vi.advanceTimersByTimeAsync(interval - 20_000); });
  }
  expect(list).toHaveBeenCalledTimes(1);
  act(() => { visibility = "hidden"; document.dispatchEvent(new Event("visibilitychange")); });
  list.mockClear();
  await act(async () => { await vi.advanceTimersByTimeAsync(300_000); window.dispatchEvent(new Event("focus")); });
  expect(list).not.toHaveBeenCalled();
  act(() => { visibility = "visible"; document.dispatchEvent(new Event("visibilitychange")); });
  await act(async () => {});
  expect(list).toHaveBeenCalledTimes(1);
  rerender({ active: false });
  list.mockClear();
  await act(async () => { await vi.advanceTimersByTimeAsync(300_000); window.dispatchEvent(new Event("focus")); });
  expect(list).not.toHaveBeenCalled();
  rerender({ active: true });
  await act(async () => {});
  expect(list).toHaveBeenCalledTimes(1);
  list.mockClear();
  await act(async () => { window.dispatchEvent(new Event("focus")); });
  expect(list).toHaveBeenCalledTimes(1);
  unmount();
  list.mockClear();
  await act(async () => { await vi.advanceTimersByTimeAsync(300_000); });
  expect(list).not.toHaveBeenCalled();
});
it("refreshes the badge from push hints even when the friend list is closed, and clears on session removal", async () => {
  const snapshot = mockFriendsSnapshot();
  vi.spyOn(friendsApi, "list").mockResolvedValue(snapshot);
  const { client } = setup(false);
  await waitFor(() => expect(friendRequestStore.getState().receivedCount).toBe(2));
  vi.mocked(friendsApi.list).mockResolvedValue({ ...snapshot, received: [] });
  await act(async () => { await refreshFriends(client); });
  expect(friendRequestStore.getState().receivedCount).toBe(0);
  await act(async () => { client.clear(); });
  expect(friendRequestStore.getState().receivedCount).toBe(0);
});
