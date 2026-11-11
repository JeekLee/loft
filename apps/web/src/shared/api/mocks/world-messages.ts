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
  StudioExitReason,
  StudioKind,
  type StudioNoticeKind,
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
  away?: boolean;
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
    away: input.away ?? false,
  };
}

/** A floor scope, or a studio room scope (M4: `studio_id` set, `floor_id` empty) when `studioId` is given. */
const scope = (floorId: string, worldId = MOCK_WORLD_ID, studioId = "") =>
  studioId ? { worldId, floorId: "", studioId } : { worldId, floorId, studioId: "" };

const floorInfo = (floorId: string) => ({
  floorId,
  number: Number.parseInt(floorId, 10) || 1,
  mapId: floorId === "1" ? "hall-1f" : "floor-template",
});

/** A studio (M4 `StudioInfo`). Defaults: an open allocated studio in slot 1 of floor 2. */
export type StudioInput = {
  studioId: string;
  name?: string;
  ownerUserId?: string;
  locked?: boolean;
  floorId?: string;
  slot?: number;
  kind?: StudioKind;
  design?: string;
  announcementsRevision?: bigint;
};

export const mockStudio = (input: StudioInput) => ({
  studioId: input.studioId,
  name: input.name ?? input.studioId,
  ownerUserId: input.ownerUserId ?? "",
  locked: input.locked ?? false,
  floorId: input.floorId ?? "2",
  slot: input.slot ?? 1,
  kind: input.kind ?? StudioKind.ALLOCATED,
  design: input.design ?? "default",
  announcementsRevision: input.announcementsRevision ?? 0n,
});

/** A door on a floor (M4 `StudioSlot`). EMPTY unless a state is given. */
export type SlotInput = { slot: number; state?: StudioSlotState; name?: string; studioId?: string; online?: number; plateColor?: string; intro?: string; photoVersion?: number };

export const mockSlot = (input: SlotInput) => ({
  slot: input.slot,
  state: input.state ?? StudioSlotState.EMPTY,
  name: input.name ?? "",
  studioId: input.studioId ?? "",
  online: input.online ?? 0,
  plateColor: input.plateColor ?? "",
  intro: input.intro ?? "",
  photoVersion: BigInt(input.photoVersion ?? 0),
});

/** The four doors of an allocated floor, all empty except the given ones. */
export const mockFloorSlots = (slots: SlotInput[] = []): ReturnType<typeof mockSlot>[] =>
  [1, 2, 3, 4].map((slot) => mockSlot(slots.find((s) => s.slot === slot) ?? { slot }));

type SnapshotInput = {
  floorId?: string;
  seq?: number;
  selfUserId: string;
  presences: PresenceInput[];
  /** Floor snapshot (above floor 1): the doors that are not empty. */
  slots?: SlotInput[];
  /** Room snapshot: the studio selects its design map; the scope is the room. */
  studio?: StudioInput;
  mapId?: string;
};

const snapshotBody = ({ floorId = "1", seq = 0, selfUserId, presences, slots, studio, mapId }: SnapshotInput) => ({
  seq: BigInt(seq),
  selfUserId,
  floor: studio ? { ...floorInfo(studio.floorId ?? "2"), mapId: mapId ?? (studio.design && studio.design !== "default" ? `studio-${studio.design}` : "studio") } : floorInfo(floorId),
  presences: presences.map(mockPresence),
  // Like the server: an allocated floor always lists its four doors; floor 1 and rooms none.
  slots: studio || floorId === "1" ? [] : mockFloorSlots(slots),
  ...(studio ? { studio: mockStudio(studio) } : {}),
});

/** Scope of a snapshot's direct envelope: the room for a room snapshot, else the floor. */
const snapshotScope = (input: SnapshotInput) =>
  input.studio ? scope("", MOCK_WORLD_ID, input.studio.studioId) : scope(input.floorId ?? "1");

/**
 * Broadcast envelope (seq >= 1): floor-scoped, or room-scoped when `studioId` is set. `worldId` / `floorId`
 * override the scope (out-of-scope tests).
 */
type Broadcast = { seq: number; floorId?: string; worldId?: string; studioId?: string };

/** Init shape of a ServerMessage body (plain objects, as `create` accepts them). */
type BodyInit = NonNullable<NonNullable<Parameters<typeof create<typeof ServerMessageSchema>>[1]>["body"]>;

const broadcast = (b: Broadcast, body: BodyInit): ServerMessage =>
  create(ServerMessageSchema, { seq: BigInt(b.seq), scope: scope(b.floorId ?? "1", b.worldId, b.studioId), body });

type EnvelopeScope = ReturnType<typeof scope>;

const direct = (body: BodyInit, at: string | EnvelopeScope = ""): ServerMessage =>
  create(ServerMessageSchema, {
    seq: 0n,
    scope: typeof at === "string" ? (at ? scope(at) : undefined) : at,
    body,
  });

/** World-only scope (no floor, no room): FloorsChanged, StudioNotice. */
const worldScope = () => ({ worldId: MOCK_WORLD_ID, floorId: "", studioId: "" });

export const worldMessages = {
  snapshot: (input: SnapshotInput): ServerMessage =>
    direct({ case: "snapshot", value: snapshotBody(input) }, snapshotScope(input)),

  floorChanged: (fromFloorId: string, input: SnapshotInput): ServerMessage =>
    direct(
      {
        case: "floorChanged",
        value: { fromFloorId, toFloorId: input.floorId ?? "1", snapshot: snapshotBody(input) },
      },
      input.floorId ?? "1",
    ),

  /** M18: direct room replacement without exit/entry. */
  studioRedesigned: (input: SnapshotInput & { studio: StudioInput }): ServerMessage =>
    direct({ case: "studioRedesigned", value: { snapshot: snapshotBody(input) } }, snapshotScope(input)),

  /** M4: direct reply to EnterStudio; the snapshot is the room's seq baseline. */
  studioEntered: (input: SnapshotInput & { studio: StudioInput }): ServerMessage =>
    direct({ case: "studioEntered", value: { studio: mockStudio(input.studio), snapshot: snapshotBody(input) } }, snapshotScope(input)),

  /** M4: direct, scope = the floor returned to (its snapshot); `reason` LEFT or CLOSED. */
  studioExited: (studioId: string, input: SnapshotInput, reason = StudioExitReason.LEFT): ServerMessage =>
    direct({ case: "studioExited", value: { studioId, reason, snapshot: snapshotBody(input) } }, snapshotScope(input)),

  /** M4: floor-scoped broadcast, a door changed (state, name, head count). */
  slotUpdated: (b: Broadcast, slot: SlotInput): ServerMessage =>
    broadcast(b, { case: "studioSlotUpdated", value: { slot: mockSlot(slot) } }),

  /** M4: room-scoped broadcast (`b.studioId`), the studio's name or lock changed. */
  studioUpdated: (b: Broadcast, studio: StudioInput): ServerMessage =>
    broadcast(b, { case: "studioUpdated", value: { studio: mockStudio(studio) } }),

  /** M4: world hint (seq 0), the floor list changed. */
  floorsChanged: (): ServerMessage => direct({ case: "floorsChanged", value: {} }, worldScope()),

  /** M4: direct (seq 0) allocation result for the receiver. */
  studioNotice: (notice: {
    noticeId: string;
    kind: StudioNoticeKind;
    studioName?: string;
    reason?: string;
    floorNumber?: number;
    slot?: number;
  }): ServerMessage =>
    direct(
      {
        case: "studioNotice",
        value: {
          noticeId: notice.noticeId,
          kind: notice.kind,
          studioName: notice.studioName ?? "",
          reason: notice.reason ?? "",
          floorNumber: notice.floorNumber ?? 0,
          slot: notice.slot ?? 0,
        },
      },
      worldScope(),
    ),

  positions: (b: Broadcast, positions: Omit<PositionUpdate, "$typeName">[]): ServerMessage =>
    broadcast(b, { case: "positionsBatch", value: { positions } }),

  joined: (b: Broadcast, presence: PresenceInput): ServerMessage =>
    broadcast(b, { case: "presenceJoined", value: { presence: mockPresence(presence) } }),

  left: (b: Broadcast, userId: string, reason = PresenceLeftReason.DISCONNECTED): ServerMessage =>
    broadcast(b, { case: "presenceLeft", value: { userId, reason } }),

  updated: (b: Broadcast, userId: string, displayName: string, tag: string, away = false): ServerMessage =>
    broadcast(b, {
      case: "presenceUpdated",
      value: { userId, displayName, tag, appearance: mockAppearance(), away },
    }),

  chat: (b: Broadcast, userId: string, text: string, sentAtMs = 0): ServerMessage =>
    broadcast(b, { case: "chatBubble", value: { userId, text, sentAtMs: BigInt(sentAtMs) } }),

  emote: (b: Broadcast, userId: string, kind: EmoteKind = EmoteKind.THUMBS_UP): ServerMessage =>
    broadcast(b, { case: "emote", value: { userId, kind } }),

  sit: (b: Broadcast, userId: string, seatId: string): ServerMessage =>
    broadcast(b, { case: "sitState", value: { userId, seatId } }),

  /** Floors above 1 get four doors: the given `slots`, the rest empty. */
  floorList: (floors: (Omit<FloorSummary, "$typeName" | "slots"> & { slots?: SlotInput[] })[], publicStudios: SlotInput[] = []): ServerMessage =>
    direct({
      case: "floorList",
      value: {
        floors: floors.map(({ slots, ...f }) => ({ ...f, slots: f.number === 1 ? [] : mockFloorSlots(slots) })),
        publicStudios: publicStudios.map(mockSlot),
      },
    }),

  correction: (x: number, y: number, lastInputSeq = 1, facing = Facing.DOWN): ServerMessage =>
    direct({ case: "positionCorrection", value: { x, y, facing, lastInputSeq } }),

  /** M3 `VoiceAudibleSet` (direct, seq 0) with the ruling R1 radii; `studioId` = a room listener's set (room scope). */
  audibleSet: (
    version: number,
    audible: string[],
    { floorId = "1", worldId = MOCK_WORLD_ID, studioId = "", sameRoom = [] as string[] } = {},
  ): ServerMessage =>
    create(ServerMessageSchema, {
      seq: 0n,
      scope: scope(floorId, worldId, studioId),
      body: {
        case: "voiceAudibleSet",
        value: {
          version: BigInt(version),
          audibleParticipantIds: audible,
          allowedListenerIds: audible,
          sameRoomParticipantIds: sameRoom,
          fullGainRadiusPx: 64,
          enterRadiusPx: 160,
          leaveRadiusPx: 192,
        },
      },
    }),

  error: (code: string, message = code): ServerMessage => direct({ case: "error", value: { code, message } }),

  pong: (clientSentAtMs: number, serverNowMs: number): ServerMessage =>
    direct({
      case: "pong",
      value: { clientSentAtMs: BigInt(clientSentAtMs), serverNowMs: BigInt(serverNowMs) },
    }),
};
