// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { applyNotificationsChanged, notificationsQueryKey, type NotificationItem, type NotificationsData } from "@/entities/notification";
import { createWorld, WorldProvider } from "@/entities/world";
import { PerformAlertToast } from "./index";

const perform = (id: string, live = true, name = "새벽"): NotificationItem => ({
  id, kind: "FRIEND_PERFORM_STARTED", createdAt: "2026-11-16T10:00:00Z", read: false,
  actor: { userId: `u-${name}`, displayName: name, tag: "0001" }, studio: null, friendRequest: null,
  perform: { studioId: "studio-1", floor: 3, slot: 2, live },
  message: null,
});

function mount(loaded: NotificationItem[] = []) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, staleTime: Infinity } } });
  client.setQueryData<NotificationsData>(notificationsQueryKey, { pages: [{ items: loaded, unreadCount: loaded.length, nextBefore: null }], pageParams: [null] });
  const world = createWorld({ now: () => 0 });
  const visit = vi.fn(() => true);
  Object.assign(world, { visitFriendStudio: visit });
  render(<QueryClientProvider client={client}><WorldProvider world={world}><PerformAlertToast /></WorldProvider></QueryClientProvider>);
  // React Query notifies observers on a 0 ms timer, which the fake clock holds until advanced.
  const push = (...items: NotificationItem[]) => act(() => { applyNotificationsChanged(client, { upserted: items, unreadCount: 1 }); vi.advanceTimersByTime(0); });
  return { client, visit, push };
}

describe("friend perform toast", () => {
  beforeEach(() => { vi.useFakeTimers(); vi.setSystemTime(Date.parse("2026-11-16T10:00:05Z")); });
  afterEach(() => { cleanup(); vi.useRealTimers(); });

  it("shows a newly pushed live alert as a status with the visit action, then auto-dismisses after 8 s", () => {
    const { push, visit } = mount();
    push(perform("a"));
    const toast = screen.getByRole("status");
    expect(toast.textContent).toContain("친구 새벽님이 작업실에서 공연을 시작했어요");
    expect(toast.querySelector("strong")?.textContent).toBe("새벽");
    act(() => { vi.advanceTimersByTime(7_999); });
    expect(screen.queryByRole("status")).not.toBeNull();
    act(() => { vi.advanceTimersByTime(1); });
    expect(screen.queryByRole("status")).toBeNull();
    expect(visit).not.toHaveBeenCalled();
  });

  it("never toasts a REST-loaded item, a second push of the same id, or an ended one", () => {
    const { push } = mount([perform("loaded")]);
    push(perform("loaded"));
    push(perform("ended", false));
    expect(screen.queryByRole("status")).toBeNull();
    push(perform("b"));
    fireEvent.click(screen.getByRole("button", { name: "닫기" }));
    expect(screen.queryByRole("status")).toBeNull();
    push(perform("b"));
    expect(screen.queryByRole("status")).toBeNull();
  });

  it("closes when its item turns ended, and a newer alert replaces the current one", () => {
    const { push } = mount();
    push(perform("a", true, "새벽"));
    push(perform("b", true, "노을"));
    expect(screen.getByRole("status").textContent).toContain("노을");
    push(perform("a", false, "새벽"));
    expect(screen.getByRole("status").textContent).toContain("노을");
    push(perform("b", false, "노을"));
    expect(screen.queryByRole("status")).toBeNull();
  });

  it("visits the friend's studio through VisitFriendStudio and closes", () => {
    const { push, visit } = mount();
    push(perform("a"));
    fireEvent.click(screen.getByRole("button", { name: "작업실로 가기 ›" }));
    expect(visit).toHaveBeenCalledWith(expect.objectContaining({ userId: "u-새벽", owner: "새벽", floorNumber: 3 }));
    expect(screen.queryByRole("status")).toBeNull();
  });
});
