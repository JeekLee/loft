import { Facing } from "@loft/protocol";

import type { World, WorldPosition, WorldState } from "@/entities/world";

import { createInterpolator } from "./interpolation";
import {
  approachCells,
  availableInteraction,
  canInteract,
  hitTarget,
  type Interaction,
  type InteractionContext,
  type InteractionTarget,
  promptAnchor,
} from "./interaction";
import { type KeyDirection, type SelfState, stepAlongPath, stepWithKeys } from "./locomotion";
import type { MapModel, MapSeat, Point, SeatFacing } from "./map-format";
import { createMoveSender } from "./move-sender";
import { findPath, nearestWalkable } from "./pathfinder";
import { createWalkModel } from "./walk";

export type AvatarView = { x: number; y: number; facing: Facing; moving: boolean; seatId: string };

export type MapController = {
  readonly map: MapModel;
  /** One rendering frame: predicts the viewer's avatar from the keys or the click path and sends Moves. */
  frame(dtMs: number, keys: KeyDirection): void;
  /** E key. */
  interact(): void;
  /** Click or tap at a map pixel: interact with what is there (walking to it first) or walk to that cell. */
  clickAt(point: Point): void;
  /** Eligible click interaction, including reachable approach paths; never changes movement. */
  interactionAt(point: Point): InteractionTarget | null;
  /** What E would do now (for the on-map hint). */
  hint(): Interaction | null;
  /** Map pixel under the avatar for the nearest interaction prompt; null out of reach. */
  prompt(): Point | null;
  selfView(): AvatarView;
  /** Another person's avatar, 100 ms behind (interpolated); null when unknown. */
  remoteView(userId: string): AvatarView | null;
  dispose(): void;
};

const FACINGS: Record<SeatFacing, Facing> = {
  up: Facing.UP,
  down: Facing.DOWN,
  left: Facing.LEFT,
  right: Facing.RIGHT,
};

/**
 * The map's behaviour without the engine (W7): the viewer's avatar is predicted locally (keys at 4 tiles/s,
 * click/tap paths by A*) and reported with `world.sendMove`; the server's echo of it is ignored, only a
 * PositionCorrection (the store moves the barrier), StageMove or a fresh Snapshot moves it (client.proto Move barrier
 * rule). Other people are interpolated from PositionsBatch. Interactions use the server's reach rules. Doors and
 * the elevator never fire by walking onto them (user decision): only E, a click/tap on them.
 * High-frequency state is read with `store.subscribe`, never through React.
 */
export function createMapController(options: {
  world: World;
  map: MapModel;
  now: () => number;
  /** A studio, public-studio or exit door was used (E, click/tap). */
  onDoor: (target: string) => void;
  onEasel?: (slot: number) => void;
  onWindow?: (kind: "board" | "computer") => void;
}): MapController {
  const { world, now, onDoor } = options;
  const map = options.map;
  const { store } = world;
  // The booth is closed until M6: blocked like a collision rect (the server rejects moves into it, M4 plan).
  const walk = createWalkModel(map.booths.length > 0 ? { ...map, collision: [...map.collision, ...map.booths] } : map);
  const seats = new Map(map.seats.map((s) => [s.id, s]));
  const interpolator = createInterpolator();
  const sender = createMoveSender({ now, send: (move) => world.sendMove(move), canMove: walk.canMove });
  /**
   * The seat point we stood up from, while the feet are still inside its furniture rect: the server judges
   * that stretch as one stand-up move from the seat point, so the prediction checks it the same way.
   */
  let seatOrigin: Point | null = null;
  const check = (from: Point, to: Point) => {
    if (seatOrigin === null || !walk.insideCollision(from)) return walk.canMove(from, to);
    // Still on the furniture: frames inside the seat cell are predicted (never reported: the sender only sends
    // positions whose chord from the seat point passes); leaving is the server's stand-up move.
    if (walk.insideCollision(to)) {
      const a = walk.cellOf(to);
      const b = walk.cellOf(seatOrigin);
      return a.cx === b.cx && a.cy === b.cy;
    }
    return walk.canMove(seatOrigin, to);
  };

  let self: SelfState = { x: 0, y: 0, facing: Facing.DOWN, moving: false };
  /** Seat the server has us on; cleared locally as soon as we walk off (the server stands us up on the Move). */
  let seatId = "";
  let path: Point[] = [];
  let pending: InteractionTarget | null = null;

  const selfId = () => store.getState().selfUserId;

  const placeFromServer = (state: WorldState) => {
    const id = state.selfUserId;
    if (id === null) return;
    const person = state.people[id];
    const seat = person ? seats.get(person.seatId) : undefined;
    const position = state.positions[id];
    seatId = seat ? seat.id : "";
    seatOrigin = seat ? { x: seat.x, y: seat.y } : null;
    if (seat) self = { x: seat.x, y: seat.y, facing: FACINGS[seat.facing], moving: false };
    else if (position) self = { x: position.x, y: position.y, facing: position.facing, moving: false };
    path = [];
    pending = null;
    sender.reset(self);
  };

  const pushRemote = (state: WorldState, previous: Readonly<Record<string, WorldPosition>> | null) => {
    const t = now();
    for (const [userId, position] of Object.entries(state.positions)) {
      if (userId === state.selfUserId) continue;
      if (previous?.[userId] === position) continue;
      interpolator.push(userId, t, position);
    }
    if (previous) for (const userId of Object.keys(previous)) if (!(userId in state.positions)) interpolator.remove(userId);
  };

  const initial = store.getState();
  placeFromServer(initial);
  pushRemote(initial, null);

  const unsubscribe = store.subscribe((state, previous) => {
    const fresh =
      state.input.barrier !== previous.input.barrier ||
      state.stageMoves !== previous.stageMoves ||
      state.snapshots !== previous.snapshots ||
      state.selfUserId !== previous.selfUserId;
    const id = state.selfUserId;
    const seatChanged = id !== null && state.people[id]?.seatId !== previous.people[id]?.seatId;
    if (fresh) {
      placeFromServer(state);
    } else if (seatChanged && id !== null) {
      const next = state.people[id]?.seatId ?? "";
      // Standing up server-side after we already walked off: keep walking. Sitting down: go to the seat.
      if (next !== "") placeFromServer(state);
      else seatId = "";
    }
    if (state.positions !== previous.positions) pushRemote(state, previous.positions);
  });

  const context = (): InteractionContext => {
    const state = store.getState();
    const occupied = new Set<string>();
    for (const person of Object.values(state.people)) {
      if (person.userId !== state.selfUserId && person.seatId !== "") occupied.add(person.seatId);
    }
    return { occupied, seatedOn: seatId === "" ? null : seatId };
  };

  const perform = (interaction: Interaction) => {
    world.rememberInteraction(interaction.kind === "easel" ? "board" : interaction.kind, { x: self.x, y: self.y });
    switch (interaction.kind) {
      case "seat":
        world.sendSit(interaction.seatId);
        return;
      case "stand":
        world.sendStand();
        return;
      case "elevator":
        world.openElevator();
        return;
      case "board":
      case "computer":
        options.onWindow?.(interaction.kind);
        return;
      case "easel":
        options.onEasel?.(interaction.slot);
        return;
      case "door":
        onDoor(interaction.target);
        return;
    }
  };

  const walkTo = (goals: { cx: number; cy: number }[]): boolean => {
    const cells = findPath(walk, walk.cellOf(self), goals, seatOrigin ?? self);
    if (!cells) return false;
    const points = cells.map((c) => walk.centreOf(c.cx, c.cy));
    // On a walkable start cell, first walk to its centre (the grid path runs centre to centre); on a blocked
    // one (a seat) the centre may be inside furniture, so go straight to the next cell's centre.
    path = walk.isBlocked(cells[0]!.cx, cells[0]!.cy) ? points.slice(1) : points;
    return true;
  };

  const interactionAt = (point: Point): InteractionTarget | null => {
    const target = hitTarget(map, point);
    if (!target) return null;
    const ctx = context();
    if (target.kind === "seat") {
      if (ctx.seatedOn === target.seatId) return target;
      if (ctx.occupied.has(target.seatId)) return null;
    }
    if (ctx.seatedOn === null && canInteract(map, self, target, ctx)) return target;
    // Use the same approach cells, booth collisions and seated start as click-to-walk.
    return findPath(walk, walk.cellOf(self), approachCells(map, walk, target), seatOrigin ?? self)
      ? target : null;
  };

  const leaveSeat = () => {
    if (seatId !== "") seatId = "";
  };

  return {
    map,
    frame(dtMs, keys) {
      const usingKeys = keys.dx !== 0 || keys.dy !== 0;
      if (usingKeys) {
        path = [];
        pending = null;
        leaveSeat();
        self = stepWithKeys(check, self, keys, dtMs);
      } else if (path.length > 0) {
        leaveSeat();
        const step = stepAlongPath(check, self, path, dtMs);
        self = step.state;
        path = step.rest;
      } else {
        self = { ...self, moving: false };
      }
      if (seatOrigin !== null && !walk.insideCollision(self)) seatOrigin = null;
      if (seatId === "") sender.update(self);
      // Arrived: interact only once the stop has been reported, so the server never gets a Move after a Sit
      // (a Move stands a seated avatar up).
      if (pending && path.length === 0 && !self.moving && sender.settled(self)) {
        const target = pending;
        pending = null;
        if (canInteract(map, self, target, context())) perform(target);
      }
    },
    interact() {
      const interaction = availableInteraction(map, self, context());
      if (!interaction) return;
      // Like a click: act only once the stop Move is out, so a Sit never reaches the server before it (a Move
      // after a Sit stands the avatar up again).
      if (interaction.kind !== "stand" && (self.moving || !sender.settled(self))) {
        path = [];
        pending = interaction;
        return;
      }
      perform(interaction);
    },
    interactionAt,
    clickAt(point) {
      const target = hitTarget(map, point);
      const ctx = context();
      if (target) {
        if (target.kind === "seat" && ctx.seatedOn === target.seatId) {
          perform({ kind: "stand" });
          return;
        }
        if (ctx.seatedOn === null && canInteract(map, self, target, ctx)) {
          // Here already: stop (if walking) and interact once the stop is reported.
          path = [];
          pending = target;
          return;
        }
        if (walkTo(approachCells(map, walk, target))) pending = target;
        return;
      }
      const goal = nearestWalkable(walk, walk.cellOf(point));
      pending = null;
      if (goal) walkTo([goal]);
    },
    hint() {
      return availableInteraction(map, self, context());
    },
    prompt() {
      return promptAnchor(map, self, context());
    },
    selfView() {
      return { ...self, seatId };
    },
    remoteView(userId) {
      const state = store.getState();
      const person = state.people[userId];
      if (!person || userId === selfId()) return null;
      const seat: MapSeat | undefined = seats.get(person.seatId);
      if (seat) return { x: seat.x, y: seat.y, facing: FACINGS[seat.facing], moving: false, seatId: seat.id };
      const sample = interpolator.sample(userId, now());
      return sample ? { ...sample, seatId: "" } : null;
    },
    dispose() {
      unsubscribe();
    },
  };
}
