import {
  type AvatarAppearance,
  type ClientMessage,
  ClientMessageSchema,
  create,
  type EmoteKind,
  Facing,
  type Presence,
  type ServerMessage,
  type Snapshot,
  type StudioSlotState,
} from "@loft/protocol";
import { createStore, type StoreApi } from "zustand/vanilla";

import { recordClientEvent } from "@/shared/lib/telemetry";

import { isJoinRejection } from "./catalog";

/**
 * Client state of the world (M2): the people on the current floor, their positions, speech bubbles,
 * emotes, the elevator dialog and error notices. The server is the authority; this mirrors it from a
 * Snapshot plus the floor's broadcast events (`loft-realtime`, ADR-0004, W1 report):
 * - a Snapshot / FloorChanged (direct, envelope seq 0) replaces the floor state and sets the seq baseline
 *   to `Snapshot.seq`; only broadcast events with seq > baseline are applied;
 * - the next event must be baseline + 1: a gap or a reversal sends RequestSnapshot and every event is
 *   ignored until the new Snapshot arrives;
 * - events whose scope (world_id / floor_id) is not the current floor are dropped;
 * - direct replies (seq 0) are never part of the sequence.
 *
 * People (name, tag, look, seat) and positions are separate maps on purpose: a PositionsBatch (20 Hz)
 * replaces only `positions`, so React lists that select `people` don't re-render on movement. The map
 * (Phaser, W7) reads positions through `world.store.subscribe` without React.
 */

export type WorldStatus =
  /** Never connected yet (first load). */
  | "idle"
  /** The socket was open and is gone (reconnecting). */
  | "offline"
  /** JoinWorld sent, waiting for the Snapshot. */
  | "joining"
  | "joined"
  /** A seq gap was seen; waiting for the requested Snapshot. */
  | "resyncing"
  /** The server refused the join (e.g. the building is full); see `notice`. */
  | "rejected";

export type WorldAppearance = {
  skin: string;
  hairStyle: string;
  hairColor: string;
  outfit: string;
  accessory: string;
};

export type WorldPerson = {
  userId: string;
  /** Nickname name only (map labels, lists). */
  name: string;
  /** 4-digit tag without '#'; lists show it on hover, focus or tap only. */
  tag: string;
  appearance: WorldAppearance;
  /** Map `seat` id, empty when standing. */
  seatId: string;
};

/** Feet position in world pixels (see `world.proto`). */
export type WorldPosition = { x: number; y: number; facing: Facing; moving: boolean };

export type WorldBubble = { id: number; text: string; expiresAt: number };
export type WorldEmote = { id: number; kind: EmoteKind; expiresAt: number };
export type WorldFloor = { floorId: string; number: number; mapId: string };

export type ElevatorFloor = {
  floorId: string;
  number: number;
  online: number;
  slots: { state: StudioSlotState; name: string }[];
};

/** A server error to show once (i18n by `code`). `id` tells repeated errors apart. */
export type WorldNotice = { id: number; code: string };

export type WorldState = {
  status: WorldStatus;
  worldId: string | null;
  floor: WorldFloor | null;
  selfUserId: string | null;
  /** Last applied floor seq (the Snapshot's seq right after a Snapshot). */
  seq: bigint;
  people: Readonly<Record<string, WorldPerson>>;
  positions: Readonly<Record<string, WorldPosition>>;
  bubbles: Readonly<Record<string, WorldBubble>>;
  emotes: Readonly<Record<string, WorldEmote>>;
  /**
   * `floors` is null until the FloorList reply arrives. `riding` = the floor a UseElevator was sent for,
   * until FloorChanged or an error reply.
   */
  elevator: { open: boolean; floors: ElevatorFloor[] | null; riding: string | null };
  notice: WorldNotice | null;
  /**
   * Move input bookkeeping for the map's prediction (W7), the barrier rule of `client.proto` Move:
   * `lastSent` = highest Move.input_seq sent on this connection (1, 2, … from 1 per connection);
   * `barrier` = `lastSent` when the last correction was applied. Inputs <= barrier are never replayed.
   */
  input: { lastSent: number; barrier: number };
  /** Number of Snapshots applied (FloorChanged included): the map re-reads its own position when it changes. */
  snapshots: number;
};

export type WorldMove = { x: number; y: number; facing: Facing; moving: boolean };

export const MAX_BUBBLE_LENGTH = 80;
export const EMOTE_DURATION_MS = 2000;
/** A requested Snapshot that hasn't come by then is requested again. */
export const RESYNC_RETRY_MS = 3000;
const BUBBLE_BASE_MS = 4000;
const BUBBLE_PER_CHAR_MS = 50;
const BUBBLE_MAX_MS = 8000;

/** Unicode code points, the unit the server counts (an emoji is one, not two UTF-16 units). */
export const codePointLength = (text: string) => [...text].length;

/** 4 s + 50 ms per character, at most 8 s (plan "오케스트레이터 판단 기본값"). */
export function bubbleDurationMs(text: string): number {
  return Math.min(BUBBLE_BASE_MS + BUBBLE_PER_CHAR_MS * codePointLength(text), BUBBLE_MAX_MS);
}

export type WorldSend = (message: ClientMessage) => void;

export type WorldOptions = {
  now: () => number;
  /** Runs `fn` after `ms`; returns a cancel function. Default `setTimeout`. */
  schedule?: (fn: () => void, ms: number) => () => void;
};

export type World = {
  readonly store: StoreApi<WorldState>;
  /** The injected clock (features use it for their soft rate limits). */
  readonly now: () => number;
  /** The socket is open: remember how to send and (re)join. A reconnect always re-joins and gets a Snapshot. */
  connected(send: WorldSend): void;
  disconnected(): void;
  receive(message: ServerMessage): void;
  /** Trims and sends; false when empty, too long or offline. The bubble shows when the server's ChatBubble comes back. */
  sendChat(text: string): boolean;
  sendEmote(kind: EmoteKind): boolean;
  /** Sends a movement intent with the next input_seq (returned; 0 when offline). */
  sendMove(move: WorldMove): number;
  /** Sits on a map `seat` (id = Tiled object id, R25); the server answers with SitState or an Error. False offline. */
  sendSit(seatId: string): boolean;
  /** Stands up from the current seat (moving stands up too, server-side). False offline. */
  sendStand(): boolean;
  /** Opens the elevator dialog (the map calls this at the elevator) and asks for the floor list; false (and stays closed) when offline. */
  openElevator(): boolean;
  closeElevator(): void;
  rideElevator(floorId: string): void;
  dismissNotice(id: number): void;
  /** Cancels pending timers and forgets everything. */
  dispose(): void;
};

const initialState = (): WorldState => ({
  status: "idle",
  worldId: null,
  floor: null,
  selfUserId: null,
  seq: 0n,
  people: {},
  positions: {},
  bubbles: {},
  emotes: {},
  elevator: { open: false, floors: null, riding: null },
  notice: null,
  input: { lastSent: 0, barrier: 0 },
  snapshots: 0,
});

const defaultSchedule = (fn: () => void, ms: number) => {
  const handle = setTimeout(fn, ms);
  return () => clearTimeout(handle);
};

/** Ids as sent; an id the manifest no longer has is replaced by the layer default when rendered (W7, R11). */
const toAppearance = (a: AvatarAppearance | undefined): WorldAppearance => ({
  skin: a?.skin ?? "",
  hairStyle: a?.hairStyle ?? "",
  hairColor: a?.hairColor ?? "",
  outfit: a?.outfit ?? "",
  accessory: a?.accessory ?? "",
});

const toPerson = (p: Presence): WorldPerson => ({
  userId: p.userId,
  name: p.displayName,
  tag: p.tag,
  appearance: toAppearance(p.appearance),
  seatId: p.seatId,
});

const toPosition = (p: { x: number; y: number; facing: Facing; moving: boolean }): WorldPosition => ({
  x: p.x,
  y: p.y,
  facing: p.facing,
  moving: p.moving,
});

const without = <T>(record: Readonly<Record<string, T>>, key: string): Record<string, T> => {
  if (!(key in record)) return record as Record<string, T>;
  const next = { ...record };
  delete next[key];
  return next;
};

/** Init shape of a ClientMessage body (plain objects, as `create` accepts them). */
type ClientBodyInit = NonNullable<NonNullable<Parameters<typeof create<typeof ClientMessageSchema>>[1]>["body"]>;

type Body = ServerMessage["body"];
type BodyCase = NonNullable<Body["case"]>;
type Handlers = { [K in BodyCase]: (value: Extract<Body, { case: K }>["value"], message: ServerMessage) => void };

export function createWorld(options: WorldOptions): World {
  const { now, schedule = defaultSchedule } = options;
  const store = createStore<WorldState>()(initialState);
  const { getState, setState } = store;

  let send: WorldSend | null = null;
  /** Broadcast events applied since the last Snapshot (a stale seq right after a Snapshot is not a reversal). */
  let appliedSinceSnapshot = 0;
  let nextId = 1;
  let cancelResyncRetry: (() => void) | null = null;
  function cancelResync() {
    cancelResyncRetry?.();
    cancelResyncRetry = null;
  }
  const bubbleTimers = new Map<string, () => void>();
  const emoteTimers = new Map<string, () => void>();

  const clientMessage = (body: ClientBodyInit) => create(ClientMessageSchema, { body });
  const sendBody = (body: ClientBodyInit): boolean => {
    if (send === null) return false;
    send(clientMessage(body));
    return true;
  };

  const clearTimers = () => {
    for (const cancel of [...bubbleTimers.values(), ...emoteTimers.values()]) cancel();
    bubbleTimers.clear();
    emoteTimers.clear();
  };

  const notify = (code: string) => setState({ notice: { id: nextId++, code } });

  const applySnapshot = (snapshot: Snapshot | undefined, message: ServerMessage, viaElevator: boolean) => {
    if (!snapshot?.floor) {
      recordClientEvent("world_snapshot_invalid");
      return;
    }
    cancelResync();
    // A Snapshot of another floor without FloorChanged (re-join after the grace period) is a floor change too.
    const previousFloorId = getState().floor?.floorId;
    const floorChanged = viaElevator || (previousFloorId !== undefined && previousFloorId !== snapshot.floor.floorId);
    const people: Record<string, WorldPerson> = {};
    const positions: Record<string, WorldPosition> = {};
    for (const presence of snapshot.presences) {
      people[presence.userId] = toPerson(presence);
      positions[presence.userId] = toPosition(presence);
    }
    const previous = getState();
    // A resync on the same floor keeps the bubbles and emotes of people who are still there.
    const keep = <T>(record: Readonly<Record<string, T>>) =>
      floorChanged ? {} : Object.fromEntries(Object.entries(record).filter(([userId]) => userId in people));
    if (floorChanged) clearTimers();
    appliedSinceSnapshot = 0;
    setState({
      status: "joined",
      worldId: message.scope?.worldId ?? previous.worldId,
      floor: { floorId: snapshot.floor.floorId, number: snapshot.floor.number, mapId: snapshot.floor.mapId },
      selfUserId: snapshot.selfUserId,
      seq: snapshot.seq,
      people,
      positions,
      bubbles: keep(previous.bubbles),
      emotes: keep(previous.emotes),
      elevator: floorChanged ? { open: false, floors: null, riding: null } : previous.elevator,
      snapshots: previous.snapshots + 1,
    });
    recordClientEvent(floorChanged ? "world_floor_changed" : "world_snapshot", {
      floorId: snapshot.floor.floorId,
      seq: String(snapshot.seq),
      presences: snapshot.presences.length,
    });
  };

  const removePerson = (userId: string) => {
    bubbleTimers.get(userId)?.();
    bubbleTimers.delete(userId);
    emoteTimers.get(userId)?.();
    emoteTimers.delete(userId);
    const s = getState();
    setState({
      people: without(s.people, userId),
      positions: without(s.positions, userId),
      bubbles: without(s.bubbles, userId),
      emotes: without(s.emotes, userId),
    });
  };

  const showTimed = <K extends "bubbles" | "emotes">(
    key: K,
    timers: Map<string, () => void>,
    userId: string,
    value: WorldState[K][string],
    durationMs: number,
  ) => {
    timers.get(userId)?.();
    const current = (): Readonly<Record<string, { id: number }>> => getState()[key];
    setState({ [key]: { ...current(), [userId]: value } } as unknown as Pick<WorldState, K>);
    timers.set(
      userId,
      schedule(() => {
        timers.delete(userId);
        if (current()[userId]?.id === value.id) {
          setState({ [key]: without(current(), userId) } as unknown as Pick<WorldState, K>);
        }
      }, durationMs),
    );
  };

  const handlers: Handlers = {
    pong: () => {},
    // Direct, per-listener voice state (M3): the voice feature consumes it, the world store does not.
    voiceAudibleSet: () => {},
    error: (error) => {
      const s = getState();
      if (s.status === "joining" && isJoinRejection(error.code)) setState({ status: "rejected" });
      // Any error ends a pending ride (the elevator errors are the only replies a UseElevator can get
      // besides FloorChanged); the dialog stays open so another floor can be chosen.
      if (s.elevator.riding !== null) setState({ elevator: { ...s.elevator, riding: null } });
      recordClientEvent("world_error", { code: error.code });
      notify(error.code);
    },
    snapshot: (snapshot, message) => applySnapshot(snapshot, message, false),
    floorChanged: (changed, message) => applySnapshot(changed.snapshot, message, true),
    floorList: (list) => {
      const { elevator } = getState();
      if (!elevator.open) return;
      setState({
        elevator: {
          open: true,
          riding: elevator.riding,
          floors: list.floors.map((f) => ({
            floorId: f.floorId,
            number: f.number,
            online: f.online,
            slots: f.slots.map((slot) => ({ state: slot.state, name: slot.name })),
          })),
        },
      });
    },
    positionCorrection: (correction) => {
      const { selfUserId, positions, input } = getState();
      if (selfUserId === null) return;
      // Corrections of inputs at or below the barrier were caused by moves predicted from an already
      // corrected path: ignore them.
      if (correction.lastInputSeq <= input.barrier) {
        recordClientEvent("world_correction_ignored", { lastInputSeq: correction.lastInputSeq, barrier: input.barrier });
        return;
      }
      const previous = positions[selfUserId];
      const facing = correction.facing === Facing.UNSPECIFIED ? (previous?.facing ?? Facing.DOWN) : correction.facing;
      recordClientEvent("world_position_corrected", { lastInputSeq: correction.lastInputSeq, barrier: input.lastSent });
      setState({
        positions: { ...positions, [selfUserId]: { x: correction.x, y: correction.y, facing, moving: false } },
        input: { lastSent: input.lastSent, barrier: input.lastSent },
      });
    },
    positionsBatch: (batch) => {
      const { people, positions } = getState();
      const next = { ...positions };
      for (const update of batch.positions) {
        if (!(update.userId in people)) {
          recordClientEvent("world_unknown_presence", { userId: update.userId });
          continue;
        }
        const previous = next[update.userId];
        // FACING_UNSPECIFIED keeps the previous facing (W1 review).
        const facing = update.facing === Facing.UNSPECIFIED ? (previous?.facing ?? Facing.DOWN) : update.facing;
        next[update.userId] = { x: update.x, y: update.y, facing, moving: update.moving };
      }
      setState({ positions: next });
    },
    presenceJoined: (joined) => {
      const presence = joined.presence;
      if (!presence) return;
      const s = getState();
      setState({
        people: { ...s.people, [presence.userId]: toPerson(presence) },
        positions: { ...s.positions, [presence.userId]: toPosition(presence) },
      });
    },
    presenceLeft: (left) => removePerson(left.userId),
    presenceUpdated: (updated) => {
      const s = getState();
      const person = s.people[updated.userId];
      if (!person) return;
      const appearance = toAppearance(updated.appearance);
      setState({
        people: { ...s.people, [updated.userId]: { ...person, name: updated.displayName, tag: updated.tag, appearance } },
      });
    },
    sitState: (sit) => {
      const s = getState();
      const person = s.people[sit.userId];
      if (!person) return;
      setState({ people: { ...s.people, [sit.userId]: { ...person, seatId: sit.seatId } } });
    },
    chatBubble: (chat) => {
      if (!(chat.userId in getState().people)) return;
      // Timed by the client's receive time, not `sent_at_ms`: the bubble should stay its full length on
      // this screen whatever the clock offset.
      const duration = bubbleDurationMs(chat.text);
      showTimed("bubbles", bubbleTimers, chat.userId, { id: nextId++, text: chat.text, expiresAt: now() + duration }, duration);
    },
    emote: (emote) => {
      if (!(emote.userId in getState().people)) return;
      showTimed(
        "emotes",
        emoteTimers,
        emote.userId,
        { id: nextId++, kind: emote.kind, expiresAt: now() + EMOTE_DURATION_MS },
        EMOTE_DURATION_MS,
      );
    },
    // M4 studio messages: handled in S6. Until then a sequenced one still advances the seq (admit) and is ignored.
    studioEntered: () => {},
    studioExited: () => {},
    studioSlotUpdated: () => {},
    studioUpdated: () => {},
    floorsChanged: () => {},
    studioNotice: () => {},
  };

  const requestSnapshot = (reason: string, data: Record<string, unknown>) => {
    recordClientEvent(reason, data);
    setState({ status: "resyncing" });
    askForSnapshot();
  };

  function askForSnapshot() {
    cancelResync();
    sendBody({ case: "requestSnapshot", value: {} });
    recordClientEvent("world_resync_requested");
    // Lost on a half-open socket or dropped by the server: ask again rather than freeze the floor.
    cancelResyncRetry = schedule(() => {
      cancelResyncRetry = null;
      if (getState().status === "resyncing" && send !== null) askForSnapshot();
    }, RESYNC_RETRY_MS);
  }

  /** True when a floor broadcast may be applied (and advances the seq). */
  const admit = (message: ServerMessage): boolean => {
    const s = getState();
    if (s.floor === null || (s.status !== "joined" && s.status !== "resyncing")) return false;
    const scope = message.scope;
    if (scope?.worldId !== s.worldId || scope.floorId !== s.floor.floorId) {
      // R16: during a ride the new floor's PresenceJoined (the mover's own) comes before FloorChanged;
      // the embedded Snapshot covers it, so it is expected, not a scope bug.
      if (scope?.worldId === s.worldId && scope?.floorId === s.elevator.riding) return false;
      recordClientEvent("world_event_out_of_scope", {
        case: message.body.case,
        worldId: scope?.worldId,
        floorId: scope?.floorId,
      });
      return false;
    }
    if (s.status === "resyncing") return false;
    const expected = s.seq + 1n;
    if (message.seq === expected) {
      appliedSinceSnapshot += 1;
      setState({ seq: message.seq });
      return true;
    }
    if (message.seq < expected) {
      // Right after a Snapshot, older events are already part of it. Later, going backwards is a reversal.
      if (appliedSinceSnapshot === 0) return false;
      requestSnapshot("world_seq_reversal", { expected: String(expected), got: String(message.seq) });
      return false;
    }
    requestSnapshot("world_seq_gap", { expected: String(expected), got: String(message.seq) });
    return false;
  };

  const receive = (message: ServerMessage) => {
    const body = message.body;
    if (body.case === undefined) return;
    if (message.seq !== 0n && !admit(message)) return;
    (handlers[body.case] as (value: unknown, message: ServerMessage) => void)(body.value, message);
  };

  return {
    store,
    now,
    connected(nextSend) {
      send = nextSend;
      // input_seq starts at 1 per connection.
      setState({ status: "joining", input: { lastSent: 0, barrier: 0 } });
      sendBody({ case: "joinWorld", value: {} });
    },
    disconnected() {
      send = null;
      cancelResync();
      setState({ status: "offline", elevator: { open: false, floors: null, riding: null } });
    },
    receive,
    sendChat(text) {
      const trimmed = text.trim();
      if (trimmed.length === 0 || codePointLength(trimmed) > MAX_BUBBLE_LENGTH) return false;
      return sendBody({ case: "sendChat", value: { text: trimmed } });
    },
    sendEmote(kind) {
      return sendBody({ case: "sendEmote", value: { kind } });
    },
    sendMove(move) {
      if (send === null) return 0;
      const inputSeq = getState().input.lastSent + 1;
      setState({ input: { ...getState().input, lastSent: inputSeq } });
      sendBody({ case: "move", value: { ...move, inputSeq } });
      return inputSeq;
    },
    sendSit(seatId) {
      return sendBody({ case: "sit", value: { seatId } });
    },
    sendStand() {
      return sendBody({ case: "stand", value: {} });
    },
    openElevator() {
      if (send === null) return false;
      setState({ elevator: { open: true, floors: null, riding: null } });
      return sendBody({ case: "listFloors", value: {} });
    },
    closeElevator() {
      setState({ elevator: { open: false, floors: null, riding: null } });
    },
    rideElevator(floorId) {
      const { elevator } = getState();
      if (elevator.riding !== null) return;
      if (sendBody({ case: "useElevator", value: { floorId } })) setState({ elevator: { ...elevator, riding: floorId } });
    },
    dismissNotice(id) {
      if (getState().notice?.id === id) setState({ notice: null });
    },
    dispose() {
      clearTimers();
      cancelResync();
      send = null;
      setState(initialState());
    },
  };
}
