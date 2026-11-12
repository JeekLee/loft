// @vitest-environment jsdom
import { create, NotificationKind, ServerMessageSchema } from "@loft/protocol";
import { createElement } from "react";
import { act, renderHook } from "@testing-library/react";
import { QueryClientProvider, QueryClient } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import { friendRequestStore, friendsApi, friendsQueryOptions, type FriendsSnapshot, useFriendRelationship } from "@/entities/friend";
import { features } from "@/shared/config/features";
import { bindFriendsSession } from "./friends-binding";
afterEach(() => { vi.useRealTimers(); vi.restoreAllMocks(); });
it("coalesces unscoped FriendsChanged hints to at most one refresh per second and cleans up", async () => {
  vi.useFakeTimers();
  const client = new QueryClient();
  const refetch = vi.spyOn(client, "invalidateQueries").mockResolvedValue();
  const listeners = new Set<(message: ReturnType<typeof create<typeof ServerMessageSchema>>) => void>();
  const off = bindFriendsSession(client, { onStatus: () => () => {}, onMessage: listener => { listeners.add(listener); return () => { listeners.delete(listener); }; } });
  const hint = create(ServerMessageSchema, { body: { case: "friendsChanged", value: {} } });
  const emit = () => listeners.forEach(listener => listener(hint));
  emit(); emit(); emit();
  await vi.advanceTimersByTimeAsync(999); expect(refetch).not.toHaveBeenCalled();
  await vi.advanceTimersByTimeAsync(1); expect(refetch).toHaveBeenCalledTimes(1);
  emit(); await vi.advanceTimersByTimeAsync(1000); expect(refetch).toHaveBeenCalledTimes(2);
  emit(); off(); await vi.advanceTimersByTimeAsync(1000); expect(refetch).toHaveBeenCalledTimes(2); expect(listeners.size).toBe(0);
});
it("flag off does not observe hints", () => {
  const enabled = features.friends; Reflect.set(features, "friends", false);
  const onMessage = vi.fn(), onStatus = vi.fn(); bindFriendsSession(new QueryClient(), { onMessage, onStatus });
  expect(onStatus).not.toHaveBeenCalled();
  expect(onMessage).not.toHaveBeenCalled(); Reflect.set(features, "friends", enabled);
});

it("repairs the cached badge and relationship on socket reopen and takeover with Friends closed", async () => {
  vi.useFakeTimers();
  const query = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const user = { userId: "peer", nickname: "Peer", tag: "0001", avatar: { skin: "s", hairStyle: "h", hairColor: "c", outfit: "o", accessory: "a" } };
  const pending = { user, createdAt: "2026-11-09T00:00:00Z" };
  let snapshot: FriendsSnapshot = { friends: [], received: [], sent: [pending], acceptsRequests: true };
  const list = vi.spyOn(friendsApi, "list").mockImplementation(async () => snapshot);
  await query.fetchQuery(friendsQueryOptions());
  const relationship = renderHook(() => useFriendRelationship("peer"), {
    wrapper: ({ children }) => createElement(QueryClientProvider, { client: query }, children),
  });
  expect(relationship.result.current.relation).toBe("sent");
  const statuses = new Set<(status: "connecting" | "open" | "closed") => void>();
  const off = bindFriendsSession(query, {
    onMessage: () => () => {},
    onStatus: listener => { statuses.add(listener); return () => { statuses.delete(listener); }; },
  });
  const emit = (status: "open" | "closed") => statuses.forEach(listener => listener(status));
  emit("closed");
  snapshot = { friends: [], received: [pending], sent: [], acceptsRequests: true };
  await vi.advanceTimersByTimeAsync(20_000);
  expect(list).toHaveBeenCalledTimes(1); // no disclosed list, polling, focus or online event
  emit("open"); emit("open");
  await act(async () => { await vi.advanceTimersByTimeAsync(1001); });
  expect(relationship.result.current.relation).toBe("received");
  expect(list).toHaveBeenCalledTimes(2);
  expect(friendRequestStore.getState().receivedCount).toBe(1);
  expect(query.getQueryData(friendsQueryOptions().queryKey)).toEqual(snapshot);
  emit("closed"); snapshot = { friends: [], received: [], sent: [pending], acceptsRequests: true };
  emit("open"); // resume after “use here” uses the same successful-open signal
  await act(async () => { await vi.advanceTimersByTimeAsync(1001); });
  expect(relationship.result.current.relation).toBe("sent");
  expect(friendRequestStore.getState().receivedCount).toBe(0);
  expect(query.getQueryData(friendsQueryOptions().queryKey)).toEqual(snapshot);
  emit("open"); off();
  await vi.advanceTimersByTimeAsync(1000);
  expect(list).toHaveBeenCalledTimes(3);
  expect(statuses.size).toBe(0);
  relationship.unmount();
  query.clear();
});

it.each([false, true].flatMap(enabled => [NotificationKind.FRIEND_REQUEST_RECEIVED, NotificationKind.FRIEND_REQUEST_ACCEPTED].map(kind => ({ enabled, kind }))))("coalesces friend notification kind $kind with notifications=$enabled", async ({ enabled, kind }) => {
  vi.useFakeTimers();
  const previous = features.notifications;
  Reflect.set(features, "notifications", enabled);
  try {
    const query = new QueryClient();
    const invalidate = vi.spyOn(query, "invalidateQueries").mockResolvedValue();
    let emit: Parameters<Parameters<typeof bindFriendsSession>[1]["onMessage"]>[0] = () => {};
    const off = bindFriendsSession(query, { onStatus: () => () => {}, onMessage: listener => { emit = listener; return () => {}; } });
    const hint = (kinds: NotificationKind[]) => create(ServerMessageSchema, { body: { case: "notificationsChanged", value: { upserted: kinds.map(kind => ({ kind })), unreadCount: 1 } } });
    emit(hint([NotificationKind.STUDIO_APPROVED, NotificationKind.STUDIO_REJECTED, NotificationKind.STUDIO_REVOKED]));
    emit(hint([]));
    await vi.advanceTimersByTimeAsync(1000);
    expect(invalidate).not.toHaveBeenCalled();
    emit(hint([kind]));
    emit(hint([kind]));
    await vi.advanceTimersByTimeAsync(999);
    expect(invalidate).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    expect(invalidate).toHaveBeenCalledTimes(enabled ? 1 : 0);
    expect(query.getQueryData(["me", "notifications"])).toBeUndefined();
    if (enabled) {
      emit(hint([kind]));
      emit(create(ServerMessageSchema, { body: { case: "friendsChanged", value: {} } }));
      await vi.advanceTimersByTimeAsync(1000);
      expect(invalidate).toHaveBeenCalledTimes(2);
    }
    emit(hint([NotificationKind.FRIEND_REQUEST_ACCEPTED]));
    off();
    await vi.advanceTimersByTimeAsync(1000);
    expect(invalidate).toHaveBeenCalledTimes(enabled ? 2 : 0);
  } finally {
    Reflect.set(features, "notifications", previous);
  }
});
