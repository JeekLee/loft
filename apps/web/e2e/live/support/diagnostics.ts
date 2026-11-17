import { execFile } from "node:child_process";
import { mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { open, writeFile } from "node:fs/promises";
import { loadavg } from "node:os";
import { join } from "node:path";
import { promisify } from "node:util";

import { test as base, firefox, type Browser, type BrowserContext, type LaunchOptions, type Page } from "@playwright/test";
import type { ServerMessage } from "@loft/protocol";

import { SERVER_LOG, SOFTWARE_GL_ENV } from "./live-env";
import { redactSecrets } from "./redact";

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
// Firefox's console line when a peer connection's ICE fails (row L11). A test that saw one keeps its diagnostics even
// when it passed: the failure is evidence whether or not it cost a measured beat.
const ICE_FAILED = "WebRTC: ICE failed";
const COLLECT_MS = 10_000;

type Watched = { label: string; page: Page; n1Console: number; n1Requests: number; iceFailed: number };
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
  if (!found) pages.push((found = { label: `page${pages.length + 1}`, page, n1Console: 0, n1Requests: 0, iceFailed: 0 }));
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
    if (page && message.text().includes(ICE_FAILED)) entry(page).iceFailed++;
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
    env: { ...process.env, ...SOFTWARE_GL_ENV, LP_NUM_THREADS: "2", ...(process.env.LOFT_E2E_FIREFOX_PTRACER ? { LD_PRELOAD: process.env.LOFT_E2E_FIREFOX_PTRACER } : {}) } as Record<string, string>,
    firefoxUserPrefs: { "layout.frame_rate": 30 },
  };
}

// Firefox processes this test launched (pid files written by the wrapper), for stall samples.
let firefoxPidFiles: string[] = [];

/** Every pid in the process trees rooted at `roots`. */
function processTree(roots: number[]) {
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
  return pids;
}

/**
 * Every thread of the process trees rooted at `roots` (ptrace-free /proc): name, state, kernel wait channel, syscall
 * number and CPU ms over `windowMs`. `mainThreads` (one per process, `roles` names each process) shows at a glance
 * which process is stuck and where in the kernel (KI-066: a hung tab main thread sits in a futex wait).
 */
async function threadSample(roots: number[], windowMs = 500) {
  const pids = processTree(roots);
  const read = () => {
    const out = new Map<string, { comm: string; state: string; ticks: number; wchan: string; sys: string }>();
    for (const pid of pids) {
      let tasks: string[] = [];
      try { tasks = readdirSync(`/proc/${pid}/task`); } catch { continue; }
      for (const tid of tasks) {
        try {
          const stat = readFileSync(`/proc/${pid}/task/${tid}/stat`, "utf8");
          const comm = stat.slice(stat.indexOf("(") + 1, stat.lastIndexOf(")"));
          const fields = stat.slice(stat.lastIndexOf(")") + 2).split(" ");
          const extra = (file: string) => { try { return readFileSync(`/proc/${pid}/task/${tid}/${file}`, "utf8").trim().split(" ")[0]!; } catch { return "?"; } };
          out.set(`${pid}/${tid}`, { comm, state: fields[0]!, ticks: Number(fields[11]) + Number(fields[12]), wchan: extra("wchan"), sys: extra("syscall") });
        } catch { /* gone */ }
      }
    }
    return out;
  };
  const before = read();
  await new Promise((resolve) => setTimeout(resolve, windowMs));
  const after = read();
  const tick = 1000 / 100; // USER_HZ
  const threads = [...after.entries()].map(([id, t]) => ({ id, comm: t.comm, state: t.state, cpuMs: (t.ticks - (before.get(id)?.ticks ?? t.ticks)) * tick, wchan: t.wchan, sys: t.sys }));
  const role = (pid: number) => { try { return readFileSync(`/proc/${pid}/comm`, "utf8").trim(); } catch { return "?"; } };
  return {
    windowMs, processes: pids.length, roles: pids.map((pid) => `${pid} ${role(pid)}`),
    mainThreads: threads.filter((t) => t.id.split("/")[0] === t.id.split("/")[1]).map((t) => `${t.id} ${t.comm} ${t.state} ${t.wchan} sys=${t.sys} cpu=${t.cpuMs}`),
    all: threads.map((t) => `${t.id} ${t.comm} ${t.state} ${t.wchan} sys=${t.sys} cpu=${t.cpuMs}`),
    busiest: threads.sort((a, b) => b.cpuMs - a.cpuMs).slice(0, 20),
    notSleeping: threads.filter((t) => t.state !== "S" && t.state !== "I").map((t) => `${t.id} ${t.comm} ${t.state}`).slice(0, 40),
  };
}

/**
 * Native stacks (`gdb thread apply all bt`) of every Firefox process, one file per process in the test's `stacks`
 * output directory. Opt-in: `LOFT_E2E_FIREFOX_PTRACER` must name the `firefox-ptracer.c` shim (README, "native stacks").
 */
async function firefoxStacks(roots: number[]) {
  const pids = processTree(roots);
  const dir = base.info().outputPath("stacks");
  mkdirSync(dir, { recursive: true });
  const out: Record<string, string> = {};
  for (const pid of pids) {
    let comm = "?"; try { comm = readFileSync(`/proc/${pid}/comm`, "utf8").trim(); } catch { /* gone */ }
    if (comm === "tee" || comm === "bash") continue;
    const args = ["-p", String(pid), "-batch", "-ex", "set pagination off", "-ex", "thread apply all bt 40"];
    const text = await new Promise<string>((resolve) => {
      execFile("gdb", args, { timeout: 60_000, maxBuffer: 64 * 1024 * 1024 }, (error, stdout, stderr) =>
        resolve(`${stdout}\n--- stderr\n${stderr}${error ? `\n--- error\n${String(error).slice(0, 300)}` : ""}`));
    });
    writeFileSync(join(dir, `${pid}-${comm.replace(/[^a-z]/giu, "_")}.txt`), text);
    out[pid] = `${comm}: ${text.split("\n").filter((l) => l.startsWith("Thread ")).length} threads`;
  }
  return { dir, out };
}

/**
 * F2 attribution (Firefox listener main-thread stall, M18 LAUNCH-2): a Node-side probe asks the page for
 * `performance.now()` once a second (one probe at a time). When a probe has been unanswered for 3 s, the stall is
 * recorded with a per-thread sample of this test's Firefox processes; its end is recorded when the page answers again.
 * Observes only; nothing waits on it.
 */
export function watchResponsiveness(page: Page, label: string) {
  const stalls: { startedAt: string; endedAt?: string; unansweredMs: number; sample?: unknown; stacks?: unknown }[] = [];
  const roots = () => firefoxPidFiles.flatMap((file) => { try { return [Number(readFileSync(file, "utf8").trim())]; } catch { return []; } });
  let pending: number | null = null, current: (typeof stalls)[number] | null = null, stopped = false, stacked = false;
  const timer = setInterval(() => {
    if (stopped || page.isClosed()) { clearInterval(timer); return; }
    const now = Date.now();
    if (pending !== null) {
      if (!current && now - pending >= 3_000) {
        current = { startedAt: new Date(pending).toISOString(), unansweredMs: now - pending };
        stalls.push(current);
        const stall = current;
        void threadSample(roots()).then((sample) => { stall.sample = sample; }, (error: unknown) => { stall.sample = { error: String(error) }; });
      }
      if (current) current.unansweredMs = now - pending;
      // Once per page, after 6 s: by then a deadlock (KI-066) is the only explanation left worth a gdb attach.
      if (current && !stacked && now - pending >= 6_000 && process.env.LOFT_E2E_FIREFOX_PTRACER) {
        stacked = true;
        const stall = current;
        void firefoxStacks(roots()).then((stacks) => { stall.stacks = stacks; }, (error: unknown) => { stall.stacks = { error: String(error) }; });
      }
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

/**
 * about:webrtc-equivalent ICE trace (M21 L2, row L11: a Firefox listener logged "ICE failed" and LiveKit did a full
 * reconnect). Runs in the page before load and only records: for every RTCPeerConnection its configuration, the local
 * candidates it gathered, the remote candidates it was given (trickled or in the SDP), each ICE/connection/gathering
 * state change with a `getStats` snapshot of the candidate pairs and candidates, and a 1 Hz sample of the pairs, so a
 * failure shows whether checks or consent stopped being answered first. Each list keeps its newest entries per
 * connection (events 200, local 200, remote 100, samples 120); `dropped` counts the rest.
 */
function installIceTrace() {
  type Kept = "events" | "local" | "remote" | "samples";
  type Trace = { id: number; createdAt: string; config: unknown; events: object[]; local: object[]; remote: object[]; samples: object[];
    dropped: Record<Kept, number> };
  // Per connection, the newest kept; `dropped` counts what fell off (a reconnect storm must not grow the JSON unbounded).
  const CAP: Record<Kept, number> = { events: 200, local: 200, remote: 100, samples: 120 };
  const keep = (trace: Trace, list: Kept, item: object) => {
    trace[list].push(item);
    if (trace[list].length > CAP[list]) { trace[list].shift(); trace.dropped[list]++; }
  };
  const g = globalThis as unknown as { RTCPeerConnection: new (config?: RTCConfiguration) => RTCPeerConnection; __loftIceTrace?: Trace[] };
  if (g.__loftIceTrace) return;
  const traces: Trace[] = [];
  g.__loftIceTrace = traces;
  const iso = () => new Date().toISOString();
  const PAIR = ["state", "nominated", "selected", "writable", "priority", "bytesSent", "bytesReceived", "packetsSent", "packetsReceived",
    "requestsSent", "requestsReceived", "responsesSent", "responsesReceived", "consentRequestsSent", "currentRoundTripTime",
    "lastPacketSentTimestamp", "lastPacketReceivedTimestamp", "localCandidateId", "remoteCandidateId"];
  const CANDIDATE = ["candidateType", "address", "port", "protocol", "relayProtocol", "networkType"];
  const pick = (stat: Record<string, unknown>, keys: string[]) => Object.fromEntries(keys.filter((k) => stat[k] !== undefined).map((k) => [k, stat[k]]));
  const candidatesOf = (sdp: string | undefined) => (sdp ?? "").split(/\r?\n/u).filter((line) => line.startsWith("a=candidate:") || line.startsWith("a=end-of-candidates"));
  const Native = g.RTCPeerConnection;
  g.RTCPeerConnection = class extends Native {
    constructor(config?: RTCConfiguration) {
      super(config);
      const pc = this as RTCPeerConnection;
      const trace: Trace = { id: traces.length + 1, createdAt: iso(), events: [], local: [], remote: [], samples: [],
        dropped: { events: 0, local: 0, remote: 0, samples: 0 },
        config: config ? { iceTransportPolicy: config.iceTransportPolicy, bundlePolicy: config.bundlePolicy, iceServers: (config.iceServers ?? []).map((s) => s.urls) } : null };
      traces.push(trace);
      const stats = async () => {
        const report = await pc.getStats();
        const pairs: object[] = [], candidates: Record<string, object> = {};
        report.forEach((stat: Record<string, unknown> & { type: string; id: string }) => {
          if (stat.type === "candidate-pair") pairs.push({ id: stat.id, ...pick(stat, PAIR) });
          if (stat.type === "local-candidate" || stat.type === "remote-candidate") candidates[stat.id] = { kind: stat.type, ...pick(stat, CANDIDATE) };
        });
        return { pairs, candidates };
      };
      const event = (what: string) => {
        const entry: Record<string, unknown> = { at: iso(), what, ice: pc.iceConnectionState, connection: pc.connectionState, gathering: pc.iceGatheringState, signaling: pc.signalingState };
        keep(trace, "events", entry);
        if (pc.signalingState !== "closed") stats().then((s) => { entry.stats = s; }, (error: unknown) => { entry.stats = String(error); });
      };
      pc.addEventListener("iceconnectionstatechange", () => event("ice"));
      pc.addEventListener("connectionstatechange", () => event("connection"));
      pc.addEventListener("icegatheringstatechange", () => event("gathering"));
      pc.addEventListener("icecandidateerror", (e) => {
        const error = e as RTCPeerConnectionIceErrorEvent;
        keep(trace, "events", { at: iso(), what: "icecandidateerror", url: error.url, code: error.errorCode, text: error.errorText, address: error.address, port: error.port });
      });
      pc.addEventListener("icecandidate", (e) => keep(trace, "local", { at: iso(), candidate: e.candidate?.candidate ?? null }));
      // Observation only: every argument is forwarded, so the legacy callback forms keep working.
      const addIceCandidate = pc.addIceCandidate.bind(pc) as (...args: unknown[]) => Promise<void>;
      pc.addIceCandidate = ((...args: unknown[]) => {
        const candidate = args[0] as RTCIceCandidateInit | null | undefined;
        keep(trace, "remote", { at: iso(), candidate: candidate?.candidate ?? null });
        return addIceCandidate(...args);
      }) as RTCPeerConnection["addIceCandidate"];
      const setRemoteDescription = pc.setRemoteDescription.bind(pc) as (...args: unknown[]) => Promise<void>;
      pc.setRemoteDescription = ((...args: unknown[]) => {
        const description = args[0] as RTCSessionDescriptionInit | undefined;
        keep(trace, "remote", { at: iso(), sdp: description?.type, candidates: candidatesOf(description?.sdp) });
        return setRemoteDescription(...args);
      }) as RTCPeerConnection["setRemoteDescription"];
      const sampler = setInterval(() => {
        if (pc.signalingState === "closed") { clearInterval(sampler); return; }
        stats().then(({ pairs }) => {
          keep(trace, "samples", { at: iso(), ice: pc.iceConnectionState, pairs });
        }, () => {});
      }, 1_000);
    }
  };
}

/** Installs the ICE trace in every page of `context` and collects it (page side) if the test fails. */
export async function watchIce(context: BrowserContext, label: string) {
  await context.addInitScript(installIceTrace);
  onFailure(`${label} ICE trace`, "page", async () =>
    Promise.all(context.pages().map(async (page) => ({ page: pageLabel(page), url: page.url(),
      connections: await page.evaluate(() => (globalThis as { __loftIceTrace?: unknown }).__loftIceTrace ?? null) }))));
}

/** The LiveKit server's log since the test started (`e2e-live.sh` exports its container name), last 3000 lines. */
async function livekitLogTail() {
  const container = process.env.LOFT_E2E_LIVEKIT_CONTAINER;
  if (!container) return { error: "LOFT_E2E_LIVEKIT_CONTAINER not set (not run by e2e-live.sh)" };
  const { stdout, stderr } = await execFileAsync("docker", ["logs", "--timestamps", "--since", new Date(testStart - 5_000).toISOString(), container], { timeout: 5_000, maxBuffer: 64 * 1024 * 1024 });
  // The per-run key and secret are never written out (e2e-live.sh); LiveKit's debug log names the key. The whole
  // diagnostics file is redacted again on write.
  const lines = `${stdout}${stderr}`.split("\n").filter(Boolean).sort().map((line) => redactSecrets(line));
  return { container, lines: lines.length, last: lines.slice(-3000) };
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
 * Collects once per test, only when it failed or a page logged "ICE failed". Safe to call from several hooks: a call
 * that still sees the test passing (e.g. cleanup in the test's own `finally`) keeps the collectors for the fixture's
 * call after the test.
 */
export async function collectFailureDiagnostics() {
  const info = base.info();
  const iceFailed = pages.some((p) => p.iceFailed > 0);
  if (collected || (!iceFailed && info.status === info.expectedStatus)) return;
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
  // Redacted as a whole (support/redact.ts): log tails and page traces can carry tokens.
  const write = () => writeFile(path, redactSecrets(JSON.stringify(report, (_key, value: unknown) => (typeof value === "bigint" ? value.toString() : value), 2)));
  report["node: server log tail"] = await bounded(serverLogTail());
  report["node: host kernel events since test start"] = await bounded(hostKernelEvents());
  report["node: LiveKit log since test start"] = await bounded(livekitLogTail());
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
      const iceFailed = pages.filter((p) => p.iceFailed > 0);
      for (const p of iceFailed) {
        const description = `${p.label} ${p.page.isClosed() ? "(closed)" : p.page.url()}: ${p.iceFailed} "ICE failed" console lines`;
        base.info().annotations.push({ type: "ICE failed", description });
        console.log(`ICE failed ${base.info().titlePath.join(" › ")}: ${description}`);
      }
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
