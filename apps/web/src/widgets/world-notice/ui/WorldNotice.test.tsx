// @vitest-environment jsdom
import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { useConnectionStore } from "@/entities/connection";
import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { WorldNotice } from "./WorldNotice";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
  useConnectionStore.setState({ replaced: null });
  cleanup();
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
