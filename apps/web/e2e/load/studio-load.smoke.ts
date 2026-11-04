import { writeFileSync } from "node:fs";
import { monitorEventLoopDelay } from "node:perf_hooks";

import {
  ClientMessageSchema,
  create,
  type EmoteKind,
  Facing,
  fromBinary,
  type ServerMessage,
  ServerMessageSchema,
  type Snapshot,
  toBinary,
} from "@loft/protocol";
import { expect, test } from "@playwright/test";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };

import { type CookieJar, loadWalk, percentile, round, seededRandom, session, signUp, tickMetric, type WalkModel } from "./harness";
import { LOAD_ADMIN_EMAIL, LOAD_ORIGIN } from "./origin";

// Studio load smoke (M4 S8, docs/load-smoke.md): four studios with eight people each — public-1 and public-2 on
// floor 1, two allocated studios on floor 2 — plus ten people in the corridors (five per floor), walking, talking and
// emoting for LOFT_LOAD_SECONDS (60). Every client checks what it receives against where it is: a frame scoped to
// another floor or room, a position or bubble of someone not in its own floor or room, or a bubble tagged with
// another scope counts as out of scope. Also corrections, seq gaps per scope, errors, unexpected closes, the
// end-to-end PositionsBatch latency and the server's tick time. Run: `corepack pnpm load:smoke:studios`.

const SECONDS = Number(process.env.LOFT_LOAD_SECONDS ?? 60);
const PER_STUDIO = 8;
const CORRIDOR_PER_FLOOR = 5;
const SPEED_PX_PER_S = 112;
const TICK_MS = 50;
const CHAT_CHANCE = 0.1;
const EMOTE_CHANCE = 0.15;
const TALK_GAP_MS = 1000;

const random = seededRandom();
const walks: Record<string, WalkModel> = {
  "hall-1f": loadWalk("hall-1f"),
  "floor-template": loadWalk("floor-template"),
  // The booth (maps/studio.tmj `booth`, cells 7–8 × 2–6) is closed until M6: the server refuses moves into it.
  studio: loadWalk("studio", [{ x: 7, y: 2, width: 2, height: 5 }]),
};
/** Where a floor-2 door is opened from: the door's own cell (floor-template.walk.json doorCells). */
const DOOR_CELL_X: Record<number, number> = { 1: 4, 2: 7, 3: 10, 4: 13 };

const sentAt = new Map<string, { at: number; ambiguous: boolean }>();
const latencies: number[] = [];
const counters = {
  joined: 0,
  inPlace: 0,
  movesSent: 0,
  positionsReceived: 0,
  chatsSent: 0,
  chatsReceived: 0,
  emotesSent: 0,
  emotesReceived: 0,
  corrections: 0,
  seqGaps: 0,
  outOfScope: 0,
  unexpectedCloses: 0,
  ambiguousSkipped: 0,
  errors: {} as Record<string, number>,
  outOfScopeSamples: [] as string[],
  correctionSamples: [] as string[],
  gapSamples: [] as string[],
};

type ClientBodyInit = NonNullable<NonNullable<Parameters<typeof create<typeof ClientMessageSchema>>[1]>["body"]>;
type Point = { x: number; y: number };

class Bot {
  userId = "";
  x = 0;
  y = 0;
  /** `f:<floorId>` or `s:<studioId>`: where the bot is, as the server last said. */
  scope = "";
  mapId = "";
  floorId = "";
  /** Everyone on the bot's floor or in its room, itself included (snapshot + joins − leaves). */
  readonly members = new Set<string>();
  walking = false;
  private joinedOnce = false;
  /**
   * The scope an EnterStudio / UseElevator / JoinWorld is taking the bot to, until its snapshot arrives. Events of
   * that scope before it are covered by the snapshot (client.proto: Snapshot.seq >= their seq) and are dropped, as a
   * real client does; the entrant's own PresenceJoined is one of them.
   */
  private arriving: string | null = "join";
  private seq = -1n;
  private inputSeq = 0;
  private path: Point[] = [];
  private pause = 0;
  private lastChat = -Infinity;
  private lastEmote = -Infinity;
  private closing = false;
  private readonly waiters: { match: (m: ServerMessage) => boolean; resolve: (m: ServerMessage) => void }[] = [];
  private readonly socket: WebSocket;

  constructor(
    wsUrl: string,
    jar: CookieJar,
    readonly label: string,
  ) {
    this.socket = new WebSocket(wsUrl, { headers: { cookie: jar.header(), origin: LOAD_ORIGIN } } as never);
    this.socket.binaryType = "arraybuffer";
    this.socket.onopen = () => this.send({ case: "joinWorld", value: {} });
    this.socket.onmessage = (event) => this.receive(fromBinary(ServerMessageSchema, new Uint8Array(event.data as ArrayBuffer)));
    this.socket.onclose = (event) => {
      if (!this.closing) {
        counters.unexpectedCloses++;
        counters.errors[`close-${event.code}`] = (counters.errors[`close-${event.code}`] ?? 0) + 1;
      }
    };
  }

  private send(body: ClientBodyInit) {
    if (this.socket.readyState === WebSocket.OPEN) this.socket.send(toBinary(ClientMessageSchema, create(ClientMessageSchema, { body })));
  }

  /** The next message that `match`es (from now on). */
  private next(match: (m: ServerMessage) => boolean): Promise<ServerMessage> {
    return new Promise((resolve) => this.waiters.push({ match, resolve }));
  }

  private outOfScope(what: string) {
    counters.outOfScope++;
    if (counters.outOfScopeSamples.length < 10) counters.outOfScopeSamples.push(`${this.label} in ${this.scope}: ${what}`);
  }

  private adopt(snapshot: Snapshot | undefined, scope: string) {
    if (!snapshot) return;
    this.arriving = null;
    this.scope = scope;
    this.seq = snapshot.seq;
    this.userId = snapshot.selfUserId;
    this.mapId = snapshot.floor?.mapId ?? "";
    if (snapshot.floor?.floorId && !scope.startsWith("s:")) this.floorId = snapshot.floor.floorId;
    this.members.clear();
    for (const p of snapshot.presences) this.members.add(p.userId);
    const self = snapshot.presences.find((p) => p.userId === this.userId);
    if (self) {
      this.x = self.x;
      this.y = self.y;
    }
    this.path = [];
  }

  private receive(message: ServerMessage) {
    const now = performance.now();
    const body = message.body;
    switch (body.case) {
      case "snapshot":
        this.adopt(body.value, `f:${message.scope?.floorId ?? body.value.floor?.floorId ?? ""}`);
        if (!this.joinedOnce) {
          this.joinedOnce = true;
          counters.joined++;
        }
        break;
      case "floorChanged":
        this.adopt(body.value.snapshot, `f:${message.scope?.floorId ?? ""}`);
        break;
      case "studioEntered":
        this.adopt(body.value.snapshot, `s:${body.value.studio?.studioId ?? ""}`);
        break;
      case "studioExited":
        this.adopt(body.value.snapshot, `f:${message.scope?.floorId ?? ""}`);
        break;
      default:
        this.check(message, now);
    }
    for (const waiter of [...this.waiters]) {
      if (waiter.match(message)) {
        this.waiters.splice(this.waiters.indexOf(waiter), 1);
        waiter.resolve(message);
      }
    }
  }

  /** A floor or room event: in this bot's scope, in seq order, about its own people. */
  private check(message: ServerMessage, now: number) {
    const scope = message.scope;
    const scoped = scope && (scope.studioId || scope.floorId) ? (scope.studioId ? `s:${scope.studioId}` : `f:${scope.floorId}`) : null;
    if (this.arriving === "join" && message.body.case !== "error") return; // before the first snapshot
    if (scoped !== null && scoped === this.arriving) return; // covered by the snapshot on its way
    if (scoped !== null && scoped !== this.scope) this.outOfScope(`${message.body.case} scoped ${scoped}`);
    if (message.seq > 0n) {
      if (this.seq >= 0n && message.seq !== this.seq + 1n) {
        counters.seqGaps++;
        if (counters.gapSamples.length < 10) counters.gapSamples.push(`${this.label} in ${this.scope}: ${message.body.case} seq ${message.seq} after ${this.seq}`);
      }
      this.seq = message.seq;
    }
    const body = message.body;
    switch (body.case) {
      case "presenceJoined":
        if (body.value.presence) this.members.add(body.value.presence.userId);
        break;
      case "presenceLeft":
        this.members.delete(body.value.userId);
        break;
      case "positionsBatch":
        for (const p of body.value.positions) {
          counters.positionsReceived++;
          if (!this.members.has(p.userId)) this.outOfScope(`position of ${p.userId}`);
          const sent = sentAt.get(`${p.userId}@${p.x},${p.y}`);
          if (sent?.ambiguous) counters.ambiguousSkipped++;
          else if (sent !== undefined) latencies.push(now - sent.at);
        }
        break;
      case "chatBubble":
        counters.chatsReceived++;
        if (!this.members.has(body.value.userId)) this.outOfScope(`bubble of ${body.value.userId}`);
        if (!body.value.text.startsWith(`[${this.scope}]`)) this.outOfScope(`bubble "${body.value.text}"`);
        break;
      case "emote":
        counters.emotesReceived++;
        if (!this.members.has(body.value.userId)) this.outOfScope(`emote of ${body.value.userId}`);
        break;
      case "positionCorrection":
        counters.corrections++;
        if (counters.correctionSamples.length < 10) {
          counters.correctionSamples.push(`${this.label} in ${this.scope} walking=${this.walking}: (${this.x},${this.y}) → (${body.value.x},${body.value.y})`);
        }
        this.x = body.value.x;
        this.y = body.value.y;
        this.path = [];
        break;
      case "error":
        counters.errors[body.value.code] = (counters.errors[body.value.code] ?? 0) + 1;
        break;
      default:
        break;
    }
  }

  private move(x: number, y: number, moving: boolean) {
    const dx = x - this.x;
    const dy = y - this.y;
    const facing = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? Facing.RIGHT : Facing.LEFT) : dy > 0 ? Facing.DOWN : Facing.UP;
    this.x = x;
    this.y = y;
    const key = `${this.userId}@${x},${y}`;
    sentAt.set(key, { at: performance.now(), ambiguous: sentAt.has(key) });
    this.send({ case: "move", value: { x, y, facing, moving, inputSeq: ++this.inputSeq } });
    counters.movesSent++;
  }

  /** Setup walk: straight, axis-aligned legs through free cells, at the random walk's speed. */
  async walkPath(points: Point[]) {
    const max = Math.trunc((SPEED_PX_PER_S * TICK_MS) / 1000);
    for (const [i, target] of points.entries()) {
      while (this.x !== target.x || this.y !== target.y) {
        const nx = this.x + Math.sign(target.x - this.x) * Math.min(max, Math.abs(target.x - this.x));
        const ny = this.y + Math.sign(target.y - this.y) * Math.min(max, Math.abs(target.y - this.y));
        this.move(nx, ny, !(i === points.length - 1 && nx === target.x && ny === target.y));
        await new Promise((resolve) => setTimeout(resolve, TICK_MS));
      }
    }
  }

  /** From wherever the bot stands to its own cell's centre, then along `points`. */
  async walkFromHere(points: Point[]) {
    const walk = walks[this.mapId] as WalkModel;
    await this.walkPath([{ x: walk.centre(walk.cellOf(this.x)), y: walk.centre(walk.cellOf(this.y)) }, ...points]);
  }

  async ride(floorId: string) {
    const reply = this.next((m) => m.body.case === "floorChanged" || m.body.case === "error");
    this.arriving = `f:${floorId}`;
    this.send({ case: "useElevator", value: { floorId } });
    const m = await reply;
    expect(m.body.case, `${this.label} rides to ${floorId}`).toBe("floorChanged");
    // The server places the avatar with an empty move budget (MoveBudget, ADR-0010): a real client starts walking
    // well after the dialog closes; a Move in the same millisecond would be corrected.
    await new Promise((resolve) => setTimeout(resolve, 2 * TICK_MS));
  }

  async enter(studioId: string) {
    const reply = this.next((m) => m.body.case === "studioEntered" || m.body.case === "error");
    this.arriving = `s:${studioId}`;
    this.send({ case: "enterStudio", value: { studioId, password: "" } });
    const m = await reply;
    expect(m.body.case === "error" ? m.body.value.code : m.body.case, `${this.label} enters ${studioId}`).toBe("studioEntered");
  }

  /** One 20 Hz step of the random walk (free 4-neighbour cells of the current map), now and then talking. */
  step() {
    if (!this.walking) return;
    const now = performance.now();
    if (random() < CHAT_CHANCE * (TICK_MS / 1000) && now - this.lastChat >= TALK_GAP_MS) {
      this.lastChat = now;
      this.send({ case: "sendChat", value: { text: `[${this.scope}] 안녕 ${Math.floor(random() * 1000)}` } });
      counters.chatsSent++;
    }
    if (random() < EMOTE_CHANCE * (TICK_MS / 1000) && now - this.lastEmote >= TALK_GAP_MS) {
      this.lastEmote = now;
      this.send({ case: "sendEmote", value: { kind: (1 + Math.floor(random() * 6)) as EmoteKind } });
      counters.emotesSent++;
    }
    if (this.pause > 0) {
      this.pause--;
      return;
    }
    if (this.path.length === 0) this.plan();
    const target = this.path[0];
    if (!target) return;
    const max = (SPEED_PX_PER_S * TICK_MS) / 1000;
    const dx = target.x - this.x;
    const dy = target.y - this.y;
    const distance = Math.hypot(dx, dy);
    let nx = target.x;
    let ny = target.y;
    if (distance <= max) this.path.shift();
    else {
      nx = this.x + Math.trunc((dx / distance) * max);
      ny = this.y + Math.trunc((dy / distance) * max);
    }
    const stopping = this.path.length === 0 && random() < 0.3;
    this.move(nx, ny, !stopping);
    if (stopping) this.pause = Math.floor(random() * 20);
  }

  private plan() {
    const walk = walks[this.mapId];
    if (!walk) return;
    const cx = walk.cellOf(this.x);
    const cy = walk.cellOf(this.y);
    if (this.x !== walk.centre(cx) || this.y !== walk.centre(cy)) {
      this.path = [{ x: walk.centre(cx), y: walk.centre(cy) }];
      return;
    }
    const options = walk.neighbours(cx, cy);
    const next = options[Math.floor(random() * options.length)];
    if (next) this.path = [{ x: walk.centre(next[0]), y: walk.centre(next[1]) }];
  }

  close() {
    this.closing = true;
    this.socket.close(1000);
  }
}

test(`4 studios × ${PER_STUDIO} + ${CORRIDOR_PER_FLOOR * 2} in the corridors walk, talk and emote for ${SECONDS} s`, async ({ baseURL }) => {
  const base = baseURL ?? "";
  const wsUrl = `${base.replace(/^http/u, "ws")}/ws`;

  // Two allocated studios on floor 2 (fresh server: slots 1 and 2), approved by the bootstrap admin.
  const admin = session(base);
  await admin.login(LOAD_ADMIN_EMAIL);
  await admin.ok("PUT", "/api/me/nickname", { name: "부하관리" });
  await admin.ok("PUT", "/api/me/avatar", avatarManifest.default);
  const allocated: { studioId: string; floor: number; slot: number }[] = [];
  for (const i of [0, 1]) {
    const owner = session(base);
    await owner.login(`load-owner-${i}-${Date.now().toString(36)}@load.loft.test`);
    await owner.ok("PUT", "/api/me/nickname", { name: `주인${i}` });
    await owner.ok("PUT", "/api/me/avatar", avatarManifest.default);
    const { id } = await owner.ok<{ id: string }>("POST", "/api/studio-applications", { name: `부하 작업실 ${i + 1}`, intro: "" });
    allocated.push(await admin.ok("POST", `/api/admin/studio-applications/${id}/approve`));
  }
  expect(allocated.map((a) => a.floor), "a fresh server allocates floor 2").toEqual([2, 2]);

  type Plan = { studio: string | null; floor: "1" | "2"; slot?: number };
  const plans: Plan[] = [
    ...Array.from({ length: PER_STUDIO }, (): Plan => ({ studio: "public-1", floor: "1" })),
    ...Array.from({ length: PER_STUDIO }, (): Plan => ({ studio: "public-2", floor: "1" })),
    ...allocated.flatMap((a) => Array.from({ length: PER_STUDIO }, (): Plan => ({ studio: a.studioId, floor: "2", slot: a.slot }))),
    ...Array.from({ length: CORRIDOR_PER_FLOOR }, (): Plan => ({ studio: null, floor: "1" })),
    ...Array.from({ length: CORRIDOR_PER_FLOOR }, (): Plan => ({ studio: null, floor: "2" })),
  ];
  const jars: CookieJar[] = [];
  for (let i = 0; i < plans.length; i += 10) {
    jars.push(...(await Promise.all(plans.slice(i, i + 10).map((_, k) => signUp(base, "studio-load", i + k, `봇${i + k}`)))));
  }
  const bots = jars.map((jar, i) => new Bot(wsUrl, jar, `bot${i}`));
  await expect.poll(() => counters.joined, { timeout: 30_000 }).toBe(plans.length);

  // Everyone to their place: floor-1 rooms through the public doors next to the spawn; floor 2 by the elevator
  // (the cell under it, (2, 3)), then along the corridor to the studio's door cell.
  await Promise.all(
    bots.map(async (bot, i) => {
      const plan = plans[i] as Plan;
      if (plan.floor === "1") {
        if (plan.studio) {
          await bot.walkFromHere([{ x: 112, y: 144 }]);
          await bot.enter(plan.studio);
        }
      } else {
        await bot.walkFromHere([{ x: 80, y: 144 }, { x: 80, y: 112 }]);
        await bot.ride("2");
        if (plan.studio) {
          const doorX = (DOOR_CELL_X[plan.slot ?? 1] ?? 4) * 32 + 16;
          await bot.walkFromHere([{ x: doorX, y: 144 }, { x: doorX, y: 112 }]);
          await bot.enter(plan.studio);
        }
      }
      counters.inPlace++;
    }),
  );
  // Each room holds exactly its eight; each corridor its five.
  for (const [i, bot] of bots.entries()) {
    const plan = plans[i] as Plan;
    await expect.poll(() => bot.members.size, { message: `${bot.label} in ${bot.scope}` }).toBe(plan.studio ? PER_STUDIO : CORRIDOR_PER_FLOOR);
    expect(bot.scope).toBe(plan.studio ? `s:${plan.studio}` : `f:${plan.floor}`);
  }
  const setup = { corrections: counters.corrections, seqGaps: counters.seqGaps, outOfScope: counters.outOfScope, errors: { ...counters.errors } };
  latencies.length = 0;

  const beforeWalk = (await tickMetric(base)).totals;
  const loop = monitorEventLoopDelay({ resolution: 5 });
  loop.enable();
  for (const bot of bots) bot.walking = true;
  const driver = setInterval(() => {
    for (const bot of bots) bot.step();
  }, TICK_MS);
  const purge = setInterval(() => {
    const old = performance.now() - 5000;
    for (const [key, sent] of sentAt) if (sent.at < old) sentAt.delete(key);
  }, 1000);
  await new Promise((resolve) => setTimeout(resolve, SECONDS * 1000));
  clearInterval(driver);
  clearInterval(purge);
  loop.disable();
  for (const bot of bots) bot.close();

  const sorted = latencies.sort((a, b) => a - b);
  const report = {
    studios: 4,
    perStudio: PER_STUDIO,
    corridor: CORRIDOR_PER_FLOOR * 2,
    seconds: SECONDS,
    setup,
    ...counters,
    latencyMs: {
      samples: sorted.length,
      p50: round(percentile(sorted, 0.5)),
      p95: round(percentile(sorted, 0.95)),
      p99: round(percentile(sorted, 0.99)),
      max: round(sorted.at(-1) ?? 0),
    },
    harnessEventLoopDelayMs: { p50: round(loop.percentile(50) / 1e6), p99: round(loop.percentile(99) / 1e6), max: round(loop.max / 1e6) },
    serverTick: await tickMetric(base, beforeWalk),
  };
  console.log(JSON.stringify(report, null, 2));
  if (process.env.LOFT_LOAD_REPORT) writeFileSync(process.env.LOFT_LOAD_REPORT, `${JSON.stringify(report, null, 2)}\n`);

  // Plan S8 bounds: no corrections, gaps, errors or out-of-scope frames; the tick p99 is reported (tripwire < 20 ms).
  expect(report.unexpectedCloses, "unexpected socket closes").toBe(0);
  expect(report.outOfScope, `out-of-scope frames ${JSON.stringify(report.outOfScopeSamples)}`).toBe(0);
  expect(report.seqGaps, "seq gaps").toBe(0);
  expect(report.corrections, "position corrections").toBe(0);
  expect(report.errors, "server errors").toEqual({});
  expect(report.chatsReceived).toBeGreaterThan(0);
  expect(report.latencyMs.p95, "PositionsBatch p95 latency").toBeLessThan(250);
  expect(report.serverTick.windowP99Ms, "server tick p99 (last ~2 min)").toBeLessThan(20);
});
