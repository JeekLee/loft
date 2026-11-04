// @vitest-environment jsdom
import { describe, expect, it, vi } from "vitest";

import { createWorld } from "@/entities/world";
import { recordClientEvent } from "@/shared/lib/telemetry";
import { worldMessages as m } from "@/shared/api/mocks";

import { createMapSession, type MapStatus } from "./map-session";
import { loadTestMap } from "./testing/maps";
import { type LoaderLike, startLoading } from "./texture-load";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const EVENTS = { complete: "complete", fileError: "loaderror" };

/** A Phaser-loader stand-in: `start()` runs the scripted emits (Phaser sends COMPLETE even after a file error). */
function stubLoader(script: (emit: (event: string, ...args: unknown[]) => void) => void) {
  const listeners = new Map<string, Set<(...args: unknown[]) => void>>();
  const emit = (event: string, ...args: unknown[]) => {
    for (const fn of [...(listeners.get(event) ?? [])]) fn(...args);
  };
  const loader: LoaderLike & { count(): number } = {
    once(event, fn) {
      const wrapped = (...args: unknown[]) => {
        listeners.get(event)?.delete(wrapped);
        fn(...args);
      };
      Object.defineProperty(wrapped, "original", { value: fn });
      if (!listeners.has(event)) listeners.set(event, new Set());
      listeners.get(event)!.add(wrapped);
    },
    off(event, fn) {
      for (const l of listeners.get(event) ?? []) {
        if (l === fn || (l as { original?: unknown }).original === fn) listeners.get(event)!.delete(l);
      }
    },
    start: () => script(emit),
    count: () => [...listeners.values()].reduce((n, set) => n + set.size, 0),
  };
  return loader;
}

describe("startLoading", () => {
  it("resolves when every file loads", async () => {
    const loader = stubLoader((emit) => emit("complete"));
    await expect(startLoading(loader, EVENTS)).resolves.toBeUndefined();
    expect(loader.count()).toBe(0);
  });

  it("rejects on a file load error even though COMPLETE follows (KI-010)", async () => {
    const loader = stubLoader((emit) => {
      emit("loaderror", { key: "tile:/assets/art/tiles/missing.png", src: "/assets/art/tiles/missing.png" });
      emit("complete");
    });
    await expect(startLoading(loader, EVENTS)).rejects.toThrow("/assets/art/tiles/missing.png");
    expect(loader.count()).toBe(0);
  });

  it("a map session whose renderer hits a tile 404 shows the error state and records the failure", async () => {
    const hall = await loadTestMap("hall-1f");
    const world = createWorld({ now: () => 0, schedule: () => () => {} });
    world.connected(() => {});
    world.receive(m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me", x: 304, y: 165 }] }));
    const statuses: MapStatus[] = [];
    const session = createMapSession({
      world,
      renderer: {
        prepare: () =>
          startLoading(
            stubLoader((emit) => {
              emit("loaderror", { key: "tile:/x.png", src: "/x.png" });
              emit("complete");
            }),
            EVENTS,
          ),
        show: vi.fn(),
        clear: vi.fn(),
      },
      target: window,
      onStatus: (s) => statuses.push(s),
      onDoor: vi.fn(),
      onHint: vi.fn(),
      loadMap: async () => hall,
      loadManifest: async () => ({}) as never,
    });
    await vi.waitFor(() => expect(statuses.at(-1)).toEqual({ kind: "error" }));
    expect(recordClientEvent).toHaveBeenCalledWith(
      "world_map_load_failed",
      expect.objectContaining({ mapId: "hall-1f", reason: expect.stringContaining("/x.png") }),
    );
    session.dispose();
  });
});
