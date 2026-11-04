// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import type { MapEngineOptions } from "./engine";
import { WorldMap } from "./WorldMap";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

afterEach(cleanup);

function renderMap() {
  const world = createWorld({ now: () => 0, schedule: () => () => {} });
  world.connected(() => {});
  world.receive(m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me" }] }));
  const engine = { interact: vi.fn(), stats: vi.fn(), destroy: vi.fn() };
  let options: MapEngineOptions | null = null;
  const loadEngine = vi.fn(async () => ({
    startMapEngine: (o: MapEngineOptions) => {
      options = o;
      return engine;
    },
  }));
  const view = render(
    <WorldProvider world={world}>
      <WorldMap loadEngine={loadEngine} />
    </WorldProvider>,
  );
  return { engine, options: () => options!, view, loadEngine };
}

describe("WorldMap", () => {
  it("is the map region with the floor number, loading until the engine runs", async () => {
    renderMap();
    expect(screen.getByRole("region", { name: t("world.map.region") }).hasAttribute("data-world-map-slot")).toBe(true);
    expect(screen.getByText(t("world.floor", { number: 1 }))).toBeTruthy();
    expect(screen.getByText(t("world.map.loading"))).toBeTruthy();
    await act(async () => {});
    expect(screen.queryByText(t("world.map.loading"))).toBeNull();
  });

  it("shows what E would do as a button (touch and mouse too) that interacts", async () => {
    const { engine, options } = renderMap();
    await act(async () => {});
    act(() => options().onHint({ kind: "seat", seatId: "52" }));
    const button = screen.getByRole("button", { name: `${t("world.map.interactKey")}${t("world.map.hint.seat")}` });
    fireEvent.click(button);
    expect(engine.interact).toHaveBeenCalledTimes(1);

    act(() => options().onHint({ kind: "elevator" }));
    expect(screen.getByRole("button", { name: /엘리베이터/ })).toBeTruthy();
    act(() => options().onHint(null));
    expect(screen.queryByRole("button")).toBeNull();
  });

  it("says a studio door is not ready yet, then clears the notice", async () => {
    vi.useFakeTimers();
    try {
      const { options } = renderMap();
      await act(async () => {});
      act(() => options().onDoor("studio:2"));
      expect(screen.getByRole("status").textContent).toBe(t("world.map.doorNotReady"));
      act(() => vi.advanceTimersByTime(3000));
      expect(screen.getByRole("status").textContent).toBe("");
    } finally {
      vi.useRealTimers();
    }
  });

  it("destroys the engine when unmounted", async () => {
    const { engine, view } = renderMap();
    await act(async () => {});
    view.unmount();
    expect(engine.destroy).toHaveBeenCalledTimes(1);
  });
});
