import type { MessageInitShape } from "@bufbuild/protobuf";
import { describe, expect, it } from "vitest";
import {
  ClientMessageSchema,
  EmoteKind,
  Facing,
  PresenceLeftReason,
  ServerMessageSchema,
  StudioSlotState,
  create,
  fromBinary,
  toBinary,
} from "../src/index";

const hex = (bytes: Uint8Array) => Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");

type ClientInit = MessageInitShape<typeof ClientMessageSchema>;
type ServerInit = MessageInitShape<typeof ServerMessageSchema>;
// Typed bodies: a misspelled field in a row is a compile error (create() would silently drop it).
type ClientBody = NonNullable<ClientInit["body"]>;
type ServerBody = NonNullable<ServerInit["body"]>;

const roundTripClient = (message: ClientInit) => {
  const original = create(ClientMessageSchema, message);
  return { original, decoded: fromBinary(ClientMessageSchema, toBinary(ClientMessageSchema, original)) };
};

const roundTripServer = (message: ServerInit) => {
  const original = create(ServerMessageSchema, message);
  return { original, decoded: fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, original)) };
};

const appearance = { skin: "skin-2", hairStyle: "bob", hairColor: "black", outfit: "hoodie", accessory: "none" };

describe("world client messages round-trip", () => {
  const bodies: ClientBody[] = [
    { case: "joinWorld", value: {} },
    { case: "setAway", value: { away: true } },
    { case: "setAway", value: { away: false } },
    { case: "move", value: { x: 320, y: -48, facing: Facing.LEFT, moving: true, inputSeq: 9 } },
    { case: "useElevator", value: { floorId: "2" } },
    { case: "sendChat", value: { text: "안녕 👋" } },
    { case: "sendEmote", value: { kind: EmoteKind.MUSIC } },
    { case: "sit", value: { seatId: "stool-3" } },
    { case: "stand", value: {} },
    { case: "requestSnapshot", value: {} },
    { case: "listFloors", value: {} },
  ];

  it.each(bodies.map((body) => [body.case, body] as const))("keeps a %s body", (bodyCase, body) => {
    const { original, decoded } = roundTripClient({ body });

    expect(decoded.body.case).toBe(bodyCase);
    expect(decoded).toEqual(original);
  });
});

describe("world server messages round-trip", () => {
  it("keeps a snapshot with its own seq, floor scope and full presences", () => {
    const { original, decoded } = roundTripServer({
      seq: 0n,
      scope: { worldId: "loft", floorId: "1" },
      body: {
        case: "snapshot",
        value: {
          seq: 17n,
          selfUserId: "u-1",
          floor: { floorId: "1", number: 1, mapId: "hall-1f" },
          presences: [
            {
              userId: "u-1",
              displayName: "루나",
              tag: "1234",
              appearance,
              x: 100,
              y: 200,
              facing: Facing.DOWN,
              moving: false,
              seatId: "sofa-1",
              away: true,
            },
          ],
        },
      },
    });

    expect(decoded).toEqual(original);
    expect(decoded.scope?.floorId).toBe("1");
    if (decoded.body.case !== "snapshot") throw new Error("expected snapshot body");
    expect(decoded.body.value.seq).toBe(17n);
    expect(decoded.body.value.presences[0]?.appearance?.hairColor).toBe("black");
    expect(decoded.body.value.presences[0]?.seatId).toBe("sofa-1");
    expect(decoded.body.value.presences[0]?.away).toBe(true);
  });

  // Floor broadcasts: seq >= 1.
  const broadcasts: ServerBody[] = [
    {
      case: "positionsBatch",
      value: {
        positions: [
          { userId: "u-1", x: 1, y: 2, facing: Facing.UP, moving: true },
          { userId: "u-2", x: 3, y: 4, facing: Facing.RIGHT, moving: false },
        ],
      },
    },
    { case: "presenceJoined", value: { presence: { userId: "u-2", displayName: "솔", tag: "0007", appearance } } },
    { case: "presenceLeft", value: { userId: "u-2", reason: PresenceLeftReason.FLOOR_CHANGED } },
    { case: "presenceUpdated", value: { userId: "u-2", displayName: "솔라", tag: "0007", appearance } },
    { case: "chatBubble", value: { userId: "u-2", text: "hi", sentAtMs: 1_762_000_000_000n } },
    { case: "emote", value: { userId: "u-2", kind: EmoteKind.CLAP } },
    { case: "sitState", value: { userId: "u-2", seatId: "stool-3" } },
  ];

  // Direct replies: seq 0.
  const directs: ServerBody[] = [
    {
      case: "floorList",
      value: { floors: [{ floorId: "2", number: 2, online: 3, slots: [{ state: StudioSlotState.EMPTY, name: "" }] }] },
    },
    { case: "positionCorrection", value: { x: 64, y: 96, facing: Facing.DOWN, lastInputSeq: 9 } },
  ];

  it.each([
    ...broadcasts.map((body) => [body.case, 5n, body] as const),
    ...directs.map((body) => [body.case, 0n, body] as const),
  ])("keeps a %s body (seq %s)", (bodyCase, seq, body) => {
    const { original, decoded } = roundTripServer({ seq, scope: { worldId: "loft", floorId: "1" }, body });

    expect(decoded.body.case).toBe(bodyCase);
    expect(decoded.seq).toBe(seq);
    expect(decoded).toEqual(original);
  });

  it("embeds the new floor's snapshot in floorChanged", () => {
    const { original, decoded } = roundTripServer({
      seq: 0n,
      scope: { worldId: "loft", floorId: "2" },
      body: {
        case: "floorChanged",
        value: {
          fromFloorId: "1",
          toFloorId: "2",
          snapshot: { seq: 3n, selfUserId: "u-1", floor: { floorId: "2", number: 2, mapId: "floor-template" } },
        },
      },
    });

    expect(decoded).toEqual(original);
    if (decoded.body.case !== "floorChanged") throw new Error("expected floorChanged body");
    expect(decoded.body.value.snapshot?.seq).toBe(3n);
  });

  it("has exactly six emote kinds besides UNSPECIFIED = 0", () => {
    const names = Object.keys(EmoteKind).filter((k) => Number.isNaN(Number(k)));
    expect(EmoteKind.UNSPECIFIED).toBe(0);
    expect(names.sort()).toEqual(["CLAP", "HEART", "LAUGH", "MUSIC", "THUMBS_UP", "UNSPECIFIED", "WOW"]);
  });
});

describe("world wire bytes (pinned with the Java ProtocolRoundTripTest)", () => {
  it("encodes a floor-scoped PositionsBatch to the golden bytes", () => {
    const message = create(ServerMessageSchema, {
      seq: 7n,
      scope: { worldId: "loft", floorId: "1" },
      body: {
        case: "positionsBatch",
        value: { positions: [{ userId: "u1", x: 320, y: 48, facing: Facing.LEFT, moving: true }] },
      },
    });

    // seq=1 varint 7 | scope=2 {world_id=1 "loft", floor_id=3 "1"} |
    // positions_batch=13 {positions=1 {user_id=1 "u1", x=2 sint32 320 (zigzag 640), y=3 sint32 48, facing=4 LEFT(3), moving=5 true}}
    const golden =
      "0807" + "1209" + "0a046c6f6674" + "1a0131" + "6a0f" + "0a0d" + "0a027531" + "108005" + "1860" + "2003" + "2801";
    expect(hex(toBinary(ServerMessageSchema, message))).toBe(golden);
  });

  it("encodes a Move to the golden bytes", () => {
    const message = create(ClientMessageSchema, {
      body: { case: "move", value: { x: 320, y: -48, facing: Facing.LEFT, moving: true, inputSeq: 9 } },
    });

    // move=3 {x=1 sint32 320, y=2 sint32 -48, facing=3 LEFT(3), moving=4 true, input_seq=5 9}
    expect(hex(toBinary(ClientMessageSchema, message))).toBe("1a0b" + "088005" + "105f" + "1803" + "2001" + "2809");
  });

  it("encodes a direct PositionCorrection to the golden bytes", () => {
    const message = create(ServerMessageSchema, {
      seq: 0n,
      scope: { worldId: "loft", floorId: "1" },
      body: { case: "positionCorrection", value: { x: 64, y: 96, facing: Facing.DOWN, lastInputSeq: 9 } },
    });

    // seq 0 omitted | scope=2 {world_id=1 "loft", floor_id=3 "1"} |
    // position_correction=22 (tag b201) {x=1 sint32 64, y=2 sint32 96, facing=3 DOWN(1), last_input_seq=4 9}
    expect(hex(toBinary(ServerMessageSchema, message))).toBe(
      "1209" + "0a046c6f6674" + "1a0131" + "b2010a" + "088001" + "10c001" + "1801" + "2009",
    );
  });
});

// Fixed numbers protect the additive M9 contract against accidental renumbering.
it("uses client oneof 150 for SetAway", () => {
  const { original } = roundTripClient({ body: { case: "setAway", value: { away: true } } });
  expect(hex(toBinary(ClientMessageSchema, original))).toBe("b209020801");
});
it("round-trips sequenced away updates", () => {
  const { original, decoded } = roundTripServer({ seq: 9n, scope: { worldId: "loft", floorId: "1" },
    body: { case: "presenceUpdated", value: { userId: "b", displayName: "B", away: true } } });
  expect(decoded).toEqual(original);
});
