import { create, VoiceAudibleSetSchema } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { createAudibleSetTracker, toAudibleSet } from "./audible-set";

const message = (version: number, audible: string[], sameRoom: string[] = []) =>
  create(VoiceAudibleSetSchema, {
    version: BigInt(version),
    audibleParticipantIds: audible,
    allowedListenerIds: audible,
    sameRoomParticipantIds: sameRoom,
    fullGainRadiusPx: 64,
    enterRadiusPx: 160,
    leaveRadiusPx: 192,
  });

describe("toAudibleSet", () => {
  it("copies the ids and the radii", () => {
    const set = toAudibleSet(message(3, ["a", "b"], ["b"]));
    expect(set.version).toBe(3n);
    expect([...set.audible]).toEqual(["a", "b"]);
    expect([...set.sameRoom]).toEqual(["b"]);
    expect(set.radii).toEqual({ fullGainRadiusPx: 64, enterRadiusPx: 160, leaveRadiusPx: 192 });
  });

  it("keeps same-room ids only when they are audible", () => {
    expect([...toAudibleSet(message(1, ["a"], ["a", "z"])).sameRoom]).toEqual(["a"]);
  });
});

describe("createAudibleSetTracker", () => {
  it("applies only versions newer than the last applied one", () => {
    const tracker = createAudibleSetTracker();
    expect(tracker.accept(message(5, ["a"]))?.version).toBe(5n);
    expect(tracker.accept(message(5, ["b"]))).toBeNull();
    expect(tracker.accept(message(4, ["b"]))).toBeNull();
    expect(tracker.accept(message(9, ["c"]))?.version).toBe(9n);
    expect(tracker.lastApplied()).toBe(9n);
  });

  it("starts from 0 again after a reset (new connection, JoinWorld, floor change)", () => {
    const tracker = createAudibleSetTracker();
    tracker.accept(message(9, ["a"]));
    tracker.reset();
    expect(tracker.lastApplied()).toBe(0n);
    expect(tracker.accept(message(2, ["a"]))?.version).toBe(2n);
  });

  it("drops version 0 (the server starts at 1)", () => {
    expect(createAudibleSetTracker().accept(message(0, ["a"]))).toBeNull();
  });
});
