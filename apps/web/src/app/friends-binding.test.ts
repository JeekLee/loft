import { create, ServerMessageSchema } from "@loft/protocol";
import { QueryClient } from "@tanstack/react-query";
import { afterEach, expect, it, vi } from "vitest";
import { features } from "@/shared/config/features";
import { bindFriendsSession } from "./friends-binding";
afterEach(() => { vi.useRealTimers(); vi.restoreAllMocks(); });
it("coalesces unscoped FriendsChanged hints to at most one refresh per second and cleans up", async () => {
  vi.useFakeTimers();
  const client = new QueryClient();
  const refetch = vi.spyOn(client, "invalidateQueries").mockResolvedValue();
  const listeners = new Set<(message: ReturnType<typeof create<typeof ServerMessageSchema>>) => void>();
  const off = bindFriendsSession(client, { onMessage: listener => { listeners.add(listener); return () => { listeners.delete(listener); }; } });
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
  const onMessage = vi.fn(); bindFriendsSession(new QueryClient(), { onMessage });
  expect(onMessage).not.toHaveBeenCalled(); Reflect.set(features, "friends", enabled);
});
