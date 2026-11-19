import {
  type AvatarAppearance,
  type ClientMessage,
  ClientMessageSchema,
  create,
  type EmoteKind,
  Facing,
  NeonSign,
  type Presence,
  type ServerMessage,
  type Scope,
  type Snapshot,
  StudioExitReason,
  StudioKind,
  type StudioInfo,
  StudioSlotState,
} from "@loft/protocol";
import { createStore, type StoreApi } from "zustand/vanilla";

import { estimateClockOffset, type ClockSample } from "@/shared/api/realtime";
import { features } from "@/shared/config/features";
import { t } from "@/shared/lib/i18n";
import { showToast } from "@/shared/ui/toast";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { isJoinRejection, worldNoticeKind, STUDIO_CLOSED_NOTICE } from "./catalog";
import {
  entryOutcome,
  parseDoorTarget,
  type StudioEntry,
  type FriendVisit,
  toSlot,
  toStudio,
  type WorldSlot,
  type WorldStudio,
} from "./studio";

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
  /** Backgrounded, or disconnected within the server grace. */
  away: boolean;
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
  slots: WorldSlot[];
};

/** A server error to show once (i18n by `code`). `id` tells repeated errors apart. */
export type WorldNotice = { id: number; code: string; minutes?: number; anchor?: { x: number; y: number }; expiresAt?: number };

export type WorldState = {
  status: WorldStatus;
  worldId: string | null;
  /** The map shown: a floor, or inside a studio the room's FloorInfo (the selected design map). */
  floor: WorldFloor | null;
  /** M4: set while inside a studio (the room scope); null on a floor. */
  studio: WorldStudio | null;
  /** M4: the current floor's studio doors by slot number (empty inside a studio and on floor 1). */
  slots: Readonly<Record<number, WorldSlot>>;
  /** Lit signs on the current floor; empty inside rooms. */
  neons: Readonly<Record<string, NeonSign>>;
  /** M4: the EnterStudio in progress (password dialog included). */
  entry: StudioEntry | null;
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
  /** Board studio directory: read-only FloorList subscription, independent of elevator visibility. */
  directory: { open: boolean; floors: ElevatorFloor[] | null; publicStudios: WorldSlot[] };
  notice: WorldNotice | null;
  kick: { status: "idle" | "pending" | "success" | "error"; userId?: string; code?: string };
  /**
   * Move input bookkeeping for the map's prediction (W7), the barrier rule of `client.proto` Move:
   * `lastSent` = highest Move.input_seq sent on this connection (1, 2, … from 1 per connection);
   * `barrier` = `lastSent` when the last correction or StageMove was applied. Inputs <= barrier are never replayed.
   */
  input: { lastSent: number; barrier: number };
  /** Number of Snapshots applied (FloorChanged included): the map re-reads its own position when it changes. */
  snapshots: number;
  /** Authoritative stage resets, including when no input has been sent since the previous reset. */
  stageMoves: number;
};

export type WorldMove = { x: number; y: number; facing: Facing; moving: boolean };

export const MAX_BUBBLE_LENGTH = 80;
export const EMOTE_DURATION_MS = 2000;
/** A requested Snapshot that hasn't come by then is requested again. */
export const RESYNC_RETRY_MS = 3000;
/** An EnterStudio without a reply by then is given up (the door can be used again). */
export const ENTRY_TIMEOUT_MS = 10_000;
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
  /** Client-only interaction result; uses the same routing as server replies. */
  showInteractionFeedback(code: string): void;
  /** Remember the prompt anchor at the targeted object before sending an interaction. */
  rememberInteraction(kind: "door" | "seat" | "stand" | "elevator" | "board" | "computer", anchor: { x: number; y: number }): void;
  /** Sits on a map `seat` (id = Tiled object id, R25); the server answers with SitState or an Error. False offline. */
  sendSit(seatId: string): boolean;
  /** Stands up from the current seat (moving stands up too, server-side). False offline. */
  sendStand(): boolean;
  /** Opens the elevator dialog (the map calls this at the elevator) and asks for the floor list; false (and stays closed) when offline. */
  openElevator(): boolean;
  closeElevator(): void;
  /** Requests FloorList when joined; reconnecting UIs reopen after the next baseline. */
  openStudioDirectory(): void;
  closeStudioDirectory(): void;
  rideElevator(floorId: string): void;
  /**
   * M4: a studio door was used (E, click/tap, hint): `studio:<n>` enters the studio in that slot (an empty
   * slot only says so), `public-studio:<n>` enters `public-<n>`, `exit` leaves the studio.
   */
  useDoor(target: string): void;
  /** Owner-only realtime kick; completion is exposed in `kick`, false when not allowed or already pending. */
  kickFromStudio(userId: string, banMinutes: number): boolean;
  /** M4: sends EnterStudio (`password` only for a locked studio); false offline. */
  enterStudio(studioId: string, password?: string): boolean;
  /** Visit resolves the room server-side; metadata is only for the password UI. */
  visitFriendStudio(friend: FriendVisit, password?: string): boolean;
  /** Visit the caller’s current allocation; no target is supplied by the client. */
  visitOwnStudio(): boolean;
  visitGatheringStudio(gatheringId: string): boolean;
  /** Suppress the next redesign toast for this studio for ten seconds; call before its design PUT. */
  expectOwnRedesign(studioId: string): void;
  /** Every StudioEntered reply, including resume; requested means our entry was in flight. */
  onStudioEntered(listener: (visit: boolean, requested: boolean) => void): () => void;
  /** M4: closes the password dialog / forgets the entry attempt. */
  cancelStudioEntry(): void;
  /** M4: sends LeaveStudio (at the exit door); false offline. */
  leaveStudio(): boolean;
  dismissNotice(id: number): void;
  /** Cancels pending timers and forgets everything. */
  dispose(): void;
};

const initialState = (): WorldState => ({
  status: "idle",
  directory: { open: false, floors: null, publicStudios: [] },
  worldId: null,
  floor: null,
  studio: null,
  slots: {},
  neons: {},
  entry: null,
  selfUserId: null,
  seq: 0n,
  people: {},
  positions: {},
  bubbles: {},
  emotes: {},
  elevator: { open: false, floors: null, riding: null },
  notice: null,
  kick: { status: "idle" },
  input: { lastSent: 0, barrier: 0 },
  snapshots: 0,
  stageMoves: 0,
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
  away: p.away,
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

/** Floor (or room) the state is in, as a comparable key. */
const scopeKeyOf = (floorId: string | undefined, studio: WorldStudio | null) =>
  studio ? `studio:${studio.studioId}` : floorId === undefined ? undefined : `floor:${floorId}`;

/** The place the state is in: `floor:<id>` or `studio:<id>` (a room keeps its door's floor id), undefined before a Snapshot. */
export const currentScopeKey = (s: Pick<WorldState, "floor" | "studio">): string | undefined =>
  scopeKeyOf(s.floor?.floorId, s.studio);

/** Whether an envelope scope is the current floor (no studio) or the current room (studio id, no floor). */
export const inCurrentScope = (scope: Scope | undefined, s: Pick<WorldState, "worldId" | "floor" | "studio">): boolean => {
  if (scope?.worldId !== s.worldId || s.floor === null) return false;
  if (s.studio) return scope.studioId === s.studio.studioId && scope.floorId === "";
  return scope.floorId === s.floor.floorId && scope.studioId === "";
};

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

  let interaction: { kind: string; anchor: { x: number; y: number }; at: number } | null = null;
  let ownRedesign: { studioId: string; until: number } | null = null;
  const studioEnteredListeners = new Set<(visit: boolean, requested: boolean) => void>();
  let cancelNotice: (() => void) | null = null;
  let serverOffset = 0;
  let clockSamples: ClockSample[] = [];
  let cancelKick: (() => void) | null = null;
  const notify = (code: string, minutes?: number) => {
    cancelNotice?.();
    const family = code.startsWith("STU-") ? "door" : ["WLD-007", "WLD-008"].includes(code) ? "elevator" : "seat";
    const target = worldNoticeKind(code) === "interaction" && interaction &&
      (interaction.kind === family || family === "seat" && interaction.kind === "stand") && now() - interaction.at < 10000
      ? interaction.anchor : undefined;
    setState({ notice: { id: nextId++, code, ...(minutes !== undefined ? { minutes } : {}), ...(target ? { anchor: target, expiresAt: now() + 2400 } : {}) } });
    if (target) {
      const id = getState().notice!.id;
      cancelNotice = schedule(() => { if (getState().notice?.id === id) setState({ notice: null }); }, 2400);
    }
    if (worldNoticeKind(code) === "interaction" && !["STU-002", "STU-003", "STU-004"].includes(code)) interaction = null;
  };

  /**
   * `moved` = FloorChanged / StudioEntered / StudioExited (always a new place). `info` = the StudioEntered's own
   * StudioInfo (else the snapshot's `studio`, set only in a room snapshot).
   */
  const applySnapshot = (snapshot: Snapshot | undefined, message: ServerMessage, moved: boolean, info?: StudioInfo, resetInput = false) => {
    if (!snapshot?.floor) {
      recordClientEvent("world_snapshot_invalid");
      return;
    }
    cancelResync();
    const studioInfo = info ?? snapshot.studio;
    const studio = studioInfo ? toStudio(studioInfo) : null;
    // A Snapshot of another floor or room without FloorChanged (re-join after the grace period) is a move too.
    const previousKey = scopeKeyOf(getState().floor?.floorId, getState().studio);
    const floorChanged = moved || (previousKey !== undefined && previousKey !== scopeKeyOf(snapshot.floor.floorId, studio));
    if (floorChanged) {
      interaction = null;
      cancelNotice?.();
      if (getState().notice?.anchor) setState({ notice: null });
    }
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
      studio,
      slots: Object.fromEntries(snapshot.slots.map((slot) => [slot.slot, toSlot(slot)])),
      neons: features.studioNeon && !studio ? Object.fromEntries(snapshot.neons.filter(n => n.sign === NeonSign.LIVE || n.sign === NeonSign.LISTEN).map(n => [n.studioId, n.sign])) : {},
      selfUserId: snapshot.selfUserId,
      seq: snapshot.seq,
      people,
      positions,
      bubbles: keep(previous.bubbles),
      emotes: keep(previous.emotes),
      elevator: floorChanged ? { open: false, floors: null, riding: null } : previous.elevator,
      snapshots: previous.snapshots + 1,
      ...(resetInput ? { input: { ...previous.input, barrier: previous.input.lastSent } } : {}),
    });
    recordClientEvent(floorChanged ? "world_floor_changed" : "world_snapshot", {
      floorId: snapshot.floor.floorId,
      studioId: studio?.studioId ?? "",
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
    // M23 G supplies the wire contract; WG adds gathering query invalidation.
    studioAnnouncementsChanged: () => {}, // app easel binding owns REST invalidation (seq 0).
    gatheringsChanged: () => {}, // entities/gathering session binding owns REST invalidation (seq 0).
    studioRedesigned: (redesigned, message) => {
      const previous = getState();
      const snapshot = redesigned.snapshot;
      if (!previous.studio || !inCurrentScope(message.scope, previous) ||
        snapshot?.studio?.studioId !== previous.studio.studioId || !snapshot.floor) return;
      const suppress = ownRedesign?.studioId === previous.studio.studioId && now() < ownRedesign.until;
      ownRedesign = null;
      interaction = null;
      applySnapshot(snapshot, message, false, undefined, true);
      if (!suppress) {
        const messages = { default: t("studio.design.changed.default"), listening: t("studio.design.changed.listening"), recording: t("studio.design.changed.recording"), vinyl: t("studio.design.changed.vinyl"), live: t("studio.design.changed.live") };
        const design = snapshot.studio.design as keyof typeof messages;
        showToast(messages[design] ?? messages.default);
      }
    },
    pong: (pong) => {
      clockSamples = [...clockSamples, {
        clientSentAt: Number(pong.clientSentAtMs),
        serverNow: Number(pong.serverNowMs),
        clientReceivedAt: now(),
      }].slice(-8);
      const offset = estimateClockOffset(clockSamples);
      if (offset !== null) serverOffset = offset;
    },
    // Direct owner acknowledgement; the studio management feature consumes it (M12 K4).
    kickResult: (result) => {
      if (getState().kick.status !== "pending" || getState().kick.userId !== result.userId) return;
      cancelKick?.(); cancelKick = null;
      setState({ kick: { status: "success", userId: result.userId } });
    },
    // Direct, per-listener voice state (M3): the voice feature consumes it, the world store does not.
    voiceAudibleSet: () => {},
    // M16 hint: consumed by the friends feature (F2), independent of world state.
    friendsChanged: () => {},
    // Inbox updates are consumed outside world state (M20).
    notificationsChanged: () => {},
    // Message updates (M22) are consumed by the messages entity (W1), not world state.
    messagesChanged: () => {},
    studioNeonChanged: ({ neon }, message) => {
      if (!features.studioNeon || !neon || message.seq === 0n || getState().studio) return;
      setState({ neons: neon.sign === NeonSign.LIVE || neon.sign === NeonSign.LISTEN
        ? { ...getState().neons, [neon.studioId]: neon.sign }
        : without(getState().neons, neon.studioId) });
    },
    // Direct, full playback state (M5): the playback feature consumes it (P7), the world store does not.
    playbackState: () => {},
    // Direct stage state (M6): consumed by the perform feature, not the world store.
    performState: () => {},
    error: (error) => {
      const s = getState();
      if (s.kick.status === "pending" && ["STU-025", "STU-026", "STU-027", "WLD-002", "WLD-004"].includes(error.code)) {
        cancelKick?.(); cancelKick = null;
        setState({ kick: { ...s.kick, status: "error", code: error.code } });
        return;
      }
      if (error.code === "STU-024") {
        cancelEntryTimeout(); setState({ entry: null });
        notify(error.code, Math.max(1, Math.ceil(error.retryAfterMinutes)));
        return;
      }
      if (s.entry?.pending) {
        // The only replies an EnterStudio gets are StudioEntered or an Error (client.proto).
        const outcome = entryOutcome(error.code, s.entry);
        if (outcome !== "ignore") {
          cancelEntryTimeout();
          recordClientEvent("world_studio_entry_refused", { code: error.code, studioId: s.entry.studioId });
        }
        if (outcome === "ask") {
          notify(error.code);
          return setState({ entry: { ...s.entry, pending: false, askPassword: true, error: null } });
        }
        if (outcome === "dialog") {
          notify(error.code);
          return setState({ entry: { ...s.entry, pending: false, error: error.code } });
        }
        if (outcome === "end") setState({ entry: null });
      }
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
      const floors = list.floors.map((f) => ({ floorId: f.floorId, number: f.number, online: f.online, slots: f.slots.map(toSlot) }));
      if (getState().directory.open) setState({ directory: { open: true, floors, publicStudios: list.publicStudios.map(toSlot) } });
      if (!elevator.open) return;
      setState({
        elevator: {
          open: true,
          riding: elevator.riding,
          floors,
        },
      });
    },
    stageMove: (move) => {
      const { selfUserId, positions, input, stageMoves } = getState();
      if (selfUserId === null) return;
      const facing = move.facing === Facing.UNSPECIFIED ? (positions[selfUserId]?.facing ?? Facing.DOWN) : move.facing;
      setState({
        positions: { ...positions, [selfUserId]: { x: move.x, y: move.y, facing, moving: false } },
        input: { lastSent: input.lastSent, barrier: input.lastSent },
        stageMoves: stageMoves + 1,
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
        people: { ...s.people, [updated.userId]: { ...person, name: updated.displayName, tag: updated.tag, appearance, away: updated.away } },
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
    studioEntered: (entered, message) => {
      const entry = getState().entry;
      const visiting = entry?.visit !== undefined || entry?.gatheringVisit !== undefined;
      const requested = entry !== null;
      cancelEntryTimeout();
      setState({ entry: null });
      applySnapshot(entered.snapshot, message, true, entered.studio);
      for (const listener of studioEnteredListeners) listener(visiting, requested);
    },
    studioExited: (exited, message) => {
      cancelEntryTimeout();
      setState({ entry: null });
      applySnapshot(exited.snapshot, message, true);
      if (exited.reason === StudioExitReason.KICKED) notify("studio-kicked", Math.max(0, Math.ceil((Number(exited.banUntilMs) - (now() + serverOffset)) / 60000)));
      else if (exited.reason === StudioExitReason.CLOSED) notify(STUDIO_CLOSED_NOTICE);
    },
    studioSlotUpdated: (updated) => {
      const slot = updated.slot;
      if (!slot || getState().studio !== null) return;
      setState({ slots: { ...getState().slots, [slot.slot]: toSlot(slot) } });
    },
    studioUpdated: (updated) => {
      if (getState().directory.open) sendBody({ case: "listFloors", value: {} });
      const { studio } = getState();
      if (!updated.studio || studio?.studioId !== updated.studio.studioId) return;
      setState({ studio: toStudio(updated.studio) });
    },
    floorsChanged: () => {
      if (getState().elevator.open || getState().directory.open) sendBody({ case: "listFloors", value: {} });
    },
  };

  const newEntry = (studioId: string): StudioEntry => ({ studioId, name: "", pending: true, askPassword: false, error: null });
  /** The password is sent only to the server, never recorded. */
  const sendEnter = (studioId: string, password: string) => sendBody({ case: "enterStudio", value: { studioId, password } });

  let cancelEntryTimer: (() => void) | null = null;
  function cancelEntryTimeout() {
    cancelEntryTimer?.();
    cancelEntryTimer = null;
  }
  const enterStudio = (studioId: string, password: string): boolean => {
    if (!sendEnter(studioId, password)) return false;
    const previous = getState().entry;
    setState({ entry: previous?.studioId === studioId ? { ...previous, pending: true, error: null } : newEntry(studioId) });
    cancelEntryTimeout();
    // A reply that never comes (lost on a half-open socket) must not leave the doors dead.
    cancelEntryTimer = schedule(() => {
      cancelEntryTimer = null;
      const entry = getState().entry;
      if (entry?.studioId !== studioId || !entry.pending) return;
      recordClientEvent("world_studio_entry_timeout", { studioId });
      setState({ entry: entry.askPassword ? { ...entry, pending: false } : null });
    }, ENTRY_TIMEOUT_MS);
    return true;
  };
  const leaveStudio = () => sendBody({ case: "leaveStudio", value: {} });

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
    if (!inCurrentScope(scope, s)) {
      // R16: during a ride the new floor's PresenceJoined (the mover's own) comes before FloorChanged;
      // the embedded Snapshot covers it, so it is expected, not a scope bug. The same for the room's events
      // before StudioEntered, and the floor's (the studio's door floor) before StudioExited.
      if (scope?.worldId === s.worldId && scope?.floorId === s.elevator.riding && !scope.studioId) return false;
      if (scope?.worldId === s.worldId && (s.entry?.visit || s.entry?.ownVisit || s.entry?.gatheringVisit) && message.body.case === "presenceJoined" && message.body.value.presence?.userId === s.selfUserId) return false;
      if (scope?.worldId === s.worldId && scope.studioId !== "" && scope.studioId === s.entry?.studioId) return false;
      // Only our own arrival on the door floor (just before StudioExited); anything else of that floor reaching a
      // room is a leak and is recorded below (review S6 I1). The exit snapshot replaces the floor state anyway.
      if (
        scope?.worldId === s.worldId &&
        s.studio &&
        !scope.studioId &&
        scope.floorId === s.studio.floorId &&
        message.body.case === "presenceJoined" &&
        message.body.value.presence?.userId === s.selfUserId
      )
        return false;
      recordClientEvent("world_event_out_of_scope", {
        case: message.body.case,
        worldId: scope?.worldId,
        floorId: scope?.floorId,
        studioId: scope?.studioId,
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
    // Unsequenced bubbles and emotes (R12) still belong to one floor or room.
    if (message.seq === 0n && (body.case === "chatBubble" || body.case === "emote") && message.scope) {
      const s = getState();
      if (!inCurrentScope(message.scope, s)) {
        recordClientEvent("world_event_out_of_scope", {
          case: body.case,
          floorId: message.scope.floorId,
          studioId: message.scope.studioId,
        });
        return;
      }
    }
    (handlers[body.case] as (value: unknown, message: ServerMessage) => void)(body.value, message);
  };

  return {
    store,
    now,
    expectOwnRedesign(studioId) { ownRedesign = { studioId, until: now() + 10_000 }; },
    connected(nextSend) {
      send = nextSend;
      serverOffset = 0; clockSamples = [];
      // input_seq starts at 1 per connection.
      setState({ status: "joining", input: { lastSent: 0, barrier: 0 } });
      sendBody({ case: "joinWorld", value: {} });
    },
    disconnected() {
      send = null;
      cancelKick?.(); cancelKick = null;
      if (getState().kick.status === "pending") setState({ kick: { status: "error", code: "offline" } });
      interaction = null;
      cancelResync();
      cancelEntryTimeout();
      setState({ status: "offline", directory: { ...getState().directory, floors: null, publicStudios: [] }, elevator: { open: false, floors: null, riding: null }, entry: null });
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
    showInteractionFeedback: notify,
    rememberInteraction(kind, anchor) { interaction = { kind, anchor: { ...anchor }, at: now() }; },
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
    openStudioDirectory() {
      setState({ directory: { open: true, floors: null, publicStudios: [] } });
      if (getState().status === "joined") sendBody({ case: "listFloors", value: {} });
    },
    closeStudioDirectory() {
      setState({ directory: { open: false, floors: null, publicStudios: [] } });
    },
    closeElevator() {
      setState({ elevator: { open: false, floors: null, riding: null } });
    },
    rideElevator(floorId) {
      const { elevator } = getState();
      if (elevator.riding !== null) return;
      if (sendBody({ case: "useElevator", value: { floorId } })) setState({ elevator: { ...elevator, riding: floorId } });
    },
    useDoor(target) {
      const door = parseDoorTarget(target);
      const s = getState();
      if (!door || s.entry?.pending) return;
      if (door.kind === "exit") {
        if (s.studio) leaveStudio();
        return;
      }
      if (door.kind === "public") {
        enterStudio(door.studioId, "");
        return;
      }
      const slot = s.slots[door.slot];
      if (!slot || slot.studioId === "" || (slot.state !== StudioSlotState.OCCUPIED && slot.state !== StudioSlotState.LOCKED)) {
        notify("STU-005");
        return;
      }
      if (enterStudio(slot.studioId, "")) setState({ entry: { ...newEntry(slot.studioId), name: slot.name } });
    },
    kickFromStudio(userId, banMinutes) {
      const s = getState();
      if (s.status !== "joined" || !s.studio || s.studio.kind !== StudioKind.ALLOCATED || s.studio.ownerUserId !== s.selfUserId || s.selfUserId === userId || !s.people[userId] || ![0,10,30,60].includes(banMinutes) || s.kick.status === "pending") return false;
      if (!sendBody({ case: "kickFromStudio", value: { userId, banMinutes } })) return false;
      setState({ kick: { status: "pending", userId } });
      cancelKick?.(); cancelKick = schedule(() => { setState({ kick: { status: "error", userId, code: "timeout" } }); cancelKick = null; }, 10000);
      return true;
    },
    enterStudio: (studioId, password = "") => enterStudio(studioId, password),
    visitFriendStudio(friend, password = "") {
      if (getState().entry?.pending) return false;
      if (!sendBody({ case: "visitFriendStudio", value: { friendUserId: friend.userId, password } })) return false;
      interaction = null; // visits have no door anchor; failures belong in the global toast.
      const previous = getState().entry;
      setState({ entry: { studioId: "", name: friend.name, visit: friend, pending: true, askPassword: previous?.visit?.userId === friend.userId && previous.askPassword, error: null } });
      cancelEntryTimeout();
      cancelEntryTimer = schedule(() => {
        cancelEntryTimer = null;
        const entry = getState().entry;
        if (entry?.visit?.userId !== friend.userId || !entry.pending) return;
        setState({ entry: null }); notify("COM-503");
      }, ENTRY_TIMEOUT_MS);
      return true;
    },
    visitGatheringStudio(gatheringId) {
      if (!features.studioEvents || getState().entry?.pending) return false;
      if (!sendBody({ case: "visitGatheringStudio", value: { gatheringId } })) return false;
      interaction = null;
      setState({ entry: { ...newEntry(""), gatheringVisit: gatheringId } });
      cancelEntryTimeout();
      cancelEntryTimer = schedule(() => {
        cancelEntryTimer = null;
        if (getState().entry?.gatheringVisit !== gatheringId || !getState().entry?.pending) return;
        setState({ entry: null }); notify("COM-503");
      }, ENTRY_TIMEOUT_MS);
      return true;
    },
    visitOwnStudio() {
      const s = getState();
      if (s.entry?.pending || isInsideOwnStudio(s)) return false;
      if (!sendBody({ case: "visitOwnStudio", value: {} })) return false;
      interaction = null;
      setState({ entry: { ...newEntry(""), ownVisit: true } });
      cancelEntryTimeout();
      cancelEntryTimer = schedule(() => {
        cancelEntryTimer = null;
        if (!getState().entry?.ownVisit || !getState().entry?.pending) return;
        setState({ entry: null }); notify("COM-503");
      }, ENTRY_TIMEOUT_MS);
      return true;
    },
    onStudioEntered(listener) { studioEnteredListeners.add(listener); return () => { studioEnteredListeners.delete(listener); }; },
    cancelStudioEntry() {
      // While EnterStudio is in flight its reply still decides (review S6 M1): a cancel then would let
      // StudioEntered take the user in after all.
      if (getState().entry?.pending) return;
      cancelEntryTimeout();
      setState({ entry: null });
    },
    leaveStudio: () => leaveStudio(),
    dismissNotice(id) {
      if (getState().notice?.id === id) setState({ notice: null });
    },
    dispose() {
      cancelKick?.();
      cancelNotice?.();
      studioEnteredListeners.clear();
      cancelEntryTimeout();
      clearTimers();
      cancelResync();
      send = null;
      setState(initialState());
    },
  };
}

/** Used by navigation entry points to hide the action while already inside the viewer's allocation. */
export function isInsideOwnStudio(state: WorldState): boolean {
  return state.selfUserId !== null && state.studio?.kind === StudioKind.ALLOCATED && state.studio.ownerUserId === state.selfUserId;
}
