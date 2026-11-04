import {
  type AvatarAppearance,
  create,
  EmoteKind,
  Facing,
  type FloorSummary,
  type Presence,
  PresenceLeftReason,
  type PositionUpdate,
  type ServerMessage,
  ServerMessageSchema,
  StudioSlotState,
} from "@loft/protocol";

/**
 * Builders for M2 world `ServerMessage`s (protocol `loft.v1`, W1), shared by the world tests and the mock world.
 * Everything is built with the generated schemas (`create(ServerMessageSchema, …)`), so a mock can only ever
 * produce messages the real protocol accepts. Test/dev only (lint keeps `@/shared/api/mocks` out of the app).
 */

export const MOCK_WORLD_ID = "loft";

export const mockAppearance = (overrides: Partial<AvatarAppearance> = {}) => ({
  skin: "skin-1",
  hairStyle: "hair-1",
  hairColor: "hair-color-1",
  outfit: "outfit-1",
  accessory: "none",
  ...overrides,
});

export type PresenceInput = {
  userId: string;
  displayName?: string;
  tag?: string;
  x?: number;
  y?: number;
  facing?: Facing;
  moving?: boolean;
  seatId?: string;
  appearance?: Partial<AvatarAppearance>;
};

export function mockPresence(input: PresenceInput): Omit<Presence, "$typeName" | "appearance"> & {
  appearance: ReturnType<typeof mockAppearance>;
} {
  return {
    userId: input.userId,
    displayName: input.displayName ?? input.userId,
    tag: input.tag ?? "0000",
    appearance: mockAppearance(input.appearance),
    x: input.x ?? 100,
    y: input.y ?? 100,
    facing: input.facing ?? Facing.DOWN,
    moving: input.moving ?? false,
    seatId: input.seatId ?? "",
  };
}

const scope = (floorId: string, worldId = MOCK_WORLD_ID) => ({ worldId, floorId, studioId: "" });

const floorInfo = (floorId: string) => ({
  floorId,
  number: Number.parseInt(floorId, 10) || 1,
  mapId: floorId === "1" ? "hall-1f" : "floor-template",
});

type SnapshotInput = { floorId?: string; seq?: number; selfUserId: string; presences: PresenceInput[] };

const snapshotBody = ({ floorId = "1", seq = 0, selfUserId, presences }: SnapshotInput) => ({
  seq: BigInt(seq),
  selfUserId,
  floor: floorInfo(floorId),
  presences: presences.map(mockPresence),
});

/** Floor-scoped broadcast envelope (seq >= 1). `worldId` / `floorId` override the scope (out-of-scope tests). */
type Broadcast = { seq: number; floorId?: string; worldId?: string };

/** Init shape of a ServerMessage body (plain objects, as `create` accepts them). */
type BodyInit = NonNullable<NonNullable<Parameters<typeof create<typeof ServerMessageSchema>>[1]>["body"]>;

const broadcast = (b: Broadcast, body: BodyInit): ServerMessage =>
  create(ServerMessageSchema, { seq: BigInt(b.seq), scope: scope(b.floorId ?? "1", b.worldId), body });

const direct = (body: BodyInit, floorId = ""): ServerMessage =>
  create(ServerMessageSchema, { seq: 0n, scope: floorId ? scope(floorId) : undefined, body });

export const worldMessages = {
  snapshot: (input: SnapshotInput): ServerMessage =>
    direct({ case: "snapshot", value: snapshotBody(input) }, input.floorId ?? "1"),

  floorChanged: (fromFloorId: string, input: SnapshotInput): ServerMessage =>
    direct(
      {
        case: "floorChanged",
        value: { fromFloorId, toFloorId: input.floorId ?? "1", snapshot: snapshotBody(input) },
      },
      input.floorId ?? "1",
    ),

  positions: (b: Broadcast, positions: Omit<PositionUpdate, "$typeName">[]): ServerMessage =>
    broadcast(b, { case: "positionsBatch", value: { positions } }),

  joined: (b: Broadcast, presence: PresenceInput): ServerMessage =>
    broadcast(b, { case: "presenceJoined", value: { presence: mockPresence(presence) } }),

  left: (b: Broadcast, userId: string, reason = PresenceLeftReason.DISCONNECTED): ServerMessage =>
    broadcast(b, { case: "presenceLeft", value: { userId, reason } }),

  updated: (b: Broadcast, userId: string, displayName: string, tag: string): ServerMessage =>
    broadcast(b, {
      case: "presenceUpdated",
      value: { userId, displayName, tag, appearance: mockAppearance() },
    }),

  chat: (b: Broadcast, userId: string, text: string, sentAtMs = 0): ServerMessage =>
    broadcast(b, { case: "chatBubble", value: { userId, text, sentAtMs: BigInt(sentAtMs) } }),

  emote: (b: Broadcast, userId: string, kind: EmoteKind = EmoteKind.THUMBS_UP): ServerMessage =>
    broadcast(b, { case: "emote", value: { userId, kind } }),

  sit: (b: Broadcast, userId: string, seatId: string): ServerMessage =>
    broadcast(b, { case: "sitState", value: { userId, seatId } }),

  floorList: (floors: Omit<FloorSummary, "$typeName" | "slots">[]): ServerMessage =>
    direct({
      case: "floorList",
      value: {
        floors: floors.map((f) => ({
          ...f,
          slots:
            f.number === 1 ? [] : Array.from({ length: 4 }, () => ({ state: StudioSlotState.EMPTY, name: "" })),
        })),
      },
    }),

  correction: (x: number, y: number, lastInputSeq = 1, facing = Facing.DOWN): ServerMessage =>
    direct({ case: "positionCorrection", value: { x, y, facing, lastInputSeq } }),

  error: (code: string, message = code): ServerMessage => direct({ case: "error", value: { code, message } }),

  pong: (clientSentAtMs: number, serverNowMs: number): ServerMessage =>
    direct({
      case: "pong",
      value: { clientSentAtMs: BigInt(clientSentAtMs), serverNowMs: BigInt(serverNowMs) },
    }),
};
