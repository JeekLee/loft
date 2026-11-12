import {
  type ClientMessage,
  ClientMessageSchema,
  EmoteKind,
  Facing,
  fromBinary,
  PresenceLeftReason,
  type ServerMessage,
  ServerMessageSchema,
  StudioExitReason,
  StudioKind,
  StudioSlotState,
  toBinary,
} from "@loft/protocol";
import { ws } from "msw";

import { type PerformMock, performStateMessage } from "./perform";
import { emptyPlaybackState, type PlaybackMock, playbackStateMessage } from "./playback";
import {
  MOCK_WORLD_ID,
  mockAppearance,
  type PresenceInput,
  type SlotInput,
  type StudioInput,
  worldMessages as m,
} from "./world-messages";

/**
 * A fake world server for tests and for `pnpm dev` without the Spring server (`VITE_LOFT_MOCKS=true`). It
 * speaks the real protocol (every frame is encoded and decoded with the generated schemas) and follows
 * the server's rules as W1/W2 define them: JoinWorld → own PresenceJoined sequenced first, then a direct
 * Snapshot whose seq covers it (R16); floor broadcasts reach the sender too; per-floor seq; direct replies
 * seq 0; speech bubbles 1..80 code points at most 2/s, emotes at most 3/s, errors as WLD- codes.
 * A few bots walk around, talk and emote so the screen has something to show.
 *
 * M4 studios: public studios behind the hall's two doors, four doors on floor 2 (open, locked with password
 * "1234", empty, and the viewer's own locked studio). EnterStudio / LeaveStudio follow the plan's rules
 * (door reach 48 px, STU-001..007, 5 wrong passwords → STU-004); a room has its own scope and seq.
 */

export type MockWorldUser = { userId: string; displayName: string; tag: string };

/** A bot on a floor, or inside a studio room when `studioId` is set. */
export type MockBot = PresenceInput & { floorId: string; studioId?: string };

/** A studio of the mock world; `password` set = locked. */
export type MockStudio = {
  studioId: string;
  name: string;
  ownerUserId: string;
  floorId: string;
  slot: number;
  kind: StudioKind;
  password?: string;
  plateColor?: string;
  intro?: string;
  photoVersion?: number;
};

export type MockWorldOptions = {
  self: MockWorldUser;
  now: () => number;
  random?: () => number;
  /** Bots on the floors (default: three on floor 1, one on floor 2). */
  bots?: MockBot[];
  /** Answer JoinWorld with WLD-001 (building full). */
  full?: boolean;
  /** M4 studios (default: `defaultStudios(self)`). */
  studios?: MockStudio[];
  /** People per studio (default 8). */
  studioCapacity?: number;
  /**
   * M5: push the channel's `PlaybackState` right after StudioEntered / a floor-1 snapshot and on every change, like
   * the server (plan "모델 결정"), and answer RequestPlayback (the EMPTY state where no music plays, Ruling R19).
   */
  playback?: PlaybackMock;
  /** M6 direct full stage state after room entry and on changes. */
  perform?: PerformMock;
};

export type MockWorld = {
  /** Handles one client message; replies and broadcasts go to `onSend` listeners. */
  handle(message: ClientMessage): void;
  /** One 100 ms step: bots walk (PositionsBatch), sometimes talk or emote. */
  tick(): void;
  onSend(listener: (message: ServerMessage) => void): () => void;
  /** The connection is gone: drop outside subscriptions (the playback mock's change listener). */
  dispose(): void;
};

type Person = {
  userId: string;
  displayName: string;
  tag: string;
  floorId: string;
  /** The studio room the person is in ("" = on the floor). */
  studioId: string;
  x: number;
  y: number;
  facing: Facing;
  moving: boolean;
  seatId: string;
  away: boolean;
  appearance: ReturnType<typeof mockAppearance>;
};

/**
 * Walkable cells of the mock floors (`#` blocked), as in maps/conformance/{hall-1f,floor-template}.walk.json.
 * Bots walk cell to cell on them so they stay on the floor in dev.
 */
export const FLOOR_GRIDS: Record<string, readonly string[]> = {
  "1": [
    "##############",
    "##############",
    "##############",
    "#.....########",
    "#.......######",
    "#............#",
    "#............#",
    "##############",
  ],
  "2": [
    "#################",
    "#################",
    "#################",
    "#...............#",
    "#...............#",
    "#...............#",
    "#....##........##",
    "#################",
  ],
};
const TILE = 32;
/**
 * Walkable cells of the studio map (maps/conformance/studio.walk.json) with the booth (columns 7-8, rows 2-6)
 * closed, as the server treats it until M6.
 */
export const STUDIO_GRID: readonly string[] = [
  "##########",
  "##########",
  "######.###",
  "#...#..###",
  "#......###",
  "#......###",
  "####..####",
  "##########",
];
/** Arrival points (a spawn cell centre) per floor. */
export const SPAWNS: Record<string, { x: number; y: number }> = { "1": { x: 144, y: 144 }, "2": { x: 80, y: 144 } };
/** Studio map: the spawn cell centre and the exit door rect. */
const STUDIO_SPAWN = { x: 208, y: 112 };
const STUDIO_EXIT = { x: 192, y: 64, width: 32, height: 32 };
/** Door rects (map `door` objects): hall-1f public studio doors by slot, floor-template studio doors by slot. */
const PUBLIC_DOORS: Record<number, { x: number; y: number; width: number; height: number }> = {
  1: { x: 96, y: 96, width: 32, height: 32 },
  2: { x: 128, y: 96, width: 32, height: 32 },
};
const floorDoor = (slot: number) => ({ x: 128 + (slot - 1) * 96, y: 96, width: 32, height: 32 });
/** R25: feet within 48 px of the door rect. */
const DOOR_REACH_PX = 48;
const PASSWORD_FAILURES = 5;
const PASSWORD_WINDOW_MS = 10 * 60 * 1000;

const gridOf = (person: { floorId: string; studioId: string }) =>
  person.studioId ? STUDIO_GRID : FLOOR_GRIDS[person.floorId];
const walkable = (person: { floorId: string; studioId: string }, cx: number, cy: number) =>
  gridOf(person)?.[cy]?.[cx] === ".";

const distanceToRect = (r: { x: number; y: number; width: number; height: number }, p: { x: number; y: number }) =>
  Math.hypot(Math.max(r.x - p.x, 0, p.x - (r.x + r.width)), Math.max(r.y - p.y, 0, p.y - (r.y + r.height)));

/** The mock's studios: two public ones on floor 1, and floor 2 = open, locked ("1234"), empty, the viewer's own. */
export const defaultStudios = (self: MockWorldUser): MockStudio[] => [
  { studioId: "public-1", name: "공개 작업실 1", ownerUserId: "", floorId: "1", slot: 1, kind: StudioKind.PUBLIC },
  { studioId: "public-2", name: "공개 작업실 2", ownerUserId: "", floorId: "1", slot: 2, kind: StudioKind.PUBLIC },
  { studioId: "s-sol", name: "솔의 방", plateColor: "SKY", intro: "새벽까지 천천히, 같이 곡을 만들어요.", photoVersion: 1, ownerUserId: "bot-sol", floorId: "2", slot: 1, kind: StudioKind.ALLOCATED },
  {
    studioId: "s-secret",
    plateColor: "PINK", intro: "오늘은 조용히 작업해요.", photoVersion: 1,
    name: "비밀 작업실",
    ownerUserId: "bot-garam",
    floorId: "2",
    slot: 2,
    kind: StudioKind.ALLOCATED,
    password: "1234",
  },
  {
    studioId: "s-mine",
    name: `${self.displayName}의 작업실`,
    ownerUserId: self.userId,
    floorId: "2",
    slot: 4,
    kind: StudioKind.ALLOCATED,
    password: "0000",
  },
];

const defaultBots = (): MockBot[] => [
  { userId: "bot-sol", displayName: "솔", tag: "1111", floorId: "1", x: 240, y: 144 },
  { userId: "bot-garam", displayName: "가람", tag: "2222", floorId: "1", x: 304, y: 176 },
  { userId: "bot-daon", displayName: "다온", tag: "3333", floorId: "1", x: 48, y: 144 },
  { userId: "bot-haneul", displayName: "하늘", tag: "4444", floorId: "2", x: 272, y: 144 },
  { userId: "bot-bom", displayName: "봄", tag: "5555", floorId: "2", studioId: "s-sol", x: 80, y: 144 },
];

const FLOORS = ["1", "2"] as const;
const BOT_LINES = ["안녕하세요!", "이 노래 좋다", "오늘 뭐 틀어요?", "커피 한 잔 할래요?", "ㅋㅋㅋ", "2층 가 봤어요?"];
const BOT_EMOTES = [EmoteKind.THUMBS_UP, EmoteKind.LAUGH, EmoteKind.HEART, EmoteKind.CLAP, EmoteKind.MUSIC];
/** 4 tiles/s at 10 steps/s. */
const BOT_STEP_PX = 12.8;

export function createMockWorld(options: MockWorldOptions): MockWorld {
  const { self, now, random = Math.random, full = false, studioCapacity = 8 } = options;
  const studios = options.studios ?? defaultStudios(self);
  const listeners = new Set<(message: ServerMessage) => void>();
  /** Seq per scope: a floor id, or `room:<studio id>`. */
  const seq: Record<string, number> = Object.fromEntries(FLOORS.map((f) => [f, 0]));
  /** Wrong-password times per studio (the viewer's attempts). */
  const failures = new Map<string, number[]>();
  const people = new Map<string, Person>();
  const targets = new Map<string, { x: number; y: number }>();
  const moved = new Set<string>();
  const chatTimes: number[] = [];
  const emoteTimes: number[] = [];
  let joined = false;

  for (const bot of options.bots ?? defaultBots()) {
    people.set(bot.userId, {
      userId: bot.userId,
      displayName: bot.displayName ?? bot.userId,
      tag: bot.tag ?? "0000",
      floorId: bot.floorId,
      studioId: bot.studioId ?? "",
      x: bot.x ?? 200,
      y: bot.y ?? 200,
      facing: Facing.DOWN,
      moving: false,
      seatId: "",
      away: bot.away ?? false,
      appearance: mockAppearance(bot.appearance),
    });
  }

  const send = (message: ServerMessage) => {
    // Through the wire format, so only valid protocol messages leave the mock.
    const wire = fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, message));
    for (const listener of listeners) listener(wire);
  };
  const me = () => people.get(self.userId);
  /** M5: the playback channel of where the person is (room, floor 1 = hall, elsewhere none). */
  const channelOfPerson = (p: Person) => (p.studioId ? `studio:${p.studioId}` : p.floorId === "1" ? "hall" : null);
  const pushPlayback = (p: Person | undefined) => {
    const channel = p && options.playback ? channelOfPerson(p) : null;
    if (channel !== null) send(playbackStateMessage(options.playback!.wire(channel), MOCK_WORLD_ID));
  };
  const offPlayback = options.playback?.onChange((channel) => {
    const p = me();
    if (joined && p && channelOfPerson(p) === channel) pushPlayback(p);
  });
  const pushPerform = (p: Person | undefined) => {
    if (p?.studioId && options.perform) send(performStateMessage(options.perform.read(p.studioId), MOCK_WORLD_ID));
  };
  const offPerform = options.perform?.onChange((studioId) => {
    if (joined && me()?.studioId === studioId) pushPerform(me());
  });
  type Where = { floorId: string; studioId: string };
  const scopeKey = (w: Where) => (w.studioId ? `room:${w.studioId}` : w.floorId);
  /**
   * A floor (or room) broadcast: next seq of that scope; reaches the client only when it is joined there.
   * The envelope builder gets a floor scope, or a room scope (`studioId`, floor empty).
   */
  const broadcast = (
    where: string | Where,
    build: (b: { seq: number; floorId: string; studioId?: string }) => ServerMessage,
  ) => {
    const w = typeof where === "string" ? { floorId: where, studioId: "" } : where;
    const key = scopeKey(w);
    seq[key] = (seq[key] ?? 0) + 1;
    const message = build(w.studioId ? { seq: seq[key] ?? 0, floorId: "", studioId: w.studioId } : { seq: seq[key] ?? 0, floorId: w.floorId });
    const person = me();
    if (joined && person && scopeKey(person) === key) send(message);
  };
  const onFloor = (floorId: string) => [...people.values()].filter((p) => p.floorId === floorId && !p.studioId);
  const inRoom = (studioId: string) => [...people.values()].filter((p) => p.studioId === studioId);
  const studioOf = (studioId: string) => studios.find((s) => s.studioId === studioId);
  const studioInput = (s: MockStudio): StudioInput => ({
    studioId: s.studioId,
    name: s.name,
    ownerUserId: s.ownerUserId,
    locked: s.password !== undefined,
    floorId: s.floorId,
    slot: s.slot,
    kind: s.kind,
  });
  const slotsOf = (floorId: string): SlotInput[] =>
    studios
      .filter((s) => s.floorId === floorId && s.kind === StudioKind.ALLOCATED)
      .map((s) => ({
        slot: s.slot,
        state: s.password !== undefined ? StudioSlotState.LOCKED : StudioSlotState.OCCUPIED,
        name: s.name,
        studioId: s.studioId,
        online: inRoom(s.studioId).length,
        plateColor: s.plateColor,
        intro: s.intro,
        photoVersion: s.photoVersion,
      }));
  const snapshot = (floorId: string) => ({
    floorId,
    seq: seq[floorId] ?? 0,
    selfUserId: self.userId,
    presences: onFloor(floorId),
    slots: slotsOf(floorId),
  });
  const roomSnapshot = (studio: MockStudio) => ({
    studio: studioInput(studio),
    seq: seq[`room:${studio.studioId}`] ?? 0,
    selfUserId: self.userId,
    presences: inRoom(studio.studioId),
  });
  /** The snapshot of wherever the viewer is. */
  const currentSnapshot = (person: Person) => {
    const studio = person.studioId ? studioOf(person.studioId) : undefined;
    return studio ? m.snapshot(roomSnapshot(studio)) : m.snapshot(snapshot(person.floorId));
  };
  const doorOf = (studio: MockStudio) => (studio.kind === StudioKind.PUBLIC ? PUBLIC_DOORS[studio.slot] : floorDoor(studio.slot));
  const slotChanged = (studio: MockStudio) => {
    if (studio.kind !== StudioKind.ALLOCATED) return;
    const slot = slotsOf(studio.floorId).find((s) => s.slot === studio.slot);
    if (slot) broadcast(studio.floorId, (b) => m.slotUpdated(b, slot));
  };
  /** Wrong-password limit: 5 failures within 10 minutes. */
  const rateLimited = (studioId: string) => {
    const times = (failures.get(studioId) ?? []).filter((t) => now() - t < PASSWORD_WINDOW_MS);
    failures.set(studioId, times);
    return times.length >= PASSWORD_FAILURES;
  };

  const enterStudio = (person: Person, studioId: string, password: string) => {
    const studio = studioOf(studioId);
    if (!studio) return send(m.error("STU-005"));
    if (person.studioId) return send(m.error("STU-007"));
    const door = doorOf(studio);
    if (studio.floorId !== person.floorId || !door || distanceToRect(door, person) > DOOR_REACH_PX) {
      return send(m.error("STU-006"));
    }
    if (inRoom(studioId).length >= studioCapacity) return send(m.error("STU-001"));
    if (studio.password !== undefined && studio.ownerUserId !== person.userId) {
      if (rateLimited(studioId)) return send(m.error("STU-004"));
      if (password === "") return send(m.error("STU-002"));
      if (password !== studio.password) {
        failures.get(studioId)?.push(now());
        return send(m.error("STU-003"));
      }
      failures.delete(studioId);
    }
    const from = { floorId: person.floorId, studioId: "" };
    Object.assign(person, { studioId, ...STUDIO_SPAWN, facing: Facing.UP, moving: false, seatId: "" });
    broadcast(from, (b) => m.left(b, person.userId, PresenceLeftReason.FLOOR_CHANGED));
    broadcast(person, (b) => m.joined(b, person));
    send(m.studioEntered(roomSnapshot(studio)));
    pushPerform(person);
    pushPlayback(person);
    slotChanged(studio);
  };

  const leaveStudio = (person: Person, reason: StudioExitReason) => {
    const studio = studioOf(person.studioId);
    if (!studio) return send(m.error("STU-007"));
    if (reason === StudioExitReason.LEFT && distanceToRect(STUDIO_EXIT, person) > DOOR_REACH_PX) {
      return send(m.error("STU-006"));
    }
    const room = { floorId: person.floorId, studioId: studio.studioId };
    const door = doorOf(studio) ?? STUDIO_EXIT;
    person.studioId = "";
    Object.assign(person, { x: door.x + door.width / 2, y: door.y + door.height / 2, facing: Facing.DOWN, moving: false, seatId: "" });
    broadcast(room, (b) => m.left(b, person.userId, PresenceLeftReason.FLOOR_CHANGED));
    broadcast(person.floorId, (b) => m.joined(b, person));
    send(m.studioExited(studio.studioId, snapshot(person.floorId), reason));
    pushPlayback(person);
    slotChanged(studio);
  };
  const allow = (times: number[], max: number) => {
    const t = now();
    while (times.length > 0 && t - (times[0] ?? 0) >= 1000) times.shift();
    if (times.length >= max) return false;
    times.push(t);
    return true;
  };

  const handle = (message: ClientMessage) => {
    const body = message.body;
    switch (body.case) {
      case "talkbackHold": {
        const person = me();
        if (joined && person?.studioId) options.perform?.hold(person.studioId, self.userId, body.value.holding);
        break;
      }
      case "setTalkbackEnabled": {
        const person = me();
        if (joined && person?.studioId) options.perform?.setEnabled(person.studioId, self.userId, body.value.enabled);
        break;
      }
      case "ping":
        send(m.pong(Number(body.value.clientSentAtMs), now()));
        return;
      case "joinWorld": {
        if (full) {
          send(m.error("WLD-001"));
          return;
        }
        if (!me()) {
          people.set(self.userId, {
            ...self,
            floorId: "1",
            studioId: "",
            ...SPAWNS["1"]!,
            facing: Facing.DOWN,
            moving: false,
            seatId: "",
            away: false,
            appearance: mockAppearance(),
          });
          joined = true;
          const person = me()!;
          broadcast("1", (b) => m.joined(b, person));
        }
        joined = true;
        const resumed = me()!;
        if (resumed.away) {
          resumed.away = false;
          broadcast(resumed, b => m.updated(b, resumed.userId, resumed.displayName, resumed.tag, false));
        }
        send(currentSnapshot(resumed));
        pushPerform(me());
        pushPlayback(me());
        return;
      }
      case "setAway": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        if (person.away === body.value.away) return;
        person.away = body.value.away;
        broadcast(person, b => m.updated(b, person.userId, person.displayName, person.tag, person.away));
        return;
      }
      case "requestSnapshot":
        if (joined && me()) {
          send(currentSnapshot(me()!));
          pushPerform(me());
        }
        return;
      case "move": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        Object.assign(person, { x: body.value.x, y: body.value.y, moving: body.value.moving, seatId: "" });
        if (body.value.facing !== Facing.UNSPECIFIED) person.facing = body.value.facing;
        moved.add(person.userId);
        return;
      }
      case "sendChat": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        const text = body.value.text.trim();
        const length = [...text].length;
        if (length < 1 || length > 80) return send(m.error("WLD-003"));
        if (!allow(chatTimes, 2)) return send(m.error("WLD-004"));
        broadcast(person, (b) => m.chat(b, person.userId, text, now()));
        return;
      }
      case "sendEmote": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        if (body.value.kind === EmoteKind.UNSPECIFIED) return send(m.error("WLD-005"));
        if (!allow(emoteTimes, 3)) return send(m.error("WLD-004"));
        broadcast(person, (b) => m.emote(b, person.userId, body.value.kind));
        return;
      }
      case "listFloors":
        send(
          m.floorList(
            FLOORS.map((floorId) => ({
              floorId,
              number: Number(floorId),
              // The hallway and the floor's rooms.
              online: [...people.values()].filter((p) => p.floorId === floorId).length,
              slots: slotsOf(floorId),
            })),
            studios.filter(s => s.floorId === "1").map(s => ({ slot: s.slot, studioId: s.studioId, name: s.name, state: StudioSlotState.OCCUPIED, online: inRoom(s.studioId).length })),
          ),
        );
        return;
      case "useElevator": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        const to = body.value.floorId;
        if (!FLOORS.includes(to as (typeof FLOORS)[number])) return send(m.error("WLD-006"));
        if (person.studioId) return send(m.error("WLD-008"));
        if (to === person.floorId) return send(m.error("WLD-007"));
        const from = person.floorId;
        // The old floor hears the leave (the mover is no longer there). R16: the new floor's PresenceJoined
        // goes to every joined connection there, the mover included, before FloorChanged; the embedded
        // snapshot's seq covers it.
        person.floorId = to;
        Object.assign(person, SPAWNS[to] ?? {}, { seatId: "", moving: false });
        broadcast(from, (b) => m.left(b, person.userId, PresenceLeftReason.FLOOR_CHANGED));
        broadcast(to, (b) => m.joined(b, person));
        send(m.floorChanged(from, snapshot(to)));
        pushPlayback(person);
        return;
      }
      case "sit": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        person.seatId = body.value.seatId;
        broadcast(person, (b) => m.sit(b, person.userId, person.seatId));
        return;
      }
      case "stand": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        person.seatId = "";
        broadcast(person, (b) => m.sit(b, person.userId, ""));
        return;
      }
      case "enterStudio": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        enterStudio(person, body.value.studioId, body.value.password);
        return;
      }
      case "leaveStudio": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        leaveStudio(person, StudioExitReason.LEFT);
        return;
      }
      case "requestPlayback": {
        const person = me();
        const channel = joined && person && options.playback ? channelOfPerson(person) : null;
        if (channel === null) send(playbackStateMessage(emptyPlaybackState(), MOCK_WORLD_ID));
        else pushPlayback(person);
        return;
      }
      case undefined:
        send(m.error("COM-400"));
        return;
    }
  };

  const walkBots = () => {
    for (const person of people.values()) {
      if (person.userId === self.userId) continue;
      let target = targets.get(person.userId);
      if (!target) {
        if (random() > 0.15) {
          if (person.moving) {
            person.moving = false;
            moved.add(person.userId);
          }
          continue;
        }
        // A random walkable 4-neighbour cell: bots never leave the floor or cross furniture.
        const cx = Math.floor(person.x / TILE);
        const cy = Math.floor(person.y / TILE);
        const options = [
          [cx + 1, cy],
          [cx - 1, cy],
          [cx, cy + 1],
          [cx, cy - 1],
        ].filter(([x, y]) => walkable(person, x!, y!));
        const next = options[Math.floor(random() * options.length)];
        if (!next) continue;
        target = { x: next[0]! * TILE + TILE / 2, y: next[1]! * TILE + TILE / 2 };
        targets.set(person.userId, target);
      }
      const dx = target.x - person.x;
      const dy = target.y - person.y;
      const distance = Math.hypot(dx, dy);
      if (distance <= BOT_STEP_PX) {
        Object.assign(person, { x: target.x, y: target.y, moving: false });
        targets.delete(person.userId);
      } else {
        person.x = Math.round(person.x + (dx / distance) * BOT_STEP_PX);
        person.y = Math.round(person.y + (dy / distance) * BOT_STEP_PX);
        person.moving = true;
        person.facing = Math.abs(dx) >= Math.abs(dy) ? (dx > 0 ? Facing.RIGHT : Facing.LEFT) : dy > 0 ? Facing.DOWN : Facing.UP;
      }
      moved.add(person.userId);
    }
  };

  const tick = () => {
    walkBots();
    const scopes: Where[] = [
      ...FLOORS.map((floorId) => ({ floorId, studioId: "" })),
      ...studios.map((s) => ({ floorId: s.floorId, studioId: s.studioId })),
    ];
    for (const where of scopes) {
      const positions = (where.studioId ? inRoom(where.studioId) : onFloor(where.floorId))
        .filter((p) => moved.has(p.userId))
        .map((p) => ({ userId: p.userId, x: p.x, y: p.y, facing: p.facing, moving: p.moving }));
      if (positions.length > 0) broadcast(where, (b) => m.positions(b, positions));
    }
    moved.clear();
    const bots = [...people.values()].filter((p) => p.userId !== self.userId);
    const bot = bots[Math.floor(random() * bots.length)];
    if (!bot) return;
    const roll = random();
    if (roll < 0.015) {
      const line = BOT_LINES[Math.floor(random() * BOT_LINES.length)] ?? BOT_LINES[0]!;
      broadcast(bot, (b) => m.chat(b, bot.userId, line, now()));
    } else if (roll < 0.03) {
      const kind = BOT_EMOTES[Math.floor(random() * BOT_EMOTES.length)] ?? EmoteKind.HEART;
      broadcast(bot, (b) => m.emote(b, bot.userId, kind));
    }
  };

  return {
    handle,
    tick,
    onSend(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    dispose() {
      offPlayback?.();
      offPerform?.();
    },
  };
}

export type WorldWsHandlerOptions = Omit<MockWorldOptions, "now"> & {
  /** Default: any URL ending in `/ws`. */
  url?: string | RegExp;
  now?: () => number;
  /** Bot step interval, default 100 ms; `null` = no bots moving (deterministic tests). */
  tickMs?: number | null;
  onConnected?: (send: (message: ServerMessage) => void) => () => void;
};

/** An ArrayBuffer frame: what a browser socket with `binaryType = "arraybuffer"` delivers (MSW passes typed arrays through as-is). */
const frame = (message: ServerMessage): ArrayBuffer => toBinary(ServerMessageSchema, message).slice().buffer;

/** MSW `ws` handler running a `createMockWorld` per connection (binary frames, like the real `/ws`). */
export function worldWsHandler(options: WorldWsHandlerOptions) {
  const { url = /\/ws$/, now = () => Date.now(), tickMs = 100, onConnected, ...worldOptions } = options;
  const link = ws.link(url);
  return link.addEventListener("connection", ({ client }) => {
    const world = createMockWorld({ ...worldOptions, now });
    world.onSend((message) => client.send(frame(message)));
    const offPersonal = onConnected?.(message => client.send(frame(message)));
    const timer = tickMs === null ? null : setInterval(world.tick, tickMs);
    client.addEventListener("message", (event) => {
      const data: unknown = event.data;
      const decode = (bytes: ArrayBuffer) => {
        try {
          world.handle(fromBinary(ClientMessageSchema, new Uint8Array(bytes)));
        } catch {
          client.send(frame(m.error("COM-400")));
        }
      };
      if (data instanceof ArrayBuffer) decode(data);
      else if (ArrayBuffer.isView(data)) decode(new Uint8Array(data.buffer, data.byteOffset, data.byteLength).slice().buffer);
      else if (data instanceof Blob) void data.arrayBuffer().then(decode);
      else client.send(frame(m.error("COM-400")));
    });
    client.addEventListener("close", () => {
      if (timer !== null) clearInterval(timer);
      offPersonal?.();
      world.dispose();
    });
  });
}
