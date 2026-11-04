import { readFileSync, writeFileSync } from "node:fs";
import { monitorEventLoopDelay } from "node:perf_hooks";

import {
  ClientMessageSchema,
  create,
  EmoteKind,
  Facing,
  fromBinary,
  type ServerMessage,
  ServerMessageSchema,
  toBinary,
} from "@loft/protocol";
import { expect, test } from "@playwright/test";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };

import { LOAD_ORIGIN } from "./origin";

// Load smoke (W9): N fake authenticated clients (dev login) join the world, walk randomly inside the walk model
// at 20 Hz and send the odd speech bubble and emote. Measures the end-to-end PositionsBatch latency (a Move sent by
// one client → that position delivered to every client on the floor, same process clock), corrections, errors,
// seq gaps, the harness's own event-loop delay, and the server's tick time from /actuator/metrics
// (`loft.world.command{command=Tick}`). How to run and the last numbers: docs/load-smoke.md.

const CLIENTS = Number(process.env.LOFT_LOAD_CLIENTS ?? 50);
const SECONDS = Number(process.env.LOFT_LOAD_SECONDS ?? 60);
/** Walking speed: under the server's 4 tiles/s (128 px/s) + 20 % budget, like a real client. */
const SPEED_PX_PER_S = 112;
const TICK_MS = 50;
/** Per client per second: chance of a bubble / an emote. */
const CHAT_CHANCE = 0.1;
const EMOTE_CHANCE = 0.15;
/**
 * At most one bubble and one emote per client per second, like the web client's soft limiters but with a margin
 * under the server's 2/s and 3/s (the server counts arrival times, which jitter).
 */
const TALK_GAP_MS = 1000;

type Walk = { tile: number; width: number; height: number; blockedCells: [number, number][] };
const walk = JSON.parse(readFileSync(new URL("../../../../maps/conformance/hall-1f.walk.json", import.meta.url), "utf8")) as Walk;
const blocked = new Set(walk.blockedCells.map(([cx, cy]) => `${cx},${cy}`));
const free = (cx: number, cy: number) => cx >= 0 && cy >= 0 && cx < walk.width && cy < walk.height && !blocked.has(`${cx},${cy}`);
const centre = (c: number) => c * walk.tile + walk.tile / 2;
const cellOf = (p: number) => Math.floor(p / walk.tile);

const random = (() => {
  // Seeded (mulberry32): the same walk every run, so two runs are comparable.
  let seed = Number(process.env.LOFT_LOAD_SEED ?? 20261104) >>> 0;
  return () => {
    seed = (seed + 0x6d2b79f5) >>> 0;
    let t = seed;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
})();

/**
 * When each (user, position) Move went out, for the latency of its delivery in a PositionsBatch (a batch carries no
 * input seq, so the position is the key). A position the same user sends again before its entry is purged (5 s) is
 * ambiguous — a late delivery of the first visit would be timed against the second — and is not measured.
 */
const sentAt = new Map<string, { at: number; ambiguous: boolean }>();
const latencies: number[] = [];
const counters = {
  joined: 0,
  movesSent: 0,
  batchesReceived: 0,
  positionsReceived: 0,
  chatsSent: 0,
  chatsReceived: 0,
  emotesSent: 0,
  emotesReceived: 0,
  corrections: 0,
  /** Deliveries not timed because their position was sent twice within the purge window. */
  ambiguousSkipped: 0,
  seqGaps: 0,
  unexpectedCloses: 0,
  errors: {} as Record<string, number>,
};

/** Init shape of a ClientMessage body (plain objects, as `create` accepts them). */
type ClientBodyInit = NonNullable<NonNullable<Parameters<typeof create<typeof ClientMessageSchema>>[1]>["body"]>;

class CookieJar {
  private readonly cookies = new Map<string, string>();
  take(response: Response) {
    for (const header of response.headers.getSetCookie()) {
      const [pair] = header.split(";");
      const at = pair?.indexOf("=") ?? -1;
      if (pair && at > 0) this.cookies.set(pair.slice(0, at), pair.slice(at + 1));
    }
  }
  get(name: string) {
    return this.cookies.get(name) ?? "";
  }
  header() {
    return [...this.cookies].map(([k, v]) => `${k}=${v}`).join("; ");
  }
}

async function signUp(baseURL: string, index: number): Promise<CookieJar> {
  const jar = new CookieJar();
  const call = async (method: string, path: string, body?: unknown) => {
    const response = await fetch(`${baseURL}${path}`, {
      method,
      headers: {
        cookie: jar.header(),
        "x-xsrf-token": jar.get("XSRF-TOKEN"),
        ...(body === undefined ? {} : { "content-type": "application/json" }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      redirect: "manual",
    });
    jar.take(response);
    return response;
  };
  await call("GET", "/api/me");
  const email = `load-${index}-${Date.now().toString(36)}@load.loft.test`;
  expect((await call("POST", "/api/dev/login", { email })).status, "dev login").toBe(204);
  await call("GET", "/api/me"); // the session rotated: a fresh XSRF token
  expect((await call("PUT", "/api/me/nickname", { name: `봇${index}` })).ok, "nickname").toBe(true);
  expect((await call("PUT", "/api/me/avatar", avatarManifest.default)).ok, "avatar").toBe(true);
  return jar;
}

class Bot {
  userId = "";
  x = 0;
  y = 0;
  private path: { x: number; y: number }[] = [];
  private pause = 0;
  private inputSeq = 0;
  private seq = -1n;
  private moving = false;
  private lastChat = -Infinity;
  private lastEmote = -Infinity;
  joined = false;
  closing = false;
  private readonly socket: WebSocket;

  constructor(wsUrl: string, jar: CookieJar) {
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

  private receive(message: ServerMessage) {
    const now = performance.now();
    if (message.seq > 0n) {
      if (this.seq >= 0n && message.seq !== this.seq + 1n) counters.seqGaps++;
      this.seq = message.seq;
    }
    switch (message.body.case) {
      case "snapshot": {
        const snapshot = message.body.value;
        this.seq = snapshot.seq;
        this.userId = snapshot.selfUserId;
        const self = snapshot.presences.find((p) => p.userId === this.userId);
        if (self && !this.joined) {
          this.x = self.x;
          this.y = self.y;
          this.joined = true;
          counters.joined++;
        }
        break;
      }
      case "positionsBatch":
        counters.batchesReceived++;
        for (const p of message.body.value.positions) {
          counters.positionsReceived++;
          const sent = sentAt.get(`${p.userId}@${p.x},${p.y}`);
          if (sent?.ambiguous) counters.ambiguousSkipped++;
          else if (sent !== undefined) latencies.push(now - sent.at);
        }
        break;
      case "positionCorrection": {
        const c = message.body.value;
        counters.corrections++;
        this.x = c.x;
        this.y = c.y;
        this.path = [];
        break;
      }
      case "chatBubble":
        counters.chatsReceived++;
        break;
      case "emote":
        counters.emotesReceived++;
        break;
      case "error": {
        const code = message.body.value.code;
        counters.errors[code] = (counters.errors[code] ?? 0) + 1;
        break;
      }
      default:
        break;
    }
  }

  /** One 20 Hz step: walk the path (centre to centre of free 4-neighbour cells), now and then talk. */
  step() {
    if (!this.joined) return;
    const now = performance.now();
    if (random() < CHAT_CHANCE * (TICK_MS / 1000) && now - this.lastChat >= TALK_GAP_MS) {
      this.lastChat = now;
      this.send({ case: "sendChat", value: { text: `안녕 ${Math.floor(random() * 1000)}` } });
      counters.chatsSent++;
    }
    if (random() < EMOTE_CHANCE * (TICK_MS / 1000) && now - this.lastEmote >= TALK_GAP_MS) {
      this.lastEmote = now;
      this.send({ case: "sendEmote", value: { kind: 1 + Math.floor(random() * 6) as EmoteKind } });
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
    const facing = Math.abs(dx) > Math.abs(dy) ? (dx > 0 ? Facing.RIGHT : Facing.LEFT) : dy > 0 ? Facing.DOWN : Facing.UP;
    if (distance <= max) {
      this.x = target.x;
      this.y = target.y;
      this.path.shift();
    } else {
      // Integer pixels, never further than `max` (floor towards the start).
      this.x += Math.trunc((dx / distance) * max);
      this.y += Math.trunc((dy / distance) * max);
    }
    const stopping = this.path.length === 0 && random() < 0.3;
    this.moving = !stopping;
    const key = `${this.userId}@${this.x},${this.y}`;
    sentAt.set(key, { at: performance.now(), ambiguous: sentAt.has(key) });
    this.send({ case: "move", value: { x: this.x, y: this.y, facing, moving: this.moving, inputSeq: ++this.inputSeq } });
    counters.movesSent++;
    if (stopping) this.pause = Math.floor(random() * 20);
  }

  /** First to the centre of the own cell, then one free 4-neighbour at a time (walk model R22: no blocked steps). */
  private plan() {
    const cx = cellOf(this.x);
    const cy = cellOf(this.y);
    if (this.x !== centre(cx) || this.y !== centre(cy)) {
      this.path = [{ x: centre(cx), y: centre(cy) }];
      return;
    }
    const options = [
      [cx + 1, cy],
      [cx - 1, cy],
      [cx, cy + 1],
      [cx, cy - 1],
    ].filter(([nx, ny]) => free(nx ?? -1, ny ?? -1));
    const next = options[Math.floor(random() * options.length)];
    if (next) this.path = [{ x: centre(next[0] ?? cx), y: centre(next[1] ?? cy) }];
  }

  close() {
    this.closing = true;
    this.socket.close(1000);
  }
}

const percentile = (sorted: number[], p: number) => sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * p))] ?? 0;
const round = (n: number) => Math.round(n * 100) / 100;

type Metric = { measurements: { statistic: string; value: number }[] };
type TickTotals = { count: number; totalSeconds: number };

/**
 * The server's `loft.world.command{command=Tick}` timer. COUNT and TOTAL_TIME are cumulative, so the walk-only mean
 * is the difference against `before` (read once the clients have joined). MAX and the percentiles are Micrometer's
 * decaying window (about the last 2 minutes), not the whole run. The time is the actor handling one Tick (batching
 * every floor and enqueueing the sends); the wait in the mailbox behind Moves is not in it — only the end-to-end
 * PositionsBatch latency shows that.
 */
async function tickMetric(baseURL: string, before?: TickTotals) {
  const read = async (path: string) => {
    const response = await fetch(`${baseURL}${path}`);
    return response.ok ? ((await response.json()) as Metric) : null;
  };
  const stat = (metric: Metric | null, statistic: string) => metric?.measurements.find((m) => m.statistic === statistic)?.value ?? NaN;
  const tick = await read("/actuator/metrics/loft.world.command?tag=command:Tick");
  const phi = async (q: string) =>
    stat(await read(`/actuator/metrics/loft.world.command.percentile?tag=command:Tick&tag=phi:${q}`), "VALUE") * 1000;
  const totals: TickTotals = { count: stat(tick, "COUNT"), totalSeconds: stat(tick, "TOTAL_TIME") };
  const walkTicks = totals.count - (before?.count ?? 0);
  return {
    totals,
    walkTicks,
    walkMeanMs: round(((totals.totalSeconds - (before?.totalSeconds ?? 0)) / walkTicks) * 1000),
    windowMaxMs: round(stat(tick, "MAX") * 1000),
    windowP50Ms: round(await phi("0.5")),
    windowP95Ms: round(await phi("0.95")),
    windowP99Ms: round(await phi("0.99")),
  };
}

test(`${CLIENTS} clients walk, talk and emote for ${SECONDS} s`, async ({ baseURL }) => {
  const base = baseURL ?? "";
  const jars: CookieJar[] = [];
  for (let i = 0; i < CLIENTS; i += 10) {
    jars.push(...(await Promise.all(Array.from({ length: Math.min(10, CLIENTS - i) }, (_, k) => signUp(base, i + k)))));
  }
  const bots = jars.map((jar) => new Bot(`${base.replace(/^http/u, "ws")}/ws`, jar));
  await expect.poll(() => counters.joined, { timeout: 30_000 }).toBe(CLIENTS);

  const beforeWalk = (await tickMetric(base)).totals;
  const loop = monitorEventLoopDelay({ resolution: 5 });
  loop.enable();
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
    clients: CLIENTS,
    seconds: SECONDS,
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

  // Smoke bounds, generous on purpose: this is a regression tripwire on one machine, not a benchmark.
  expect(report.unexpectedCloses, "unexpected socket closes").toBe(0);
  expect(report.seqGaps, "floor seq gaps").toBe(0);
  expect(report.corrections, "position corrections").toBe(0);
  expect(report.errors, "server errors").toEqual({});
  expect(report.latencyMs.samples).toBeGreaterThan(0);
  expect(report.latencyMs.p95, "PositionsBatch p95 latency").toBeLessThan(250);
  expect(report.serverTick.windowP99Ms, "server tick p99 (last ~2 min)").toBeLessThan(20);
});
