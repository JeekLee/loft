import {
  type ClientMessage,
  ClientMessageSchema,
  EmoteKind,
  Facing,
  fromBinary,
  PresenceLeftReason,
  type ServerMessage,
  ServerMessageSchema,
  toBinary,
} from "@loft/protocol";
import { ws } from "msw";

import { type PresenceInput, worldMessages as m, mockAppearance } from "./world-messages";

/**
 * A fake world server for tests and for `pnpm dev` without the Spring server (`VITE_LOFT_MOCKS=true`). It
 * speaks the real protocol (every frame is encoded and decoded with the generated schemas) and follows
 * the server's rules as W1/W2 define them: JoinWorld → own PresenceJoined sequenced first, then a direct
 * Snapshot whose seq covers it (R16); floor broadcasts reach the sender too; per-floor seq; direct replies
 * seq 0; speech bubbles 1..80 code points at most 2/s, emotes at most 3/s, errors as WLD- codes.
 * A few bots walk around, talk and emote so the screen has something to show.
 */

export type MockWorldUser = { userId: string; displayName: string; tag: string };

export type MockWorldOptions = {
  self: MockWorldUser;
  now: () => number;
  random?: () => number;
  /** Bots on the floors (default: three on floor 1, one on floor 2). */
  bots?: (PresenceInput & { floorId: string })[];
  /** Answer JoinWorld with WLD-001 (building full). */
  full?: boolean;
};

export type MockWorld = {
  /** Handles one client message; replies and broadcasts go to `onSend` listeners. */
  handle(message: ClientMessage): void;
  /** One 100 ms step: bots walk (PositionsBatch), sometimes talk or emote. */
  tick(): void;
  onSend(listener: (message: ServerMessage) => void): () => void;
};

type Person = {
  userId: string;
  displayName: string;
  tag: string;
  floorId: string;
  x: number;
  y: number;
  facing: Facing;
  moving: boolean;
  seatId: string;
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
    "#######......#",
    "##.....#######",
    "##############",
  ],
  "2": [
    "#################",
    "#################",
    "#################",
    "#..#............#",
    "#...............#",
    "#...............#",
    "#....##........##",
    "#################",
  ],
};
const TILE = 32;
/** Arrival points (a spawn cell centre) per floor. */
export const SPAWNS: Record<string, { x: number; y: number }> = { "1": { x: 144, y: 144 }, "2": { x: 80, y: 144 } };

const walkable = (floorId: string, cx: number, cy: number) => FLOOR_GRIDS[floorId]?.[cy]?.[cx] === ".";

const defaultBots = (): (PresenceInput & { floorId: string })[] => [
  { userId: "bot-sol", displayName: "솔", tag: "1111", floorId: "1", x: 240, y: 144 },
  { userId: "bot-garam", displayName: "가람", tag: "2222", floorId: "1", x: 304, y: 176 },
  { userId: "bot-daon", displayName: "다온", tag: "3333", floorId: "1", x: 48, y: 144 },
  { userId: "bot-haneul", displayName: "하늘", tag: "4444", floorId: "2", x: 272, y: 144 },
];

const FLOORS = ["1", "2"] as const;
const BOT_LINES = ["안녕하세요!", "이 노래 좋다", "오늘 뭐 틀어요?", "커피 한 잔 할래요?", "ㅋㅋㅋ", "2층 가 봤어요?"];
const BOT_EMOTES = [EmoteKind.THUMBS_UP, EmoteKind.LAUGH, EmoteKind.HEART, EmoteKind.CLAP, EmoteKind.MUSIC];
/** 4 tiles/s at 10 steps/s. */
const BOT_STEP_PX = 12.8;

export function createMockWorld(options: MockWorldOptions): MockWorld {
  const { self, now, random = Math.random, full = false } = options;
  const listeners = new Set<(message: ServerMessage) => void>();
  const seq: Record<string, number> = Object.fromEntries(FLOORS.map((f) => [f, 0]));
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
      x: bot.x ?? 200,
      y: bot.y ?? 200,
      facing: Facing.DOWN,
      moving: false,
      seatId: "",
      appearance: mockAppearance(bot.appearance),
    });
  }

  const send = (message: ServerMessage) => {
    // Through the wire format, so only valid protocol messages leave the mock.
    const wire = fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, message));
    for (const listener of listeners) listener(wire);
  };
  const me = () => people.get(self.userId);
  /** A floor broadcast: next floor seq; reaches the client only when it is joined on that floor. */
  const broadcast = (floorId: string, build: (b: { seq: number; floorId: string }) => ServerMessage) => {
    seq[floorId] = (seq[floorId] ?? 0) + 1;
    const message = build({ seq: seq[floorId] ?? 0, floorId });
    if (joined && me()?.floorId === floorId) send(message);
  };
  const onFloor = (floorId: string) => [...people.values()].filter((p) => p.floorId === floorId);
  const snapshot = (floorId: string) => ({
    floorId,
    seq: seq[floorId] ?? 0,
    selfUserId: self.userId,
    presences: onFloor(floorId),
  });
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
            ...SPAWNS["1"]!,
            facing: Facing.DOWN,
            moving: false,
            seatId: "",
            appearance: mockAppearance(),
          });
          joined = true;
          const person = me()!;
          broadcast("1", (b) => m.joined(b, person));
        }
        joined = true;
        send(m.snapshot(snapshot(me()!.floorId)));
        return;
      }
      case "requestSnapshot":
        if (joined && me()) send(m.snapshot(snapshot(me()!.floorId)));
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
        broadcast(person.floorId, (b) => m.chat(b, person.userId, text, now()));
        return;
      }
      case "sendEmote": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        if (body.value.kind === EmoteKind.UNSPECIFIED) return send(m.error("WLD-005"));
        if (!allow(emoteTimes, 3)) return send(m.error("WLD-004"));
        broadcast(person.floorId, (b) => m.emote(b, person.userId, body.value.kind));
        return;
      }
      case "listFloors":
        send(m.floorList(FLOORS.map((floorId) => ({ floorId, number: Number(floorId), online: onFloor(floorId).length }))));
        return;
      case "useElevator": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        const to = body.value.floorId;
        if (!FLOORS.includes(to as (typeof FLOORS)[number])) return send(m.error("WLD-006"));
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
        return;
      }
      case "sit": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        person.seatId = body.value.seatId;
        broadcast(person.floorId, (b) => m.sit(b, person.userId, person.seatId));
        return;
      }
      case "stand": {
        const person = me();
        if (!joined || !person) return send(m.error("WLD-002"));
        person.seatId = "";
        broadcast(person.floorId, (b) => m.sit(b, person.userId, ""));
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
        ].filter(([x, y]) => walkable(person.floorId, x!, y!));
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
    for (const floorId of FLOORS) {
      const positions = onFloor(floorId)
        .filter((p) => moved.has(p.userId))
        .map((p) => ({ userId: p.userId, x: p.x, y: p.y, facing: p.facing, moving: p.moving }));
      if (positions.length > 0) broadcast(floorId, (b) => m.positions(b, positions));
    }
    moved.clear();
    const bots = [...people.values()].filter((p) => p.userId !== self.userId);
    const bot = bots[Math.floor(random() * bots.length)];
    if (!bot) return;
    const roll = random();
    if (roll < 0.015) {
      const line = BOT_LINES[Math.floor(random() * BOT_LINES.length)] ?? BOT_LINES[0]!;
      broadcast(bot.floorId, (b) => m.chat(b, bot.userId, line, now()));
    } else if (roll < 0.03) {
      const kind = BOT_EMOTES[Math.floor(random() * BOT_EMOTES.length)] ?? EmoteKind.HEART;
      broadcast(bot.floorId, (b) => m.emote(b, bot.userId, kind));
    }
  };

  return {
    handle,
    tick,
    onSend(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}

export type WorldWsHandlerOptions = Omit<MockWorldOptions, "now"> & {
  /** Default: any URL ending in `/ws`. */
  url?: string | RegExp;
  now?: () => number;
  /** Bot step interval, default 100 ms; `null` = no bots moving (deterministic tests). */
  tickMs?: number | null;
};

/** An ArrayBuffer frame: what a browser socket with `binaryType = "arraybuffer"` delivers (MSW passes typed arrays through as-is). */
const frame = (message: ServerMessage): ArrayBuffer => toBinary(ServerMessageSchema, message).slice().buffer;

/** MSW `ws` handler running a `createMockWorld` per connection (binary frames, like the real `/ws`). */
export function worldWsHandler(options: WorldWsHandlerOptions) {
  const { url = /\/ws$/, now = () => Date.now(), tickMs = 100, ...worldOptions } = options;
  const link = ws.link(url);
  return link.addEventListener("connection", ({ client }) => {
    const world = createMockWorld({ ...worldOptions, now });
    world.onSend((message) => client.send(frame(message)));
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
    });
  });
}
