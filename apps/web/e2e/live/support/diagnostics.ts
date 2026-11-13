import { execFile } from "node:child_process";
import { mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { open, writeFile } from "node:fs/promises";
import { loadavg } from "node:os";
import { join } from "node:path";
import { promisify } from "node:util";

import { test as base, firefox, type Browser, type BrowserContext, type LaunchOptions, type Page } from "@playwright/test";
import type { ServerMessage } from "@loft/protocol";

import { SERVER_LOG, SOFTWARE_GL_ENV } from "./live-env";

const execFileAsync = promisify(execFile);

// Failure attribution for the live suite (M21 L). No retries and no extra waits: this only records.
//  - N1 (INV-report: Chromium aborts requests with net::ERR_NETWORK_CHANGED when any Docker container on the host
//    starts or stops): every page's ERR_NETWORK_CHANGED console lines and failed requests are counted, and a test
//    that saw any gets an "N1" annotation (also printed, so the run log can be grepped), passed or failed.
//  - Failure-time evidence (L1 perform, L4 playback.spec late comer): helpers register collectors with `onFailure`;
//    on a failed test they run once, Node-side ones (wire buffers, server state, host load) before page-side ones
//    (`page.evaluate` can itself hang on a stalled page, M18 DBG-report), each bounded, into one attachment
//    `live-failure-diagnostics.json`. The file is written after the Node phase and again after the (parallel) page
//    phase, so a teardown that runs out of time still leaves the Node-side evidence. Always included: the tail of
//    the server log (support/live-env.ts SERVER_LOG). Times are ms since the test started plus ISO wall clock, to
//    line up with the server log, journalctl and docker events.
// Specs import `test`/`expect` from here; `closeOpened` (playback-page.ts) collects before it closes the contexts.

const N1 = "ERR_NETWORK_CHANGED";
const COLLECT_MS = 10_000;

type Watched = { label: string; page: Page; n1Console: number; n1Requests: number };
type Collector = { label: string; side: "node" | "page"; collect: () => Promise<unknown> };

let pages: Watched[] = [];
let collectors: Collector[] = [];
let collected = false;
// Page/context/browser lifecycle of this test (a page that closes or crashes mid-test is evidence by itself).
let lifecycle: { at: number; iso: string; what: string }[] = [];
let testStart = Date.now();
const noteLifecycle = (what: string) => {
  const now = Date.now();
  lifecycle.push({ at: now - testStart, iso: new Date(now).toISOString(), what });
};
const SERVER_LOG_TAIL_BYTES = 256 * 1024;
const watchedContexts = new WeakSet<BrowserContext>();
const patchedBrowsers = new WeakSet<Browser>();

function entry(page: Page): Watched {
  let found = pages.find((p) => p.page === page);
  if (!found) pages.push((found = { label: `page${pages.length + 1}`, page, n1Console: 0, n1Requests: 0 }));
  return found;
}

/** The page's label in this test's diagnostics (`page1`, `page2`, … in creation order). */
export const pageLabel = (page: Page) => entry(page).label;

/** Counts N1 lines on every page of `context`. Contexts made by `browser.newContext` are watched automatically. */
export function watchContext(context: BrowserContext) {
  if (watchedContexts.has(context)) return;
  watchedContexts.add(context);
  // Labels kept as pages appear: when the context's close event fires, its pages are already gone.
  const labels: string[] = [];
  const watchPage = (page: Page) => {
    const label = entry(page).label;
    labels.push(label);
    page.on("crash", () => noteLifecycle(`${label} crashed`));
    page.on("close", () => noteLifecycle(`${label} closed`));
  };
  context.pages().forEach(watchPage);
  context.on("page", watchPage);
  context.on("close", () => noteLifecycle(`context of ${labels.join(",") || "(no pages)"} closed`));
  context.on("console", (message) => {
    const page = message.page();
    if (page && message.text().includes(N1)) entry(page).n1Console++;
  });
  context.on("requestfailed", (request) => {
    if (!request.failure()?.errorText.includes(N1)) return;
    try {
      entry(request.frame().page()).n1Requests++;
    } catch {
      // A service-worker request has no frame.
    }
  });
}

/** Watches every context this browser makes from now on (the `browser` fixture, or one a spec launches itself). */
export function watchBrowser(browser: Browser) {
  if (patchedBrowsers.has(browser)) return;
  patchedBrowsers.add(browser);
  browser.on("disconnected", () => noteLifecycle(`${browser.browserType().name()} browser disconnected`));
  const newContext = browser.newContext.bind(browser);
  browser.newContext = async (...args: Parameters<Browser["newContext"]>) => {
    const context = await newContext(...args);
    watchContext(context);
    return context;
  };
}

/**
 * Launch options for a Firefox a spec starts itself: software GL (support/live-env.ts SOFTWARE_GL_ENV) and the
 * process's real stderr. Playwright's `logger` never sees browser output (only `api` lines), so the executable is a
 * small wrapper that `exec`s Firefox (same pid, same Juggler pipes on fds 3/4) with stderr teed into the test's output
 * dir (the tee closes fds 3/4, so it never holds the Juggler pipes open after Firefox exits); its
 * tail goes into the failure diagnostics, e.g. why a Firefox process went away.
 */
export function firefoxLaunchOptions(): Pick<LaunchOptions, "executablePath" | "env" | "firefoxUserPrefs"> {
  const dir = base.info().outputPath(`firefox-${firefoxPidFiles.length + 1}`);
  mkdirSync(dir, { recursive: true });
  const log = join(dir, "stderr.log");
  const pidFile = join(dir, "pid");
  firefoxPidFiles.push(pidFile);
  const wrapper = join(dir, "firefox.sh");
  // `$$` is Firefox's pid after `exec`: the stall sampler reads its process tree from /proc.
  writeFileSync(wrapper, `#!/usr/bin/env bash\necho $$ > ${JSON.stringify(pidFile)}\nexec ${JSON.stringify(firefox.executablePath())} "$@" 2> >(exec 3>&- 4>&- tee -a ${JSON.stringify(log)} >&2)\n`, { mode: 0o755 });
  onFailure("firefox stderr", "node", async () => {
    try {
      return readFileSync(log, "utf8").split("\n").slice(-200);
    } catch (error) {
      return { error: String(error) };
    }
  });
  return {
    executablePath: wrapper,
    // Test-env CPU budget for llvmpipe (ruling T18): two GL threads instead of one per host core, and a 30 fps
    // refresh driver. Measured on the perform script-transform cases: Firefox CPU mean/p95 253/401 % → 144/220 %
    // (hardware GPU 96/183 %). The perform audio path (AudioWorklet, script transform, WebCodecs) does not run on
    // rAF, so what perform.spec asserts is unchanged.
    env: { ...process.env, ...SOFTWARE_GL_ENV, LP_NUM_THREADS: "2" } as Record<string, string>,
    firefoxUserPrefs: { "layout.frame_rate": 30 },
  };
}

// Firefox processes this test launched (pid files written by the wrapper), for stall samples.
let firefoxPidFiles: string[] = [];

/** Every thread of the process trees rooted at `roots`: name, state and CPU ms over `windowMs` (ptrace-free /proc). */
async function threadSample(roots: number[], windowMs = 500) {
  const children = new Map<number, number[]>();
  for (const name of readdirSync("/proc")) {
    if (!/^\d+$/u.test(name)) continue;
    try {
      const stat = readFileSync(`/proc/${name}/stat`, "utf8");
      const ppid = Number(stat.slice(stat.lastIndexOf(")") + 2).split(" ")[1]);
      children.set(ppid, [...(children.get(ppid) ?? []), Number(name)]);
    } catch { /* gone */ }
  }
  const pids: number[] = [];
  const walk = (pid: number) => { pids.push(pid); (children.get(pid) ?? []).forEach(walk); };
  roots.forEach(walk);
  const read = () => {
    const out = new Map<string, { comm: string; state: string; ticks: number }>();
    for (const pid of pids) {
      let tasks: string[] = [];
      try { tasks = readdirSync(`/proc/${pid}/task`); } catch { continue; }
      for (const tid of tasks) {
        try {
          const stat = readFileSync(`/proc/${pid}/task/${tid}/stat`, "utf8");
          const comm = stat.slice(stat.indexOf("(") + 1, stat.lastIndexOf(")"));
          const fields = stat.slice(stat.lastIndexOf(")") + 2).split(" ");
          out.set(`${pid}/${tid}`, { comm, state: fields[0]!, ticks: Number(fields[11]) + Number(fields[12]) });
        } catch { /* gone */ }
      }
    }
    return out;
  };
  const before = read();
  await new Promise((resolve) => setTimeout(resolve, windowMs));
  const after = read();
  const tick = 1000 / 100; // USER_HZ
  const threads = [...after.entries()].map(([id, t]) => ({ id, comm: t.comm, state: t.state, cpuMs: (t.ticks - (before.get(id)?.ticks ?? t.ticks)) * tick }));
  return {
    windowMs, processes: pids.length,
    busiest: threads.sort((a, b) => b.cpuMs - a.cpuMs).slice(0, 20),
    notSleeping: threads.filter((t) => t.state !== "S" && t.state !== "I").map((t) => `${t.id} ${t.comm} ${t.state}`).slice(0, 40),
  };
}

/**
 * F2 attribution (Firefox listener main-thread stall, M18 LAUNCH-2): a Node-side probe asks the page for
 * `performance.now()` once a second (one probe at a time). When a probe has been unanswered for 3 s, the stall is
 * recorded with a per-thread sample of this test's Firefox processes; its end is recorded when the page answers again.
 * Observes only; nothing waits on it.
 */
export function watchResponsiveness(page: Page, label: string) {
  const stalls: { startedAt: string; endedAt?: string; unansweredMs: number; sample?: unknown }[] = [];
  let pending: number | null = null, current: (typeof stalls)[number] | null = null, stopped = false;
  const timer = setInterval(() => {
    if (stopped || page.isClosed()) { clearInterval(timer); return; }
    const now = Date.now();
    if (pending !== null) {
      if (!current && now - pending >= 3_000) {
        current = { startedAt: new Date(pending).toISOString(), unansweredMs: now - pending };
        stalls.push(current);
        const roots = firefoxPidFiles.flatMap((file) => { try { return [Number(readFileSync(file, "utf8").trim())]; } catch { return []; } });
        const stall = current;
        void threadSample(roots).then((sample) => { stall.sample = sample; }, (error: unknown) => { stall.sample = { error: String(error) }; });
      }
      if (current) current.unansweredMs = now - pending;
      return;
    }
    pending = now;
    page.evaluate(() => performance.now()).then(() => {
      if (current) current.endedAt = new Date().toISOString();
      current = null; pending = null;
    }, () => { pending = null; });
  }, 1_000);
  timer.unref();
  onFailure(`${label} responsiveness`, "node", async () => ({ stalls }));
  return () => { stopped = true; clearInterval(timer); };
}

/** Kernel lines since the test started that can kill a browser: GPU driver OOM (NVRM), the OOM killer, crashes. */
async function hostKernelEvents() {
  const { stdout } = await execFileAsync("journalctl", ["-k", "--no-pager", "-o", "short-iso-precise", "--since", `@${Math.floor(testStart / 1000)}`], { timeout: 5_000, maxBuffer: 16 * 1024 * 1024 });
  const lines = stdout.split("\n").filter((line) => /NVRM|oom|Out of memory|Killed process|segfault|traps:|firefox|chrom/iu.test(line));
  return { matched: lines.length, last: lines.slice(-100) };
}

/** Runs `collect` if the current test fails (Node-side collectors first). Registered collectors last one test. */
export function onFailure(label: string, side: Collector["side"], collect: () => Promise<unknown>) {
  collectors.push({ label, side, collect });
}

const bounded = (work: Promise<unknown>) =>
  Promise.race([
    work.catch((error: unknown) => ({ error: String(error) })),
    new Promise((resolve) => setTimeout(() => resolve({ error: `no answer within ${COLLECT_MS} ms` }), COLLECT_MS).unref()),
  ]);

function hostLoad() {
  const read = (path: string) => {
    try {
      return readFileSync(path, "utf8").trim();
    } catch {
      return null;
    }
  };
  return { loadavg: loadavg(), cpuPressure: read("/proc/pressure/cpu"), ioPressure: read("/proc/pressure/io") };
}

const n1Summary = () =>
  pages
    .filter((p) => p.n1Console + p.n1Requests > 0)
    .map((p) => ({ page: p.label, url: p.page.url(), consoleLines: p.n1Console, failedRequests: p.n1Requests }));

/** The last lines of the server log (at most 256 KB), or why there are none. */
async function serverLogTail() {
  try {
    const file = await open(SERVER_LOG, "r");
    try {
      const { size } = await file.stat();
      const length = Math.min(size, SERVER_LOG_TAIL_BYTES);
      const { buffer } = await file.read(Buffer.alloc(length), 0, length, size - length);
      const lines = buffer.toString("utf8").split("\n");
      return { path: SERVER_LOG, size, lines: size > length ? lines.slice(1) : lines };
    } finally {
      await file.close();
    }
  } catch (error) {
    return { path: SERVER_LOG, error: String(error) };
  }
}

/**
 * Collects once per test, only when it failed. Safe to call from several hooks: a call that still sees the test
 * passing (e.g. cleanup in the test's own `finally`) keeps the collectors for the fixture's call after the test.
 */
export async function collectFailureDiagnostics() {
  const info = base.info();
  if (collected || info.status === info.expectedStatus) return;
  collected = true;
  const todo = collectors;
  collectors = [];
  const report: Record<string, unknown> = {
    status: info.status,
    testStartedAt: new Date(testStart).toISOString(),
    collectedAt: new Date().toISOString(),
    host: hostLoad(),
    n1: n1Summary(),
    lifecycle: [...lifecycle],
  };
  // On disk in the test's output directory (kept with its trace), not only in the reporter's memory.
  const path = info.outputPath("live-failure-diagnostics.json");
  const write = () => writeFile(path, JSON.stringify(report, (_key, value: unknown) => (typeof value === "bigint" ? value.toString() : value), 2));
  report["node: server log tail"] = await bounded(serverLogTail());
  report["node: host kernel events since test start"] = await bounded(hostKernelEvents());
  for (const collector of todo.filter((c) => c.side === "node")) {
    report[`node: ${collector.label}`] = await bounded(collector.collect());
  }
  await write();
  // Independent pages: at most one bound (10 s) for all of them, not one per page.
  const pageSide = todo.filter((c) => c.side === "page");
  const results = await Promise.all(pageSide.map((c) => bounded(c.collect())));
  pageSide.forEach((c, i) => (report[`page: ${c.label}`] = results[i]));
  report.pageCollectedAt = new Date().toISOString();
  await write();
  await info.attach("live-failure-diagnostics.json", { path, contentType: "application/json" });
}

/** The last `limit` decoded server messages: seq and case, plus the body of the state-carrying ones. */
export function wireSummary(frames: readonly ServerMessage[], limit = 300) {
  const kept = new Set(["performState", "stageMove", "playbackState", "voiceAudibleSet", "error", "studioEntered", "studioExited"]);
  return {
    total: frames.length,
    last: frames.slice(-limit).map((m) => {
      const value = kept.has(m.body.case ?? "") ? stripSnapshot(m.body.value) : undefined;
      return value === undefined ? { seq: m.seq, case: m.body.case } : { seq: m.seq, case: m.body.case, value };
    }),
  };
}

// StudioEntered/Exited carry a whole room snapshot; keep only its scalar fields.
function stripSnapshot(value: unknown): unknown {
  if (!value || typeof value !== "object") return value;
  return Object.fromEntries(
    Object.entries(value as Record<string, unknown>)
      .filter(([key]) => key !== "$typeName")
      .map(([key, field]) => [key, field && typeof field === "object" && !Array.isArray(field) && key === "snapshot" ? "(snapshot)" : field]),
  );
}

export const test = base.extend<{ liveDiagnostics: void; context: BrowserContext }>({
  liveDiagnostics: [
    async ({ browser }, use) => {
      pages = [];
      collectors = [];
      collected = false;
      firefoxPidFiles = [];
      lifecycle = [];
      testStart = Date.now();
      watchBrowser(browser);
      await use();
      await collectFailureDiagnostics();
      for (const n1 of n1Summary()) {
        const description = `${n1.page} ${n1.url}: ${n1.consoleLines} console lines, ${n1.failedRequests} failed requests`;
        base.info().annotations.push({ type: "N1 ERR_NETWORK_CHANGED", description });
        console.log(`N1 ERR_NETWORK_CHANGED ${base.info().titlePath.join(" › ")}: ${description}`);
      }
      pages = [];
    },
    { auto: true },
  ],
  context: async ({ context }, use) => {
    watchContext(context);
    await use(context);
  },
});

export { expect } from "@playwright/test";
