import { readFileSync } from "node:fs";

import { expect } from "@playwright/test";

import { createRefreshCoordinator } from "../../src/shared/api/http/refresh-coordinator";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };

// Shared pieces of the load smokes (world-load, studio-load): HTTP sign-up with a cookie jar, the seeded random,
// the conformance walk models, the server's tick metric. docs/load-smoke.md.

export class CookieJar {
  private readonly cookies = new Map<string, string>();
  take(response: Response) {
    for (const header of response.headers.getSetCookie()) {
      const [pair] = header.split(";");
      const at = pair?.indexOf("=") ?? -1;
      if (pair && at > 0) {
        const name = pair.slice(0, at);
        const maxAge = /;\s*max-age=(-?\d+)/i.exec(header)?.[1];
        const expires = /;\s*expires=([^;]+)/i.exec(header)?.[1];
        if ((maxAge !== undefined && Number(maxAge) <= 0) ||
            (maxAge === undefined && expires !== undefined && Date.parse(expires) <= Date.now())) this.cookies.delete(name);
        else this.cookies.set(name, pair.slice(at + 1));
      }
    }
  }
  get(name: string) {
    return this.cookies.get(name) ?? "";
  }
  header() {
    return [...this.cookies].map(([k, v]) => `${k}=${v}`).join("; ");
  }
}

/** An HTTP session on the server under test: `call` keeps the cookies and sends the XSRF header. */
export function session(baseURL: string) {
  const jar = new CookieJar();
  const rawCall = async (method: string, path: string, body?: unknown, signal?: AbortSignal) => {
    const response = await fetch(`${baseURL}${path}`, {
      method,
      headers: {
        cookie: jar.header(),
        origin: new URL(baseURL).origin,
        "x-xsrf-token": jar.get("XSRF-TOKEN"),
        ...(body === undefined ? {} : { "content-type": "application/json" }),
      },
      body: body === undefined ? undefined : JSON.stringify(body),
      redirect: "manual",
      signal,
    });
    jar.take(response);
    return response;
  };
  const coordinator = createRefreshCoordinator({
    refresh: signal => rawCall("POST", "/api/auth/refresh", undefined, signal),
    now: Date.now, random: Math.random, onLogout: () => {},
  });
  const call = async (method: string, path: string, body?: unknown) => {
    const send = (signal?: AbortSignal) => rawCall(method, path, body, signal);
    return coordinator.recover({ path, body: body === undefined ? undefined : JSON.stringify(body), contentType: "application/json", send }, await send());
  };
  /** `call` that must answer 2xx; the JSON body (null for 204). */
  const ok = async <T = unknown>(method: string, path: string, body?: unknown): Promise<T> => {
    const response = await call(method, path, body);
    const text = await response.text();
    expect(response.ok, `${method} ${path} → ${response.status} ${text}`).toBe(true);
    return (text === "" ? null : JSON.parse(text)) as T;
  };
  const login = async (email: string) => {
    await call("GET", "/api/me");
    expect((await call("POST", "/api/dev/login", { email })).status, "dev login").toBe(204);
    await call("GET", "/api/me"); // the session rotated: a fresh XSRF token
  };
  return { jar, call, ok, login };
}

/** A new account past onboarding (nickname `name`, default avatar). */
export async function signUp(baseURL: string, label: string, index: number, name: string): Promise<CookieJar> {
  const s = session(baseURL);
  await s.login(`${label}-${index}-${Date.now().toString(36)}@load.loft.test`);
  await s.ok("PUT", "/api/me/nickname", { name });
  await s.ok("PUT", "/api/me/avatar", avatarManifest.default);
  return s.jar;
}

/** Seeded (mulberry32): the same walk every run, so two runs are comparable. */
export function seededRandom(seed = Number(process.env.LOFT_LOAD_SEED ?? 20261104)) {
  let state = seed >>> 0;
  return () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

type WalkFile = {
  tile: number;
  width: number;
  height: number;
  blockedCells: [number, number][];
  blockedSteps: [[number, number], [number, number]][];
};

/** A map's conformance walk model (maps/conformance/<map>.walk.json): which cells and 4-neighbour steps are free. */
export type WalkModel = {
  tile: number;
  free(cx: number, cy: number): boolean;
  /** Free 4-neighbours of a cell that a step can reach (blocked steps left out). */
  neighbours(cx: number, cy: number): [number, number][];
  centre(c: number): number;
  cellOf(p: number): number;
};

/** `extraBlocked` = rectangles (cells) the server also refuses, e.g. a studio's booth (closed until M6). */
export function loadWalk(map: string, extraBlocked: { x: number; y: number; width: number; height: number }[] = []): WalkModel {
  const walk = JSON.parse(readFileSync(new URL(`../../../../maps/conformance/${map}.walk.json`, import.meta.url), "utf8")) as WalkFile;
  const blocked = new Set(walk.blockedCells.map(([cx, cy]) => `${cx},${cy}`));
  for (const r of extraBlocked) {
    for (let cy = r.y; cy < r.y + r.height; cy++) for (let cx = r.x; cx < r.x + r.width; cx++) blocked.add(`${cx},${cy}`);
  }
  const steps = new Set(walk.blockedSteps.flatMap(([[ax, ay], [bx, by]]) => [`${ax},${ay}>${bx},${by}`, `${bx},${by}>${ax},${ay}`]));
  const free = (cx: number, cy: number) => cx >= 0 && cy >= 0 && cx < walk.width && cy < walk.height && !blocked.has(`${cx},${cy}`);
  return {
    tile: walk.tile,
    free,
    neighbours: (cx, cy) =>
      (
        [
          [cx + 1, cy],
          [cx - 1, cy],
          [cx, cy + 1],
          [cx, cy - 1],
        ] as [number, number][]
      ).filter(([nx, ny]) => free(nx, ny) && !steps.has(`${cx},${cy}>${nx},${ny}`)),
    centre: (c) => c * walk.tile + walk.tile / 2,
    cellOf: (p) => Math.floor(p / walk.tile),
  };
}

export const percentile = (sorted: number[], p: number) => sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * p))] ?? 0;
export const round = (n: number) => Math.round(n * 100) / 100;

type Metric = { measurements: { statistic: string; value: number }[] };
export type TickTotals = { count: number; totalSeconds: number };

/**
 * The server's `loft.world.command{command=Tick}` timer. COUNT and TOTAL_TIME are cumulative, so the walk-only mean
 * is the difference against `before` (read once the clients have joined). MAX and the percentiles are Micrometer's
 * decaying window (about the last 2 minutes), not the whole run. The time is the actor handling one Tick (batching
 * every floor and room and enqueueing the sends); the wait in the mailbox behind Moves is not in it — only the
 * end-to-end PositionsBatch latency shows that.
 */
export async function tickMetric(baseURL: string, before?: TickTotals) {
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
