// @vitest-environment jsdom
import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { useConnectionStore } from "@/entities/connection";
import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { clearToasts } from "@/shared/ui/toast";
import { t } from "@/shared/lib/i18n";

import { WorldNotice } from "./WorldNotice";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  useConnectionStore.setState({ replaced: null });
  cleanup();
  clearToasts();
  vi.useRealTimers();
});

function setup() {
  const world = createWorld({ now: () => Date.now() });
  world.connected(() => {});
  render(
    <WorldProvider world={world}>
      <WorldNotice />
    </WorldProvider>,
  );
  return world;
}

describe("WorldNotice", () => {
  it("shows a capacity rejection as an i18n alert that stays", () => {
    const world = setup();
    act(() => world.receive(m.error("WLD-001")));
    expect(screen.getByRole("alert").textContent).toBe(t("world.error.full"));
    act(() => vi.advanceTimersByTime(10_000));
    expect(screen.getByRole("alert").textContent).toBe(t("world.error.full"));
  });

  it("shows a rate-limit reply briefly, then dismisses it", () => {
    const world = setup();
    act(() => world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] })));
    act(() => world.receive(m.error("WLD-004")));
    expect(screen.getByRole("status").textContent).toContain(t("world.error.tooFast"));

    act(() => vi.advanceTimersByTime(4000));
    expect(world.store.getState().notice).toBeNull();
  });

  it("falls back to a generic text for unknown codes", () => {
    const world = setup();
    act(() => world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] })));
    act(() => world.receive(m.error("WLD-999")));
    expect(screen.getByRole("status").textContent).toContain(t("world.error.generic"));
  });

  it("says nothing before the first connection (M9)", () => {
    const world = createWorld({ now: () => 0 });
    render(
      <WorldProvider world={world}>
        <WorldNotice />
      </WorldProvider>,
    );
    expect(screen.getByRole("status").textContent).toBe("");
  });

  it("says when it is resyncing (M4)", () => {
    const world = setup();
    act(() => world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] })));
    act(() => world.receive(m.joined({ seq: 5 }, { userId: "u2" })));
    expect(screen.getByRole("status").textContent).toContain(t("world.status.resyncing"));
  });

  it("says when it is joining or reconnecting", () => {
    const world = setup();
    expect(screen.getByRole("status").textContent).toContain(t("world.status.joining"));
    act(() => world.disconnected());
    expect(screen.getByRole("status").textContent).toContain(t("world.status.offline"));
  });

  it("4409: says the world is open in another tab, hides the reconnecting status, and offers to use it here", () => {
    const world = setup();
    act(() => world.disconnected());
    const useHere = vi.fn();
    act(() => useConnectionStore.setState({ replaced: { useHere } }));

    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain(t("connection.replaced.body"));
    expect(screen.queryByText(t("world.status.offline"))).toBeNull();
    const button = screen.getByRole("button", { name: t("connection.replaced.useHere") });
    expect(button.className).toMatch(/\bmin-h-10\b/u);

    act(() => button.click());
    expect(useHere).toHaveBeenCalledTimes(1);
  });
});

it("announces interaction feedback in a hidden polite region, replaces it, and clears it", () => {
  const world = setup();
  act(() => world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] })));
  act(() => { world.rememberInteraction("door", { x: 336, y: 144 }); world.useDoor("studio:3"); });
  const live = document.querySelector(".sr-only[aria-live='polite']");
  expect(live?.textContent).toBe(t("world.studio.error.empty"));
  expect(world.store.getState().notice?.anchor).toEqual({ x: 336, y: 144 });
  expect(screen.getByRole("status").textContent).not.toContain(t("world.studio.error.empty"));
  act(() => { world.rememberInteraction("seat", { x: 80, y: 160 }); world.receive(m.error("WLD-011")); });
  expect(live?.textContent).toBe(t("world.error.seatTaken"));
  act(() => vi.advanceTimersByTime(2400));
  expect(live?.textContent).toBe("");
});

it("briefly confirms recovery, then reveals deferred global feedback", () => {
  const world = setup();
  act(() => world.disconnected());
  act(() => world.receive(m.error("WLD-004")));
  expect(screen.getByRole("status").textContent).toBe(t("world.status.offline"));
  act(() => world.connected(() => {}));
  act(() => world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] })));
  expect(screen.getByRole("status").textContent).toBe(t("world.status.reconnected"));
  act(() => vi.advanceTimersByTime(1800));
  expect(screen.getByRole("status").textContent).toContain(t("world.error.tooFast"));
});

it("shows a kicked ban as a centred noninteractive two-line notice", () => {
  const world = setup();
  act(() => world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] })));
  act(() => world.store.setState({ notice: { id: 99, code: "studio-kicked", minutes: 30 } }));
  expect(screen.getByText(t("management.notice.kicked"))).toBeTruthy();
  expect(screen.getByText(t("management.notice.kickedBan", { minutes: 30 }))).toBeTruthy();
  expect(screen.queryByRole("button")).toBeNull();
  act(() => vi.advanceTimersByTime(2800));
  expect(screen.queryByText(t("management.notice.kicked"))).toBeNull();
});
it("shows banned-entry remaining minutes in the centre", () => {
  const world = setup();
  act(() => world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] })));
  act(() => world.store.setState({ notice: { id: 100, code: "STU-024", minutes: 23 } }));
  expect(screen.getByText(t("management.notice.banned", { minutes: 23 }))).toBeTruthy();
});

it.each([
  ["SOC-009", "친구만 작업실을 방문할 수 있어요"],
  ["SOC-010", "방문할 작업실이 없어요"],
  ["STU-001", t("world.studio.error.full")],
  ["STU-005", t("world.studio.error.empty")],
  ["STU-004", t("world.studio.error.tooManyAttempts")],
  ["COM-503", t("world.error.generic")],
])("visit refusal %s uses a global toast and keeps the current place", (code, message) => {
  const world = setup();
  act(() => world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [{ userId: "u1" }] })));
  const floor = world.store.getState().floor;
  act(() => {
    world.rememberInteraction("door", { x: 20, y: 20 });
    world.visitFriendStudio({ userId: "friend", owner: "민트", name: "작업실", floorNumber: 3 });
    world.receive(m.error(code));
  });
  expect(screen.getByRole("status").textContent).toContain(message);
  expect(world.store.getState().entry).toBeNull();
  expect(world.store.getState().floor).toEqual(floor);
  world.dispose();
});
