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

const roundTripClient = (message: Parameters<typeof create<typeof ClientMessageSchema>>[1]) => {
  const original = create(ClientMessageSchema, message);
  return { original, decoded: fromBinary(ClientMessageSchema, toBinary(ClientMessageSchema, original)) };
};

const roundTripServer = (message: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => {
  const original = create(ServerMessageSchema, message);
  return { original, decoded: fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, original)) };
};

const appearance = { skin: "skin-2", hairStyle: "bob", hairColor: "black", outfit: "hoodie", accessory: "none" };

describe("world client messages round-trip", () => {
  it.each([
    ["joinWorld", {}],
    ["move", { x: 320, y: -48, facing: Facing.LEFT, moving: true }],
    ["useElevator", { floorId: "2" }],
    ["sendChat", { text: "안녕 👋" }],
    ["sendEmote", { kind: EmoteKind.MUSIC }],
    ["sit", { seatId: "stool-3" }],
    ["stand", {}],
    ["requestSnapshot", {}],
    ["listFloors", {}],
  ] as const)("keeps a %s body", (bodyCase, value) => {
    const { original, decoded } = roundTripClient({ body: { case: bodyCase, value } } as never);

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
              floorId: "1",
              x: 100,
              y: 200,
              facing: Facing.DOWN,
              moving: false,
              seatId: "sofa-1",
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
  });

  it.each([
    [
      "positionsBatch",
      {
        positions: [
          { userId: "u-1", x: 1, y: 2, facing: Facing.UP, moving: true },
          { userId: "u-2", x: 3, y: 4, facing: Facing.RIGHT, moving: false },
        ],
      },
    ],
    ["presenceJoined", { presence: { userId: "u-2", displayName: "솔", tag: "0007", appearance, floorId: "1" } }],
    ["presenceLeft", { userId: "u-2", reason: PresenceLeftReason.FLOOR_CHANGED }],
    ["presenceUpdated", { userId: "u-2", displayName: "솔라", tag: "0007", appearance }],
    ["chatBubble", { userId: "u-2", text: "hi", sentAtMs: 1_762_000_000_000n }],
    ["emote", { userId: "u-2", kind: EmoteKind.CLAP }],
    ["sitState", { userId: "u-2", seatId: "" }],
    [
      "floorList",
      {
        floors: [
          {
            floorId: "2",
            number: 2,
            online: 3,
            slots: [{ state: StudioSlotState.EMPTY, name: "" }],
          },
        ],
      },
    ],
    ["positionCorrection", { x: 64, y: 96, facing: Facing.DOWN }],
  ] as const)("keeps a %s body", (bodyCase, value) => {
    const { original, decoded } = roundTripServer({
      seq: 5n,
      scope: { worldId: "loft", floorId: "1" },
      body: { case: bodyCase, value },
    } as never);

    expect(decoded.body.case).toBe(bodyCase);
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
      body: { case: "move", value: { x: 320, y: -48, facing: Facing.LEFT, moving: true } },
    });

    // move=3 {x=1 sint32 320, y=2 sint32 -48, facing=3 LEFT(3), moving=4 true}
    expect(hex(toBinary(ClientMessageSchema, message))).toBe("1a09" + "088005" + "105f" + "1803" + "2001");
  });
});
