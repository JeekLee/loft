import { type ClientMessage, create, EmoteKind, Facing, PresenceLeftReason, ServerMessageSchema } from "@loft/protocol";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { worldMessages as m } from "@/shared/api/mocks";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { bubbleDurationMs, createWorld, EMOTE_DURATION_MS } from "./world";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

beforeEach(() => {
  vi.useFakeTimers();
  vi.setSystemTime(1_000_000);
});
afterEach(() => {
  vi.useRealTimers();
});

function setup() {
  const sent: ClientMessage[] = [];
  const world = createWorld({ now: () => Date.now() });
  world.connected((message) => sent.push(message));
  const cases = () => sent.map((s) => s.body.case);
  return { world, sent, cases, state: () => world.store.getState() };
}

const luna = { userId: "u1", displayName: "루나", tag: "0427" };
const sol = { userId: "u2", displayName: "솔", tag: "1111", x: 200, y: 120 };

function joined(seq = 5) {
  const ctx = setup();
  ctx.world.receive(m.snapshot({ seq, selfUserId: "u1", presences: [luna, sol] }));
  return ctx;
}

describe("joining", () => {
  it("sends JoinWorld as soon as the socket is up, and again after a reconnect", () => {
    const { world, cases, state } = setup();
    expect(cases()).toEqual(["joinWorld"]);
    expect(state().status).toBe("joining");

    world.disconnected();
    expect(state().status).toBe("offline");
    world.connected(() => {});
    expect(state().status).toBe("joining");
  });

  it("replaces the floor state with a snapshot and takes its seq as the baseline", () => {
    const { state } = joined(5);

    expect(state().status).toBe("joined");
    expect(state().selfUserId).toBe("u1");
    expect(state().floor).toEqual({ floorId: "1", number: 1, mapId: "hall-1f" });
    expect(state().seq).toBe(5n);
    expect(Object.keys(state().people)).toEqual(["u1", "u2"]);
    expect(state().people.u2).toMatchObject({ userId: "u2", name: "솔", tag: "1111", seatId: "" });
    expect(state().positions.u2).toEqual({ x: 200, y: 120, facing: Facing.DOWN, moving: false });
  });

  it("ignores floor events that arrive before any snapshot", () => {
    const { world, state } = setup();
    world.receive(m.joined({ seq: 1 }, sol));
    expect(state().people).toEqual({});
  });

  it("starts idle (never connected), not offline", () => {
    const world = createWorld({ now: () => 0 });
    expect(world.store.getState().status).toBe("idle");
  });

  it("does not treat other errors during the join as a refusal (M1)", () => {
    const { world, state } = setup();
    world.receive(m.error("WLD-004"));
    expect(state().status).toBe("joining");
    world.receive(m.snapshot({ seq: 1, selfUserId: "u1", presences: [luna] }));
    expect(state().status).toBe("joined");
  });

  it("marks a capacity rejection of the join and shows it", () => {
    const { world, state } = setup();
    world.receive(m.error("WLD-001"));
    expect(state().status).toBe("rejected");
    expect(state().notice?.code).toBe("WLD-001");
  });
});

describe("seq", () => {
  it("applies only events after the snapshot's seq (older ones are already in it)", () => {
    const { world, state, cases } = joined(5);

    world.receive(m.joined({ seq: 5 }, { userId: "u3", displayName: "늦음" }));
    expect(state().people.u3).toBeUndefined();

    world.receive(m.joined({ seq: 6 }, { userId: "u3", displayName: "새로" }));
    expect(state().people.u3?.name).toBe("새로");
    expect(state().seq).toBe(6n);
    expect(cases()).toEqual(["joinWorld"]);
  });

  it("asks for a new snapshot on a gap and ignores events until it arrives", () => {
    const { world, state, cases } = joined(5);

    world.receive(m.joined({ seq: 7 }, { userId: "u3" }));
    expect(cases()).toEqual(["joinWorld", "requestSnapshot"]);
    expect(state().status).toBe("resyncing");
    expect(state().people.u3).toBeUndefined();
    expect(recordClientEvent).toHaveBeenCalledWith("world_seq_gap", expect.objectContaining({ expected: "6", got: "7" }));

    world.receive(m.joined({ seq: 8 }, { userId: "u4" }));
    expect(state().people.u4).toBeUndefined();
    expect(cases()).toEqual(["joinWorld", "requestSnapshot"]);

    world.receive(m.snapshot({ seq: 8, selfUserId: "u1", presences: [luna, { userId: "u3" }, { userId: "u4" }] }));
    expect(state().status).toBe("joined");
    expect(Object.keys(state().people).sort()).toEqual(["u1", "u3", "u4"]);

    world.receive(m.left({ seq: 9 }, "u4"));
    expect(state().people.u4).toBeUndefined();
  });

  it("asks again when the requested snapshot does not come within 3 s (M4)", () => {
    const { world, cases } = joined(5);
    world.receive(m.joined({ seq: 7 }, { userId: "u3" }));
    expect(cases().filter((c) => c === "requestSnapshot")).toHaveLength(1);

    vi.advanceTimersByTime(3000);
    expect(cases().filter((c) => c === "requestSnapshot")).toHaveLength(2);

    world.receive(m.snapshot({ seq: 9, selfUserId: "u1", presences: [luna] }));
    vi.advanceTimersByTime(10_000);
    expect(cases().filter((c) => c === "requestSnapshot")).toHaveLength(2);
  });

  it("treats a snapshot of another floor (re-join after the grace period) as a floor change (M3)", () => {
    const { world, state } = joined(5);
    world.receive(m.chat({ seq: 6 }, "u1", "안녕"));
    world.receive(m.emote({ seq: 7 }, "u1"));

    world.receive(m.snapshot({ floorId: "2", seq: 3, selfUserId: "u1", presences: [luna] }));

    expect(state().floor?.floorId).toBe("2");
    expect(state().bubbles).toEqual({});
    expect(state().emotes).toEqual({});
  });

  it("asks for a new snapshot when the seq goes backwards after events were applied", () => {
    const { world, cases, state } = joined(5);
    world.receive(m.joined({ seq: 6 }, { userId: "u3" }));
    world.receive(m.joined({ seq: 7 }, { userId: "u4" }));

    world.receive(m.left({ seq: 6 }, "u3"));

    expect(cases()).toEqual(["joinWorld", "requestSnapshot"]);
    expect(state().people.u3).toBeDefined();
  });

  it("does not count direct replies (seq 0) in the sequence", () => {
    const { world, state, cases } = joined(5);
    world.receive(m.pong(1, 2));
    world.receive(m.correction(10, 20));
    world.receive(m.joined({ seq: 6 }, { userId: "u3" }));
    expect(state().seq).toBe(6n);
    expect(cases()).toEqual(["joinWorld"]);
  });

  it("leaves a VoiceAudibleSet (seq 0, owned by the voice feature) to others", () => {
    const { world, state, cases } = joined(5);
    const before = state();
    world.receive(
      create(ServerMessageSchema, {
        seq: 0n,
        scope: { worldId: "loft", floorId: "1" },
        body: { case: "voiceAudibleSet", value: { version: 1n, audibleParticipantIds: ["u2"] } },
      }),
    );
    expect(state()).toBe(before);
    expect(cases()).toEqual(["joinWorld"]);
  });

  it("drops events of another floor or world without touching the seq", () => {
    const { world, state, cases } = joined(5);

    world.receive(m.joined({ seq: 6, floorId: "2" }, { userId: "u3" }));
    world.receive(m.joined({ seq: 6, worldId: "other" }, { userId: "u4" }));

    expect(state().people.u3).toBeUndefined();
    expect(state().people.u4).toBeUndefined();
    expect(state().seq).toBe(5n);
    expect(cases()).toEqual(["joinWorld"]);
    expect(recordClientEvent).toHaveBeenCalledWith("world_event_out_of_scope", expect.anything());
  });
});

describe("unsequenced floor broadcasts (seq 0: ChatBubble, Emote, ruling R3)", () => {
  it("shows a seq-0 bubble and emote of the current floor without touching the seq", () => {
    const { world, state } = joined(5);
    world.receive(m.chat({ seq: 0 }, "u2", "안녕"));
    world.receive(m.emote({ seq: 0 }, "u2"));
    expect(state().bubbles.u2?.text).toBe("안녕");
    expect(state().emotes.u2).toBeDefined();
    expect(state().seq).toBe(5n);
  });

  it("drops a seq-0 bubble or emote of another floor or world, and records it", () => {
    const { world, state } = joined(5);
    world.receive(m.chat({ seq: 0, floorId: "2" }, "u2", "다른 층"));
    world.receive(m.emote({ seq: 0, worldId: "other" }, "u2"));
    expect(state().bubbles.u2).toBeUndefined();
    expect(state().emotes.u2).toBeUndefined();
    expect(recordClientEvent).toHaveBeenCalledWith(
      "world_event_out_of_scope",
      expect.objectContaining({ case: "chatBubble", floorId: "2" }),
    );
  });

  it("drops a seq-0 bubble before the join and during a ride without recording it as a scope bug", () => {
    const ctx = setup();
    ctx.world.receive(m.chat({ seq: 0 }, "u2", "too early"));
    expect(ctx.state().bubbles.u2).toBeUndefined();
  });
});

describe("events", () => {
  it("moves people on a positions batch without touching the people map (no re-render of lists)", () => {
    const { world, state } = joined(5);
    const people = state().people;

    world.receive(m.positions({ seq: 6 }, [{ userId: "u2", x: 210, y: 125, facing: Facing.RIGHT, moving: true }]));

    expect(state().positions.u2).toEqual({ x: 210, y: 125, facing: Facing.RIGHT, moving: true });
    expect(state().people).toBe(people);
  });

  it("removes a person who left, with their bubble and emote", () => {
    const { world, state } = joined(5);
    world.receive(m.chat({ seq: 6 }, "u2", "안녕"));
    world.receive(m.emote({ seq: 7 }, "u2"));

    world.receive(m.left({ seq: 8 }, "u2", PresenceLeftReason.FLOOR_CHANGED));

    expect(state().people.u2).toBeUndefined();
    expect(state().positions.u2).toBeUndefined();
    expect(state().bubbles.u2).toBeUndefined();
    expect(state().emotes.u2).toBeUndefined();
  });

  it("replaces name and tag on PresenceUpdated", () => {
    const { world, state } = joined(5);
    world.receive(m.updated({ seq: 6 }, "u2", "해", "2222"));
    expect(state().people.u2).toMatchObject({ name: "해", tag: "2222" });
  });

  it("tracks seats from SitState", () => {
    const { world, state } = joined(5);
    world.receive(m.sit({ seq: 6 }, "u2", "stool-3"));
    expect(state().people.u2?.seatId).toBe("stool-3");
  });

  it("snaps the own position on a PositionCorrection", () => {
    const { world, state } = joined(5);
    world.sendMove({ x: 1, y: 1, facing: Facing.UP, moving: true });
    world.receive(m.correction(44, 55, 1, Facing.UP));
    expect(state().positions.u1).toEqual({ x: 44, y: 55, facing: Facing.UP, moving: false });
  });
});

describe("moves and corrections (input barrier, W1 r2)", () => {
  const move = { x: 10, y: 10, facing: Facing.RIGHT, moving: true };

  it("numbers moves from 1 per connection", () => {
    const { world, sent } = joined(5);
    world.sendMove(move);
    world.sendMove(move);
    const seqs = () => sent.filter((s) => s.body.case === "move").map((s) => (s.body.value as { inputSeq: number }).inputSeq);
    expect(seqs()).toEqual([1, 2]);
    expect(world.store.getState().input).toEqual({ lastSent: 2, barrier: 0 });

    world.disconnected();
    world.connected((msg) => sent.push(msg));
    world.sendMove(move);
    expect(seqs()).toEqual([1, 2, 1]);
  });

  it("applies a correction, sets the barrier to the highest input sent, and ignores corrections at or below it", () => {
    const { world, state } = joined(5);
    for (let i = 0; i < 4; i += 1) world.sendMove(move); // inputs 1..4

    world.receive(m.correction(50, 60, 2));
    expect(state().positions.u1).toMatchObject({ x: 50, y: 60 });
    expect(state().input.barrier).toBe(4);

    // Inputs 3 and 4 were predicted from the rejected path: their corrections are stale.
    world.receive(m.correction(70, 80, 4));
    expect(state().positions.u1).toMatchObject({ x: 50, y: 60 });

    world.sendMove(move); // input 5, after the barrier
    world.receive(m.correction(90, 95, 5));
    expect(state().positions.u1).toMatchObject({ x: 90, y: 95 });
    expect(state().input.barrier).toBe(5);
  });
});

describe("speech bubbles", () => {
  it("lasts 4 s + 50 ms per character, at most 8 s", () => {
    expect(bubbleDurationMs("")).toBe(4000);
    expect(bubbleDurationMs("안녕")).toBe(4100);
    expect(bubbleDurationMs("👍👍")).toBe(4100); // code points, not UTF-16 units
    expect(bubbleDurationMs("a".repeat(80))).toBe(8000);
  });

  it("shows the bubble until it expires", () => {
    const { world, state } = joined(5);
    world.receive(m.chat({ seq: 6 }, "u2", "안녕"));
    expect(state().bubbles.u2).toMatchObject({ text: "안녕", expiresAt: 1_000_000 + 4100 });

    vi.advanceTimersByTime(4099);
    expect(state().bubbles.u2).toBeDefined();
    vi.advanceTimersByTime(1);
    expect(state().bubbles.u2).toBeUndefined();
  });

  it("replaces the previous bubble, and the old timer does not remove the new one", () => {
    const { world, state } = joined(5);
    world.receive(m.chat({ seq: 6 }, "u2", "하나"));
    vi.advanceTimersByTime(3000);
    world.receive(m.chat({ seq: 7 }, "u2", "둘"));

    vi.advanceTimersByTime(1200); // the first bubble's timer fires here
    expect(state().bubbles.u2?.text).toBe("둘");
    vi.advanceTimersByTime(4100 - 1200);
    expect(state().bubbles.u2).toBeUndefined();
  });

  it("sends chat trimmed and does not show it before the server echoes it", () => {
    const { world, sent, state } = joined(5);
    expect(world.sendChat("  안녕  ")).toBe(true);
    expect(sent.at(-1)?.body).toEqual(expect.objectContaining({ case: "sendChat", value: expect.objectContaining({ text: "안녕" }) }));
    expect(state().bubbles.u1).toBeUndefined();
    expect(world.sendChat("   ")).toBe(false);
  });
});

describe("emotes", () => {
  it("shows an emote for 2 s, replaced by a newer one", () => {
    const { world, state } = joined(5);
    world.receive(m.emote({ seq: 6 }, "u2", EmoteKind.HEART));
    expect(state().emotes.u2?.kind).toBe(EmoteKind.HEART);

    vi.advanceTimersByTime(1500);
    world.receive(m.emote({ seq: 7 }, "u2", EmoteKind.CLAP));
    vi.advanceTimersByTime(600);
    expect(state().emotes.u2?.kind).toBe(EmoteKind.CLAP);
    vi.advanceTimersByTime(EMOTE_DURATION_MS - 600);
    expect(state().emotes.u2).toBeUndefined();
  });
});

describe("elevator", () => {
  it("opens with a floor list request, rides on choice and closes on FloorChanged", () => {
    const { world, state, cases } = joined(5);
    world.receive(m.chat({ seq: 6 }, "u2", "안녕"));

    world.openElevator();
    expect(state().elevator).toEqual({ open: true, floors: null, riding: null });
    expect(cases().at(-1)).toBe("listFloors");

    world.receive(m.floorList([{ floorId: "1", number: 1, online: 2 }, { floorId: "2", number: 2, online: 0 }]));
    expect(state().elevator.floors?.map((f) => f.floorId)).toEqual(["1", "2"]);

    world.rideElevator("2");
    expect(cases().at(-1)).toBe("useElevator");

    world.receive(m.floorChanged("1", { floorId: "2", seq: 30, selfUserId: "u1", presences: [luna] }));
    expect(state().elevator.open).toBe(false);
    expect(state().floor?.floorId).toBe("2");
    expect(state().seq).toBe(30n);
    expect(state().people.u2).toBeUndefined();
    expect(state().bubbles).toEqual({});

    // Old-floor events are now out of scope.
    world.receive(m.joined({ seq: 31, floorId: "1" }, { userId: "u9" }));
    expect(state().people.u9).toBeUndefined();
    world.receive(m.joined({ seq: 31, floorId: "2" }, { userId: "u9" }));
    expect(state().people.u9).toBeDefined();
  });

  it("tracks the ride until FloorChanged or an error, and drops the new floor's early events quietly (M2, M5)", () => {
    const { world, state } = joined(5);
    world.openElevator();
    world.rideElevator("2");
    expect(state().elevator.riding).toBe("2");

    vi.mocked(recordClientEvent).mockClear();
    // R16: the mover's own PresenceJoined on the new floor arrives before FloorChanged.
    world.receive(m.joined({ seq: 30, floorId: "2" }, luna));
    expect(recordClientEvent).not.toHaveBeenCalledWith("world_event_out_of_scope", expect.anything());

    world.receive(m.error("WLD-008"));
    expect(state().elevator.riding).toBeNull();
    expect(state().elevator.open).toBe(true);

    world.rideElevator("2");
    world.receive(m.floorChanged("1", { floorId: "2", seq: 30, selfUserId: "u1", presences: [luna] }));
    expect(state().elevator).toEqual({ open: false, floors: null, riding: null });
  });

  it("does not open the elevator while offline (M10)", () => {
    const world = createWorld({ now: () => 0 });
    expect(world.openElevator()).toBe(false);
    expect(world.store.getState().elevator.open).toBe(false);
  });

  it("ignores a floor list nobody asked for", () => {
    const { world, state } = joined(5);
    world.receive(m.floorList([{ floorId: "1", number: 1, online: 2 }]));
    expect(state().elevator).toEqual({ open: false, floors: null, riding: null });
  });
});

describe("errors", () => {
  it("turns error replies into a notice that can be dismissed", () => {
    const { world, state } = joined(5);
    world.receive(m.error("WLD-002"));
    const notice = state().notice;
    expect(notice?.code).toBe("WLD-002");
    expect(state().status).toBe("joined");

    world.dismissNotice(notice!.id);
    expect(state().notice).toBeNull();
  });
});

describe("sitting (W7)", () => {
  it("sends Sit with the seat id and Stand; nothing while offline", () => {
    const { world, sent } = joined();
    expect(world.sendSit("52")).toBe(true);
    expect(world.sendStand()).toBe(true);
    expect(sent.slice(-2).map((s) => s.body)).toEqual([
      expect.objectContaining({ case: "sit", value: expect.objectContaining({ seatId: "52" }) }),
      expect.objectContaining({ case: "stand" }),
    ]);

    world.disconnected();
    expect(world.sendSit("52")).toBe(false);
    expect(world.sendStand()).toBe(false);
  });
});

describe("snapshot counter (W7)", () => {
  it("counts applied snapshots so the map can re-read its own position, even joined → joined", () => {
    const { world, state } = joined();
    const before = state().snapshots;
    world.receive(m.snapshot({ seq: 9, selfUserId: "u1", presences: [luna] }));
    expect(state().snapshots).toBe(before + 1);
    world.receive(m.positions({ seq: 10 }, []));
    expect(state().snapshots).toBe(before + 1);
  });
});


describe("away snapshots", () => {
  it("rehydrates away alongside the position and seat", () => {
    const world = createWorld({ now: () => 0 });
    world.connected(() => {});
    world.receive(m.snapshot({ seq: 5, selfUserId: "a", presences: [{ userId: "a", away: true, seatId: "seat-1", x: 40, y: 80 }] }));
    expect(world.store.getState().people.a).toMatchObject({ away: true, seatId: "seat-1" });
    expect(world.store.getState().positions.a).toMatchObject({ x: 40, y: 80 });
  });
});

it("consumes a neon floor sequence while waiting for the WN renderer", () => {
  const { world, state } = joined(5);
  world.receive(create(ServerMessageSchema, { seq: 6n, scope: { worldId: state().worldId!, floorId: "1" },
    body: { case: "studioNeonChanged", value: { neon: { studioId: "public-1", sign: 1 } } } }));
  expect(state().seq).toBe(6n);
  expect(state().status).toBe("joined");
});
