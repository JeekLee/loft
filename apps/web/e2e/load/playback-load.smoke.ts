import { writeFileSync } from "node:fs";
import { monitorEventLoopDelay } from "node:perf_hooks";

import { ClientMessageSchema, create, Facing, fromBinary, type ServerMessage, ServerMessageSchema, type Snapshot, toBinary } from "@loft/protocol";
import { expect, test } from "@playwright/test";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { silentMp3 } from "../live/mp3";

import { type CookieJar, loadWalk, percentile, round, seededRandom, session, signUp, tickMetric, type WalkModel } from "./harness";
import { LOAD_ADMIN_EMAIL, LOAD_ORIGIN } from "./origin";

// Playback load smoke (M5 P10, docs/load-smoke.md): the M4 studio layout — public-1 and public-2 on floor 1, two
// allocated studios on floor 2, eight people each — plus ten people in the 1F hall, while every studio plays a queue
// of short uploaded songs (10–20 s) and the hall plays an admin playlist, for LOFT_LOAD_SECONDS (180). Each client
// checks every PlaybackState against where it is (out of scope = another channel, or a scope that is not its own),
// and the run measures how late each song change reaches the audience after the song's server end
// (`startedAtServerMs + durationMs`, the server and the clients share this machine's clock), whether everyone in a
// channel got the same (version, start), errors, unexpected closes and the world tick. Run:
// `corepack pnpm load:smoke:playback`.

const SECONDS = Number(process.env.LOFT_LOAD_SECONDS ?? 180);
const PER_STUDIO = 8;
const HALL = 10;
const SONGS_PER_PERSON = 2;
const HALL_SONGS = 5;
const TICK_MS = 50;
const SPEED_PX_PER_S = 112;
const PING_MS = 5000;

const random = seededRandom();
/** A song length of 10–20 s (whole seconds, seeded). */
const songSeconds = () => 10 + Math.floor(random() * 11);

const walks: Record<string, WalkModel> = { "hall-1f": loadWalk("hall-1f"), "floor-template": loadWalk("floor-template") };
/** Where a floor-2 door is opened from: the door's own cell (floor-template.walk.json doorCells). */
const DOOR_CELL_X: Record<number, number> = { 1: 4, 2: 7, 3: 10, 4: 13 };

type Song = { itemId: string; startedAt: number; durationMs: number };
type Receipt = { version: bigint; startedAt: number; itemId: string; at: number };

const counters = {
  joined: 0,
  statesReceived: 0,
  emptyStates: 0,
  outOfScope: 0,
  /**
   * States that crossed a move during setup (joining, entering a room): the server publishes to the audience copy, so
   * a push can reach a socket just before or after its Snapshot/StudioEntered (P6). A real client drops them as out of
   * scope and gets its channel's state right after the baseline; reported, not a failure. Nobody moves while measuring.
   */
  setupOutOfScope: 0,
  unexpectedCloses: 0,
  errors: {} as Record<string, number>,
  outOfScopeSamples: [] as string[],
};
/** True once everyone is in place (the measured phase): out-of-scope states count from then on. */
let measuring = false;
/** Song lengths by item id, as the states carry them. */
const durations = new Map<string, number>();
const durationOf = (itemId: string) => durations.get(itemId) ?? Number.NaN;
/** Per channel: every PlaybackState receipt of every member (for agreement) and the songs in the order they started. */
const receipts = new Map<string, Receipt[][]>();

type ClientBodyInit = NonNullable<NonNullable<Parameters<typeof create<typeof ClientMessageSchema>>[1]>["body"]>;
type Point = { x: number; y: number };

class Bot {
  userId = "";
  x = 0;
  y = 0;
  mapId = "";
  /** The channel this bot is in now (`studio:<id>`, `hall`, or "" on floor 2+), from its last snapshot. */
  channel = "";
  /** `f:<floorId>` or `s:<studioId>`. */
  scope = "";
  readonly mine: Receipt[] = [];
  private inputSeq = 0;
  private closing = false;
  private readonly waiters: { match: (m: ServerMessage) => boolean; resolve: (m: ServerMessage) => void }[] = [];
  private readonly socket: WebSocket;
  private pinger: ReturnType<typeof setInterval> | null = null;

  constructor(
    wsUrl: string,
    jar: CookieJar,
    readonly label: string,
  ) {
    this.socket = new WebSocket(wsUrl, { headers: { cookie: jar.header(), origin: LOAD_ORIGIN } } as never);
    this.socket.binaryType = "arraybuffer";
    this.socket.onopen = () => {
      this.send({ case: "joinWorld", value: {} });
      // Like the web client: a Ping every 5 s (clock samples, liveness).
      this.pinger = setInterval(() => this.send({ case: "ping", value: { clientSentAtMs: BigInt(Date.now()) } }), PING_MS);
    };
    this.socket.onmessage = (event) => this.receive(fromBinary(ServerMessageSchema, new Uint8Array(event.data as ArrayBuffer)));
    this.socket.onclose = (event) => {
      if (this.pinger !== null) clearInterval(this.pinger);
      if (!this.closing) {
        counters.unexpectedCloses++;
        counters.errors[`close-${event.code}`] = (counters.errors[`close-${event.code}`] ?? 0) + 1;
      }
    };
  }

  private send(body: ClientBodyInit) {
    if (this.socket.readyState === WebSocket.OPEN) this.socket.send(toBinary(ClientMessageSchema, create(ClientMessageSchema, { body })));
  }

  next(match: (m: ServerMessage) => boolean): Promise<ServerMessage> {
    return new Promise((resolve) => this.waiters.push({ match, resolve }));
  }

  private adopt(snapshot: Snapshot | undefined, scope: string) {
    if (!snapshot) return;
    this.scope = scope;
    this.userId = snapshot.selfUserId;
    this.mapId = snapshot.floor?.mapId ?? this.mapId;
    this.channel = scope.startsWith("s:") ? `studio:${scope.slice(2)}` : scope === "f:1" ? "hall" : "";
    const self = snapshot.presences.find((p) => p.userId === this.userId);
    if (self) {
      this.x = self.x;
      this.y = self.y;
    }
  }

  private outOfScope(what: string) {
    if (!measuring) {
      counters.setupOutOfScope++;
      return;
    }
    counters.outOfScope++;
    if (counters.outOfScopeSamples.length < 10) counters.outOfScopeSamples.push(`${this.label} in ${this.scope}: ${what}`);
  }

  private receive(message: ServerMessage) {
    const at = Date.now();
    const body = message.body;
    switch (body.case) {
      case "snapshot":
        if (this.userId === "") counters.joined++;
        this.adopt(body.value, `f:${message.scope?.floorId ?? body.value.floor?.floorId ?? ""}`);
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
      case "playbackState": {
        counters.statesReceived++;
        const state = body.value;
        if (state.channelId === "") {
          counters.emptyStates++;
          break;
        }
        // The message's scope and its channel must both be where this bot is.
        const scope = message.scope?.studioId ? `s:${message.scope.studioId}` : `f:${message.scope?.floorId ?? ""}`;
        if (state.channelId !== this.channel || scope !== this.scope) {
          this.outOfScope(`PlaybackState ${state.channelId} scoped ${scope}`);
          break;
        }
        const np = state.nowPlaying;
        if (np?.item) durations.set(np.item.itemId, np.item.durationMs);
        this.mine.push({
          version: state.version,
          startedAt: Number(np?.startedAtServerMs ?? 0n),
          itemId: np?.item?.itemId ?? "",
          at,
        });
        break;
      }
      case "error":
        counters.errors[body.value.code] = (counters.errors[body.value.code] ?? 0) + 1;
        break;
      default:
        break;
    }
    for (const waiter of [...this.waiters]) {
      if (waiter.match(message)) {
        this.waiters.splice(this.waiters.indexOf(waiter), 1);
        waiter.resolve(message);
      }
    }
  }

  /** Straight, axis-aligned legs through free cells at walking speed (from the bot's own cell centre). */
  async walk(points: Point[]) {
    const model = walks[this.mapId] as WalkModel;
    const legs = [{ x: model.centre(model.cellOf(this.x)), y: model.centre(model.cellOf(this.y)) }, ...points];
    const max = Math.trunc((SPEED_PX_PER_S * TICK_MS) / 1000);
    for (const [i, target] of legs.entries()) {
      while (this.x !== target.x || this.y !== target.y) {
        const nx = this.x + Math.sign(target.x - this.x) * Math.min(max, Math.abs(target.x - this.x));
        const ny = this.y + Math.sign(target.y - this.y) * Math.min(max, Math.abs(target.y - this.y));
        const facing = nx !== this.x ? (nx > this.x ? Facing.RIGHT : Facing.LEFT) : ny > this.y ? Facing.DOWN : Facing.UP;
        this.x = nx;
        this.y = ny;
        const moving = !(i === legs.length - 1 && nx === target.x && ny === target.y);
        this.send({ case: "move", value: { x: nx, y: ny, facing, moving, inputSeq: ++this.inputSeq } });
        await new Promise((resolve) => setTimeout(resolve, TICK_MS));
      }
    }
  }

  async ride(floorId: string) {
    const reply = this.next((m) => m.body.case === "floorChanged" || m.body.case === "error");
    this.send({ case: "useElevator", value: { floorId } });
    const m = await reply;
    expect(m.body.case, `${this.label} rides to ${floorId}`).toBe("floorChanged");
    await new Promise((resolve) => setTimeout(resolve, 2 * TICK_MS));
  }

  async enter(studioId: string) {
    const reply = this.next((m) => m.body.case === "studioEntered" || m.body.case === "error");
    this.send({ case: "enterStudio", value: { studioId, password: "" } });
    const m = await reply;
    expect(m.body.case === "error" ? m.body.value.code : m.body.case, `${this.label} enters ${studioId}`).toBe("studioEntered");
  }

  /** RequestPlayback → the PlaybackState of the bot's own channel. */
  async request() {
    const reply = this.next((m) => m.body.case === "playbackState");
    this.send({ case: "requestPlayback", value: {} });
    const m = await reply;
    return m.body.case === "playbackState" ? m.body.value.channelId : "?";
  }

  close() {
    this.closing = true;
    if (this.pinger !== null) clearInterval(this.pinger);
    this.socket.close(1000);
  }
}

/** `POST /api/uploads` with a generated silent mp3 of `seconds` s; the upload id. */
async function upload(base: string, jar: CookieJar, title: string, seconds: number): Promise<string> {
  const form = new FormData();
  form.append("file", new Blob([new Uint8Array(silentMp3(seconds))], { type: "audio/mpeg" }), `${title}.mp3`);
  form.append("title", title);
  const response = await fetch(`${base}/api/uploads`, {
    method: "POST",
    headers: { cookie: jar.header(), "x-xsrf-token": jar.get("XSRF-TOKEN") },
    body: form,
  });
  const text = await response.text();
  expect(response.status, `upload ${title}: ${text}`).toBe(201);
  return (JSON.parse(text) as { id: string }).id;
}

/** A JSON call with a jar (the harness `session` owns its own jar; the bots' jars come from `signUp`). */
async function callWith(base: string, jar: CookieJar, method: string, path: string, body: unknown) {
  const response = await fetch(`${base}${path}`, {
    method,
    headers: { cookie: jar.header(), "x-xsrf-token": jar.get("XSRF-TOKEN"), "content-type": "application/json" },
    body: JSON.stringify(body),
  });
  const text = await response.text();
  expect(response.ok, `${method} ${path} → ${response.status} ${text}`).toBe(true);
}

test(`4 studios × ${PER_STUDIO} + ${HALL} in the hall listen to queues of short songs for ${SECONDS} s`, async ({ baseURL }) => {
  // The config's timeout assumes the 60 s default of the other smokes.
  test.setTimeout((SECONDS + 240) * 1000);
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
    const { id } = await owner.ok<{ id: string }>("POST", "/api/studio-applications", { name: `재생 부하 ${i + 1}`, intro: "" });
    allocated.push(await admin.ok("POST", `/api/admin/studio-applications/${id}/approve`));
  }
  expect(allocated.map((a) => a.floor), "a fresh server allocates floor 2").toEqual([2, 2]);

  // The hall playlist: the admin's own uploads.
  for (let i = 0; i < HALL_SONGS; i++) {
    const uploadId = await upload(base, admin.jar, `홀 ${i + 1}`, songSeconds());
    await admin.ok("POST", "/api/admin/hall-playlist", { uploadId });
  }

  type Plan = { studio: string | null; floor: "1" | "2"; slot?: number };
  const plans: Plan[] = [
    ...Array.from({ length: PER_STUDIO }, (): Plan => ({ studio: "public-1", floor: "1" })),
    ...Array.from({ length: PER_STUDIO }, (): Plan => ({ studio: "public-2", floor: "1" })),
    ...allocated.flatMap((a) => Array.from({ length: PER_STUDIO }, (): Plan => ({ studio: a.studioId, floor: "2", slot: a.slot }))),
    ...Array.from({ length: HALL }, (): Plan => ({ studio: null, floor: "1" })),
  ];
  const jars: CookieJar[] = [];
  for (let i = 0; i < plans.length; i += 10) {
    jars.push(...(await Promise.all(plans.slice(i, i + 10).map((_, k) => signUp(base, "playback-load", i + k, `봇${i + k}`)))));
  }
  // Every studio member uploads two songs before joining (the queue is filled once everyone is inside).
  const uploads = await Promise.all(
    plans.map((plan, i) =>
      plan.studio === null
        ? Promise.resolve([] as string[])
        : Promise.all(Array.from({ length: SONGS_PER_PERSON }, (_, k) => upload(base, jars[i] as CookieJar, `곡 ${i}-${k}`, songSeconds()))),
    ),
  );
  const bots = jars.map((jar, i) => new Bot(wsUrl, jar, `bot${i}`));
  await expect.poll(() => counters.joined, { timeout: 30_000 }).toBe(plans.length);

  // Everyone to their place (as in the studio smoke).
  await Promise.all(
    bots.map(async (bot, i) => {
      const plan = plans[i] as Plan;
      if (plan.floor === "1") {
        if (plan.studio) {
          await bot.walk([{ x: 112, y: 144 }]);
          await bot.enter(plan.studio);
        }
      } else {
        await bot.walk([
          { x: 80, y: 144 },
          { x: 80, y: 112 },
        ]);
        await bot.ride("2");
        const doorX = (DOOR_CELL_X[plan.slot ?? 1] ?? 4) * 32 + 16;
        await bot.walk([
          { x: doorX, y: 144 },
          { x: doorX, y: 112 },
        ]);
        await bot.enter(plan.studio ?? "");
      }
    }),
  );
  for (const [i, bot] of bots.entries()) {
    const plan = plans[i] as Plan;
    expect(bot.channel, bot.label).toBe(plan.studio ? `studio:${plan.studio}` : "hall");
    expect(await bot.request(), `${bot.label} RequestPlayback`).toBe(bot.channel);
  }

  // A request() resolves on the first state that comes, which may be a push: let the RequestPlayback replies land
  // before measuring, or a late reply reads as a version only one member got.
  await new Promise((resolve) => setTimeout(resolve, 1000));
  const startedAt = Date.now();
  measuring = true;
  // Fill the queues: every member adds their two songs (one each round, so the queue interleaves the people).
  for (let round = 0; round < SONGS_PER_PERSON; round++) {
    await Promise.all(
      plans.map((plan, i) =>
        plan.studio === null
          ? Promise.resolve()
          : callWith(base, jars[i] as CookieJar, "POST", `/api/studios/${plan.studio}/queue`, { source: "UPLOAD", uploadId: uploads[i]?.[round] }),
      ),
    );
  }
  const beforeRun = (await tickMetric(base)).totals;
  const loop = monitorEventLoopDelay({ resolution: 5 });
  loop.enable();
  await new Promise((resolve) => setTimeout(resolve, SECONDS * 1000));
  /** States first seen in the last second may still be on their way to some members when the sockets close. */
  const settledBefore = Date.now() - 1000;
  loop.disable();
  const serverTick = await tickMetric(base, beforeRun);
  for (const bot of bots) bot.close();

  // Per channel: the states everyone got after the queues were filled, grouped by version.
  for (const bot of bots) {
    const list = receipts.get(bot.channel) ?? [];
    list.push(bot.mine.filter((r) => r.at >= startedAt));
    receipts.set(bot.channel, list);
  }
  const lateness: number[] = [];
  const leads: number[] = [];
  let advances = 0;
  let disagreements = 0;
  const disagreementSamples: string[] = [];
  const perChannel: Record<string, { members: number; songs: number }> = {};
  for (const [channel, lists] of receipts) {
    const byVersion = new Map<bigint, Receipt[]>();
    for (const r of lists.flat()) byVersion.set(r.version, [...(byVersion.get(r.version) ?? []), r]);
    const versions = [...byVersion.keys()].sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));
    // Everyone in the channel gets every version with the same song and start.
    for (const version of versions) {
      const got = byVersion.get(version) as Receipt[];
      if (Math.min(...got.map((r) => r.at)) >= settledBefore) continue;
      const distinct = new Set(got.map((r) => `${r.itemId}@${r.startedAt}`));
      if (distinct.size !== 1 || got.length !== lists.length) {
        disagreements++;
        if (disagreementSamples.length < 10) disagreementSamples.push(`${channel} v${version}: ${got.length}/${lists.length} got it, ${[...distinct].join(" | ")}`);
      }
    }
    // A song change: the first receipt of a state whose (item, start) differs from the one before.
    const songs: Song[] = [];
    let previous = null as { song: Song; key: string } | null;
    for (const version of versions) {
      const first = (byVersion.get(version) as Receipt[]).reduce((a, b) => (a.at <= b.at ? a : b));
      const key = `${first.itemId}@${first.startedAt}`;
      if (previous !== null && key !== previous.key && first.itemId !== "") {
        const prevEnd = previous.song.startedAt + previous.song.durationMs;
        // Only natural ends count (the queue only ends songs by their timer here).
        lateness.push(first.at - prevEnd);
        leads.push(first.startedAt - prevEnd);
        advances++;
      }
      if (first.itemId !== "" && key !== previous?.key) {
        const durationMs = durationOf(first.itemId);
        const song = { itemId: first.itemId, startedAt: first.startedAt, durationMs };
        songs.push(song);
        previous = { song, key };
      }
    }
    perChannel[channel] = { members: lists.length, songs: songs.length };
  }

  const sorted = [...lateness].sort((a, b) => a - b);
  const report = {
    studios: 4,
    perStudio: PER_STUDIO,
    hall: HALL,
    seconds: SECONDS,
    ...counters,
    perChannel,
    advances,
    disagreements,
    disagreementSamples,
    advanceLatenessMs: {
      samples: sorted.length,
      p50: round(percentile(sorted, 0.5)),
      p99: round(percentile(sorted, 0.99)),
      max: round(sorted.at(-1) ?? 0),
    },
    nextStartLeadMs: { min: round(Math.min(...leads)), max: round(Math.max(...leads)) },
    harnessEventLoopDelayMs: { p50: round(loop.percentile(50) / 1e6), p99: round(loop.percentile(99) / 1e6), max: round(loop.max / 1e6) },
    serverTick,
  };
  console.log(JSON.stringify(report, null, 2));
  if (process.env.LOFT_LOAD_REPORT) writeFileSync(process.env.LOFT_LOAD_REPORT, `${JSON.stringify(report, null, 2)}\n`);

  // Plan P10 bounds: no errors or out-of-scope states, everyone in a channel agrees, song changes reach the audience
  // within 50 ms (p99) of the server end, the next song starts 1.5 s after it; the tick p99 stays the S8 tripwire.
  expect(report.unexpectedCloses, "unexpected socket closes").toBe(0);
  expect(report.outOfScope, `out-of-scope PlaybackStates ${JSON.stringify(report.outOfScopeSamples)}`).toBe(0);
  expect(report.errors, "server errors").toEqual({});
  expect(report.emptyStates, "EMPTY states (everyone is in a channel)").toBe(0);
  expect(report.disagreements, "members of a channel got different states").toBe(0);
  expect(advances, "songs changed in every channel").toBeGreaterThanOrEqual(5 * Math.floor(SECONDS / 25));
  expect(report.advanceLatenessMs.p99, "song change lateness p99").toBeLessThan(50);
  expect(Math.min(...leads), "next song starts ≥ 1.5 s after the end").toBeGreaterThanOrEqual(1500 - 5);
  expect(report.serverTick.windowP99Ms, "server tick p99 (last ~2 min)").toBeLessThan(20);
});
