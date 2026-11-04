// @vitest-environment jsdom
import { StudioSlotState } from "@loft/protocol";
import { act, cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";

import { type Voice, VoiceProvider } from "@/entities/voice";
import { createWorld, WorldProvider } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { i18n, t } from "@/shared/lib/i18n";

import type { MapEngineOptions } from "./engine";
import { WorldMap } from "./WorldMap";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));
// Rule 11: the studios flag per test (build-time `features`; on in Vitest via .env.test).
const flags = vi.hoisted(() => ({ studios: true }));
vi.mock("@/shared/config/features", () => ({ features: flags }));

afterEach(() => {
  cleanup();
  flags.studios = true;
});

function renderMap(snapshot = m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me" }] }), voice: Voice | null = null) {
  const world = createWorld({ now: () => 0, schedule: () => () => {} });
  world.connected(() => {});
  world.receive(snapshot);
  const engine = {
    interact: vi.fn(),
    retry: vi.fn(),
    stats: vi.fn(),
    inspect: vi.fn(),
    toClient: vi.fn(),
    setOpenPrompt: vi.fn(),
    destroy: vi.fn(),
  };
  let options: MapEngineOptions | null = null;
  const loadEngine = vi.fn(async () => ({
    startMapEngine: (o: MapEngineOptions) => {
      options = o;
      return engine;
    },
  }));
  const view = render(
    <WorldProvider world={world}>
      <VoiceProvider voice={voice}>
        <WorldMap loadEngine={loadEngine} />
      </VoiceProvider>
    </WorldProvider>,
  );
  return { engine, options: () => options!, view, loadEngine, world };
}

describe("WorldMap", () => {
  it("hands the engine the voice store for the speaking ring (M3 V7), or null without voice", async () => {
    const store = { getState: vi.fn(), subscribe: vi.fn() };
    const { options } = renderMap(undefined, { store } as unknown as Voice);
    await act(async () => {});
    expect(options().voice).toBe(store);
    cleanup();
    const none = renderMap();
    await act(async () => {});
    expect(none.options().voice).toBeNull();
  });

  it("is the map region with the floor number, loading until the floor is drawn (M5)", async () => {
    const { options } = renderMap();
    expect(screen.getByRole("region", { name: t("world.map.region") }).hasAttribute("data-world-map-slot")).toBe(true);
    expect(screen.getByText(t("world.floor", { number: 1 }))).toBeTruthy();
    expect(screen.getByText(t("world.map.loading"))).toBeTruthy();
    await act(async () => {});
    // The engine runs, but the floor isn't drawn yet.
    act(() => options().onStatus({ kind: "loading" }));
    expect(screen.getByText(t("world.map.loading"))).toBeTruthy();
    act(() => options().onStatus({ kind: "ready" }));
    expect(screen.queryByText(t("world.map.loading"))).toBeNull();
  });

  it("says when the map could not load and retries on request (I3)", async () => {
    const { engine, options } = renderMap();
    await act(async () => {});
    act(() => options().onStatus({ kind: "error" }));
    expect(screen.getByRole("alert").textContent).toContain(t("world.map.loadFailed"));
    expect(screen.queryByText(t("world.map.loading"))).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: t("world.map.retry") }));
    expect(engine.retry).toHaveBeenCalledTimes(1);
    act(() => options().onStatus({ kind: "loading" }));
    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("gives the engine the translated 'E or tap to open' prompt for doors and the elevator", async () => {
    const { options } = renderMap();
    await act(async () => {});
    expect(options().openPrompt).toBe(t("world.map.openPrompt"));
  });

  it("shows what E would do as a button (touch and mouse too) that interacts", async () => {
    const { engine, options } = renderMap();
    await act(async () => {});
    act(() => options().onHint({ kind: "seat", seatId: "52" }));
    const button = screen.getByRole("button", { name: `${t("world.map.interactKey")}${t("world.map.hint.seat")}` });
    fireEvent.click(button);
    expect(engine.interact).toHaveBeenCalledTimes(1);

    act(() => options().onHint({ kind: "elevator" }));
    // The hint button is one of the three ways to open the elevator (E, a click/tap on it, this button).
    fireEvent.click(screen.getByRole("button", { name: /엘리베이터/ }));
    expect(engine.interact).toHaveBeenCalledTimes(2);
    act(() => options().onHint(null));
    expect(screen.queryByRole("button")).toBeNull();
  });

  it("flag off (rule 11): a studio door is not ready yet, then the notice clears; the engine draws no door states", async () => {
    flags.studios = false;
    vi.useFakeTimers();
    try {
      const { options } = renderMap();
      await act(async () => {});
      expect(options().studios).toBe(false);
      act(() => options().onDoor("studio:2"));
      expect(screen.getByRole("status").textContent).toBe(t("world.map.doorNotReady"));
      act(() => vi.advanceTimersByTime(3000));
      expect(screen.getByRole("status").textContent).toBe("");
    } finally {
      vi.useRealTimers();
    }
  });

  it("destroys the engine when unmounted and drops the e2e hooks that point at it (review W9 M4)", async () => {
    const { engine, view } = renderMap();
    await act(async () => {});
    const hooks = () => (window as { __LOFT_E2E__?: Record<string, unknown> }).__LOFT_E2E__ ?? {};
    expect(typeof hooks().mapView).toBe("function");
    view.unmount();
    expect(engine.destroy).toHaveBeenCalledTimes(1);
    expect(hooks().mapStats).toBeUndefined();
    expect(hooks().mapView).toBeUndefined();
    expect(hooks().mapToClient).toBeUndefined();
  });

  it("a language change re-labels the open prompt without restarting the engine (review W9 M5)", async () => {
    const { engine, loadEngine } = renderMap();
    await act(async () => {});
    try {
      i18n.addResource("en", "translation", "world.map.openPrompt", "E or tap to open");
      await act(async () => {
        await i18n.changeLanguage("en");
      });
      expect(loadEngine).toHaveBeenCalledTimes(1);
      expect(engine.destroy).not.toHaveBeenCalled();
      expect(engine.setOpenPrompt).toHaveBeenLastCalledWith("E or tap to open");
    } finally {
      await act(async () => {
        await i18n.changeLanguage("ko");
      });
      i18n.removeResourceBundle("en", "translation");
    }
  });

  describe("studios on (VITE_FEATURE_STUDIOS, M4)", () => {
    const floor2 = () =>
      m.snapshot({
        floorId: "2",
        seq: 1,
        selfUserId: "me",
        presences: [{ userId: "me" }],
        slots: [{ slot: 2, state: StudioSlotState.OCCUPIED, name: "솔의 방", studioId: "s-sol" }],
      });

    it("a door enters its studio instead of the '준비 중' notice; the engine draws door states", async () => {
      const { options, world } = renderMap(floor2());
      await act(async () => {});
      expect(options().studios).toBe(true);
      act(() => options().onDoor("studio:2"));
      expect(world.store.getState().entry).toMatchObject({ studioId: "s-sol", pending: true });
      expect(screen.queryByText(t("world.map.doorNotReady"))).toBeNull();
    });

    it("inside a studio: its name and a lock mark instead of the floor number; the exit hint says 나가기", async () => {
      const { options } = renderMap(
        m.snapshot({
          studio: { studioId: "s1", name: "비밀 작업실", locked: true },
          seq: 1,
          selfUserId: "me",
          presences: [{ userId: "me" }],
        }),
      );
      await act(async () => {});
      expect(screen.getByText("비밀 작업실")).toBeTruthy();
      expect(screen.getByText(t("world.studio.locked"))).toBeTruthy();
      expect(screen.queryByText(t("world.floor", { number: 2 }))).toBeNull();
      act(() => options().onHint({ kind: "door", target: "exit" }));
      expect(screen.getByRole("button", { name: `${t("world.map.interactKey")}${t("world.map.hint.exit")}` })).toBeTruthy();
    });
  });
});
