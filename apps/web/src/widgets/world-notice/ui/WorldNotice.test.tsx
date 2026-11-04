// @vitest-environment jsdom
import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { WorldNotice } from "./WorldNotice";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

beforeEach(() => vi.useFakeTimers());
afterEach(() => {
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
});
