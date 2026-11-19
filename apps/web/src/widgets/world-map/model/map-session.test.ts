// @vitest-environment jsdom
import type { ClientMessage } from "@loft/protocol";
import { afterEach, describe, expect, it, vi } from "vitest";

import { type AvatarManifest, parseAvatarManifest } from "@/entities/avatar";
import { createWorld } from "@/entities/world";
import { worldMessages as m } from "@/shared/api/mocks";
import { recordClientEvent } from "@/shared/lib/telemetry";

import type { MapModel } from "./map-format";
import { createMapSession, type MapRenderer, type MapStatus } from "./map-session";
import { loadTestMap } from "./testing/maps";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const rawManifest = import.meta.glob<string>("../../../../public/assets/art/avatar/avatar-manifest.json", {
  query: "?raw",
  import: "default",
  eager: true,
});
const manifest = parseAvatarManifest(JSON.parse(Object.values(rawManifest)[0]!));
const hall = await loadTestMap("hall-1f");
const floor2 = await loadTestMap("floor-template");
const studioMap = await loadTestMap("studio");

afterEach(() => vi.useRealTimers());

const flush = () => new Promise((resolve) => setTimeout(resolve, 0));

/** Counts window listeners added minus removed, per event type. */
function trackListeners() {
  const live = new Map<string, number>();
  const add = window.addEventListener.bind(window);
  const remove = window.removeEventListener.bind(window);
  vi.spyOn(window, "addEventListener").mockImplementation((type, listener, opts) => {
    live.set(type, (live.get(type) ?? 0) + 1);
    add(type, listener, opts);
  });
  vi.spyOn(window, "removeEventListener").mockImplementation((type, listener, opts) => {
    live.set(type, (live.get(type) ?? 0) - 1);
    remove(type, listener, opts);
  });
  return () => [...live.values()].reduce((a, b) => a + b, 0);
}

function setup(options: { loadMap?: (id: string) => Promise<MapModel>; loadManifest?: () => Promise<AvatarManifest> } = {}) {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => 0, schedule: () => () => {} });
  world.connected((message) => sent.push(message));
  // Next to bar stool seat 53 (304,137).
  world.receive(m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me", x: 304, y: 165 }] }));
  const renderer: MapRenderer & { shown: string[] } = {
    shown: [],
    prepare: vi.fn(async () => {}),
    show: vi.fn((map: MapModel, floor) => renderer.shown.push(`${map.id}@${floor.floorId}`)),
    clear: vi.fn(),
  };
  const statuses: MapStatus[] = [];
  const loadMap = vi.fn(
    options.loadMap ?? (async (id: string) => (id === "hall-1f" ? hall : id === "studio" ? studioMap : floor2)),
  );
  const session = createMapSession({
    world,
    renderer,
    target: window,
    loadMap,
    loadManifest: options.loadManifest ?? (async () => manifest),
    onStatus: (s) => statuses.push(s),
    onDoor: () => {},
    onHint: () => {},
  });
  const cases = () => sent.map((s) => s.body.case);
  return { world, session, renderer, statuses, loadMap, sent, cases };
}

const press = (code: string) => window.dispatchEvent(new KeyboardEvent("keydown", { code, bubbles: true }));

describe("map session", () => {
  it("loads the floor's map and manifest, then is ready with a controller", async () => {
    const { session, renderer, statuses } = setup();
    expect(statuses).toEqual([{ kind: "loading" }]);
    await flush();
    expect(statuses.at(-1)).toEqual({ kind: "ready" });
    expect(renderer.shown).toEqual(["hall-1f@1"]);
    expect(session.controller()).not.toBeNull();
    expect(session.manifest()).toBe(manifest);
    session.dispose();
  });

  it("rebuilds on a floor change, keyed by floor id (M4)", async () => {
    const { world, session, renderer, loadMap } = setup();
    await flush();
    world.receive(m.floorChanged("1", { seq: 4, floorId: "2", selfUserId: "me", presences: [{ userId: "me", x: 80, y: 144 }] }));
    await flush();
    expect(renderer.shown).toEqual(["hall-1f@1", "floor-template@2"]);
    expect(loadMap).toHaveBeenLastCalledWith("floor-template");
    session.dispose();
  });

  it("shares the decorated easel map between renderer and controller", async () => {
    const { world, session, renderer } = setup();
    await flush();
    world.receive(m.floorChanged("1", { seq: 4, floorId: "2", selfUserId: "me", presences: [{ userId: "me", x: 80, y: 144 }] }));
    await flush();
    const drawn = vi.mocked(renderer.show).mock.calls.at(-1)![0];
    expect(session.controller()!.map).toBe(drawn);
    expect(drawn.easels).toHaveLength(4);
    session.dispose();
  });

  it("M4: entering and leaving a studio switches to the studio map and back; another room rebuilds too", async () => {
    const { world, session, renderer } = setup();
    await flush();
    const pub = { studioId: "public-1", name: "공개 작업실 1", floorId: "1", slot: 1 };
    world.receive(m.studioEntered({ studio: pub, seq: 2, selfUserId: "me", presences: [{ userId: "me", x: 208, y: 112 }] }));
    await flush();
    expect(renderer.shown).toEqual(["hall-1f@1", "studio@1"]);
    // A re-join after the grace period may land in another room with the same map.
    world.receive(m.snapshot({ studio: { ...pub, studioId: "public-2" }, seq: 5, selfUserId: "me", presences: [{ userId: "me" }] }));
    await flush();
    expect(renderer.shown).toHaveLength(3);
    world.receive(m.studioExited("public-2", { floorId: "1", seq: 9, selfUserId: "me", presences: [{ userId: "me", x: 144, y: 112 }] }));
    await flush();
    expect(renderer.shown.at(-1)).toBe("hall-1f@1");
    session.dispose();
  });

  it("after dispose: no listeners left, E sends nothing, store changes load nothing (I1)", async () => {
    const live = trackListeners();
    const { world, session, cases, loadMap } = setup();
    await flush();
    expect(live()).toBeGreaterThan(0);
    press("KeyE");
    expect(cases().at(-1)).toBe("sit");

    session.dispose();
    expect(live()).toBe(0);
    const before = cases().length;
    press("KeyE");
    session.frame(16);
    session.interact();
    session.clickAt({ x: 64, y: 60 });
    world.receive(m.floorChanged("1", { seq: 4, floorId: "2", selfUserId: "me", presences: [{ userId: "me" }] }));
    await flush();
    expect(cases().length).toBe(before);
    expect(world.store.getState().elevator.open).toBe(false);
    expect(loadMap).toHaveBeenCalledTimes(1);
  });

  it("a load finishing after dispose builds nothing", async () => {
    let resolve: (map: MapModel) => void = () => {};
    const { session, renderer } = setup({ loadMap: () => new Promise((r) => (resolve = r)) });
    session.dispose();
    resolve(hall);
    await flush();
    expect(renderer.show).not.toHaveBeenCalled();
    expect(session.controller()).toBeNull();
  });

  it("surfaces a map load failure, records it and retries (I3)", async () => {
    let fail = true;
    const { session, statuses, renderer } = setup({
      loadMap: async () => {
        if (fail) throw new Error("HTTP 503");
        return hall;
      },
    });
    await flush();
    expect(statuses.at(-1)).toEqual({ kind: "error" });
    expect(recordClientEvent).toHaveBeenCalledWith("world_map_load_failed", expect.objectContaining({ mapId: "hall-1f" }));
    expect(session.controller()).toBeNull();

    fail = false;
    session.retry();
    expect(statuses.at(-1)).toEqual({ kind: "loading" });
    await flush();
    expect(statuses.at(-1)).toEqual({ kind: "ready" });
    expect(renderer.shown).toEqual(["hall-1f@1"]);
    session.dispose();
  });

  it("surfaces a manifest failure the same way, and retries by itself on the next snapshot", async () => {
    let fail = true;
    const { world, session, statuses } = setup({
      loadManifest: async () => {
        if (fail) throw new Error("offline");
        return manifest;
      },
    });
    await flush();
    expect(statuses.at(-1)).toEqual({ kind: "error" });
    fail = false;
    world.receive(m.snapshot({ seq: 7, selfUserId: "me", presences: [{ userId: "me", x: 304, y: 165 }] }));
    await flush();
    expect(statuses.at(-1)).toEqual({ kind: "ready" });
    session.dispose();
  });

  it("a renderer (texture) failure is an error too", async () => {
    const { session, statuses, renderer } = setup();
    vi.mocked(renderer.prepare).mockRejectedValueOnce(new Error("texture"));
    await flush();
    expect(statuses.at(-1)).toEqual({ kind: "error" });
    session.dispose();
  });
});

it("swaps a room map in place, retaining the old render until preparation completes and dropping held input", async () => {
  const live = await loadTestMap("studio-live");
  let release: () => void = () => {};
  const { world, session, renderer, loadMap, statuses, sent } = setup({ loadMap: async (id) => id === "studio-live" ? live : id === "studio" ? studioMap : hall });
  await flush();
  const studio = { studioId: "room", floorId: "2" };
  world.receive(m.studioEntered({ studio, seq: 1, selfUserId: "me", presences: [{ userId: "me", ...studioMap.spawns[0]! }] }));
  await flush();
  const clearCount = vi.mocked(renderer.clear).mock.calls.length;
  vi.mocked(renderer.prepare).mockImplementationOnce(() => new Promise<void>((resolve) => { release = resolve; }));
  // Start a walk-to-seat intent on the old map before its replacement arrives.
  const oldSeat = studioMap.seats[0]!;
  session.clickAt({ x: oldSeat.x, y: oldSeat.y });
  session.frame(16);
  press("KeyD");
  world.receive(m.studioRedesigned({ studio: { ...studio, design: "live" }, seq: 90, selfUserId: "me", presences: [{ userId: "me", ...live.spawns[0]! }] }));
  await flush();
  expect(renderer.clear).toHaveBeenCalledTimes(clearCount);
  expect(statuses.at(-1)).toEqual({ kind: "ready" });
  expect(session.controller()).toBeNull();
  release();
  await flush();
  expect(loadMap).toHaveBeenLastCalledWith("studio-live");
  expect(renderer.shown.at(-1)).toBe("studio-live@2");
  expect(session.controller()?.selfView()).toMatchObject({ x: live.spawns[0]!.x, y: live.spawns[0]!.y, moving: false });
  sent.length = 0;
  session.frame(100);
  expect(sent.filter((message) => ["move", "sit"].includes(message.body.case ?? ""))).toEqual([]);
  session.dispose();
  world.dispose();
});
