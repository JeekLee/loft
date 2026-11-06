import { afterEach, describe, expect, it, vi } from "vitest";
import { worldMessages as m } from "@/shared/api/mocks";
import { createWorld } from "./world";

afterEach(() => vi.useRealTimers());

describe("interaction reply anchors", () => {
  it.each(["STU-001", "STU-002", "STU-003", "STU-004", "STU-005", "STU-006", "STU-007", "WLD-007", "WLD-008", "WLD-010", "WLD-011"])("remembers the target for %s and expires feedback after 2.4s", code => {
    vi.useFakeTimers();
    const world = createWorld({ now: () => Date.now() });
    const kind = code.startsWith("STU-") ? "door" : ["WLD-007", "WLD-008"].includes(code) ? "elevator" : "seat";
    world.rememberInteraction(kind, { x: 336, y: 112 });
    world.receive(m.error(code));
    expect(world.store.getState().notice).toMatchObject({ code, anchor: { x: 336, y: 112 } });
    vi.advanceTimersByTime(2400);
    expect(world.store.getState().notice).toBeNull();
    world.dispose();
  });
  it("falls back globally for missing, stale, disconnected or mismatched targets", () => {
    let time = 0;
    const world = createWorld({ now: () => time });
    world.receive(m.error("STU-006"));
    expect(world.store.getState().notice?.anchor).toBeUndefined();
    world.rememberInteraction("seat", { x: 80, y: 160 });
    world.receive(m.error("STU-006"));
    expect(world.store.getState().notice?.anchor).toBeUndefined();
    world.rememberInteraction("seat", { x: 80, y: 160 });
    time = 11000;
    world.receive(m.error("WLD-011"));
    expect(world.store.getState().notice?.anchor).toBeUndefined();
    world.rememberInteraction("seat", { x: 80, y: 160 });
    world.disconnected();
    world.receive(m.error("WLD-011"));
    expect(world.store.getState().notice?.anchor).toBeUndefined();
    world.dispose();
  });
});
