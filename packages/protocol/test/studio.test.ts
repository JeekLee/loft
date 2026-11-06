import type { MessageInitShape } from "@bufbuild/protobuf";
import { describe, expect, it } from "vitest";
import {
  ClientMessageSchema,
  FloorListSchema,
  ServerMessageSchema,
  StudioExitReason,
  StudioKind,
  StudioNoticeKind,
  StudioSlotState,
  create,
  fromBinary,
  toBinary,
} from "../src/index";

const hex = (bytes: Uint8Array) => Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
const unhex = (text: string) => Uint8Array.from(text.match(/../g) ?? [], (pair) => Number.parseInt(pair, 16));

type ClientInit = MessageInitShape<typeof ClientMessageSchema>;
type ServerInit = MessageInitShape<typeof ServerMessageSchema>;
type ClientBody = NonNullable<ClientInit["body"]>;

const roundTripClient = (message: ClientInit) => {
  const original = create(ClientMessageSchema, message);
  return { original, decoded: fromBinary(ClientMessageSchema, toBinary(ClientMessageSchema, original)) };
};

const roundTripServer = (message: ServerInit) => {
  const original = create(ServerMessageSchema, message);
  return { original, decoded: fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, original)) };
};

const studioId = "0190f5c2-7c1e-7a3b-9f00-000000000001";
const floor2 = { worldId: "loft", floorId: "2" };
const room = { worldId: "loft", studioId };
const world = { worldId: "loft" };

const studio = {
  studioId,
  name: "루나의 작업실",
  ownerUserId: "0190f5c2-0000-7000-8000-000000000042",
  locked: true,
  floorId: "3",
  slot: 2,
  kind: StudioKind.ALLOCATED,
};

const lockedSlot = { state: StudioSlotState.LOCKED, name: "루나의 작업실", slot: 2, studioId, online: 5 };

const roomSnapshot = {
  seq: 4n,
  selfUserId: "u1",
  floor: { floorId: "3", number: 3, mapId: "studio" },
  presences: [{ userId: "u1", displayName: "루나", x: 64, y: 96 }],
  studio,
};

const floorSnapshot = {
  seq: 11n,
  selfUserId: "u1",
  floor: { floorId: "2", number: 2, mapId: "floor-template" },
  slots: [
    { state: StudioSlotState.OCCUPIED, name: "민트 방", slot: 1, studioId: "s-1", online: 1 },
    lockedSlot,
    { state: StudioSlotState.EMPTY, slot: 3 },
  ],
};

describe("studio client messages round-trip", () => {
  const bodies: ClientBody[] = [
    { case: "enterStudio", value: { studioId: "public-1", password: "" } },
    { case: "enterStudio", value: { studioId, password: "비밀번호 1234" } },
    { case: "leaveStudio", value: {} },
  ];

  it.each(bodies.map((body) => [body.case, body] as const))("keeps a %s body", (bodyCase, body) => {
    const { original, decoded } = roundTripClient({ body });

    expect(decoded.body.case).toBe(bodyCase);
    expect(decoded).toEqual(original);
  });
});

describe("studio server messages round-trip", () => {
  const messages: [string, ServerInit][] = [
    [
      "direct studioEntered in the room scope",
      { seq: 0n, scope: room, body: { case: "studioEntered", value: { studio, snapshot: roomSnapshot } } },
    ],
    [
      "direct studioExited in the floor scope",
      {
        seq: 0n,
        scope: floor2,
        body: {
          case: "studioExited",
          value: { studioId, reason: StudioExitReason.CLOSED, snapshot: floorSnapshot },
        },
      },
    ],
    [
      "floor-scoped studioSlotUpdated",
      { seq: 12n, scope: floor2, body: { case: "studioSlotUpdated", value: { slot: lockedSlot } } },
    ],
    ["room-scoped studioUpdated", { seq: 5n, scope: room, body: { case: "studioUpdated", value: { studio } } }],
    ["direct floorsChanged", { seq: 0n, scope: world, body: { case: "floorsChanged", value: {} } }],
    [
      "direct studioNotice",
      {
        seq: 0n,
        scope: world,
        body: {
          case: "studioNotice",
          value: {
            noticeId: "n-1",
            kind: StudioNoticeKind.REVOKED,
            studioName: "루나의 작업실",
            reason: "운영 정책 위반",
            floorNumber: 3,
            slot: 2,
          },
        },
      },
    ],
    ["floor snapshot with slots", { seq: 0n, scope: floor2, body: { case: "snapshot", value: floorSnapshot } }],
    ["room snapshot with its studio", { seq: 0n, scope: room, body: { case: "snapshot", value: roomSnapshot } }],
  ];

  it.each(messages)("keeps a %s", (_name, message) => {
    const { original, decoded } = roundTripServer(message);

    expect(decoded.body.case).toBe(original.body.case);
    expect(decoded.seq).toBe(original.seq);
    expect(decoded).toEqual(original);
  });

  it("keeps the room scope's studio id with an empty floor id", () => {
    const { decoded } = roundTripServer({
      seq: 5n,
      scope: room,
      body: { case: "studioUpdated", value: { studio } },
    });

    expect(decoded.scope?.studioId).toBe(studioId);
    expect(decoded.scope?.floorId).toBe("");
  });

  it("keeps the new enum numbers", () => {
    expect([
      StudioSlotState.UNSPECIFIED,
      StudioSlotState.EMPTY,
      StudioSlotState.OCCUPIED,
      StudioSlotState.LOCKED,
    ]).toEqual([0, 1, 2, 3]);
    expect([StudioKind.UNSPECIFIED, StudioKind.PUBLIC, StudioKind.ALLOCATED]).toEqual([0, 1, 2]);
    expect([StudioExitReason.UNSPECIFIED, StudioExitReason.LEFT, StudioExitReason.CLOSED]).toEqual([0, 1, 2]);
    expect([
      StudioNoticeKind.UNSPECIFIED,
      StudioNoticeKind.APPROVED,
      StudioNoticeKind.REJECTED,
      StudioNoticeKind.REVOKED,
    ]).toEqual([0, 1, 2, 3]);
  });
});

describe("studio wire bytes (pinned with the Java StudioProtocolRoundTripTest)", () => {
  it("encodes an EnterStudio to the golden bytes", () => {
    const message = create(ClientMessageSchema, {
      body: { case: "enterStudio", value: { studioId: "public-1", password: "abcd" } },
    });

    // enter_studio=60 (tag e203) {studio_id=1 "public-1", password=2 "abcd"}
    const golden = "e20310" + "0a087075626c69632d31" + "120461626364";
    expect(hex(toBinary(ClientMessageSchema, message))).toBe(golden);
    expect(fromBinary(ClientMessageSchema, unhex(golden))).toEqual(message);
  });

  it("encodes a room-scoped StudioUpdated to the golden bytes", () => {
    const message = create(ServerMessageSchema, {
      seq: 3n,
      scope: { worldId: "loft", studioId: "s1" },
      body: { case: "studioUpdated", value: { studio: { studioId: "s1", name: "A", locked: true } } },
    });

    // seq=1 3 | scope=2 {world_id=1 "loft", studio_id=2 "s1"} |
    // studio_updated=63 (tag fa03) {studio=1 {studio_id=1 "s1", name=2 "A", locked=4 true}}
    const golden =
      "0803" + "120a" + "0a046c6f6674" + "12027331" + "fa030b" + "0a09" + "0a027331" + "120141" + "2001";
    expect(hex(toBinary(ServerMessageSchema, message))).toBe(golden);
    expect(fromBinary(ServerMessageSchema, unhex(golden))).toEqual(message);
  });
});

it("adds public studios as FloorList field 2 while retaining floors at field 1", () => {
  expect(FloorListSchema.fields.map((field) => [field.name, field.number])).toEqual([
    ["floors", 1], ["public_studios", 2],
  ]);
  const message = create(FloorListSchema, {
    publicStudios: [{ state: StudioSlotState.OCCUPIED, name: "공개 작업실 1", slot: 1, studioId: "public-1", online: 2 }],
  });
  const wire = toBinary(FloorListSchema, message);
  expect(wire[0]).toBe(0x12);
  expect(fromBinary(FloorListSchema, wire).publicStudios).toEqual(message.publicStudios);
  expect(fromBinary(FloorListSchema, new Uint8Array()).publicStudios).toEqual([]);
});
