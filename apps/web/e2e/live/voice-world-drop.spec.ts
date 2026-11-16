import { type BrowserContext, type Page, type WebSocketRoute } from "@playwright/test";
import { expect, test } from "./support/diagnostics";

import { troubleOf } from "./world-page";
import {
  allowedOf,
  audioBytes,
  audioBytesSent,
  audioReceivedAt,
  bytesGrow,
  bytesStopped,
  cell,
  forceSubscribe,
  hears,
  joinWithVoice,
  notAllowed,
  peerStates,
  setMic,
  silent,
  voice,
  type VoiceUser,
  walkTo,
} from "./voice-page";

// KI-024 / #543, live: the world socket and the LiveKit connection drop separately. The speaker's SFU allow list only
// changes through `VoiceAudibleSet`s that arrive over its world socket, so the fail-closed rules (ruling R19) must hold
// with a real server and a real LiveKit:
//   ① the speaker's own client closes its allow list (`setTrackSubscriptionPermissions(false, [])`) the moment its
//     world socket closes, while LiveKit stays connected, and opens it again only on the first new set;
//   the Pong watchdog turns a half-open world socket (no close event, the server still thinks it is there) into ①
//     10–15 s after the last Pong;
//   V2b the server drops a listener whose socket closed from every hearing pair, so the speakers' allow lists drop it.
// Only the page's world `/ws` is routed (Playwright `routeWebSocket`, installed before the page loads); LiveKit's own
// signalling socket (`/rtc` on LiveKit's port) and its media are untouched. No product test hook is involved.
// Every listener here is hostile (`forceSubscribe`, as in voice.spec.ts): its own session can no longer unsubscribe,
// so "no bytes" can only be the speaker's publisher-side permission on the SFU.

/**
 * ① is synchronous in the speaker's close handler (world `offline` → `voice.worldOffline()` → allow list `[]`), so
 * what is left is one LiveKit signal message, the SFU applying it, the listener's 100 ms byte sampler and this
 * host's load during a live run. 3 s is that budget; the normal "walked out of range" path in voice.spec.ts goes
 * through the same last steps.
 */
const CLOSED_TO_SILENCE_MS = 3_000;
/**
 * V2b: the server sees the listener's socket close at once (the route closes the server side), the actor drops its
 * pairs and the next 5 Hz hearing pass (≤ 200 ms) sends the speaker its new set over the speaker's own socket; then
 * the same steps as above. One more second than ① for the extra hop through the server.
 */
const LISTENER_CLOSED_TO_SILENCE_MS = 4_000;
/**
 * The Pong watchdog (`socket-client.ts`, visible page): at each 5 s Ping tick it closes when two Pings are
 * unanswered, otherwise it pings. If the last answered Ping was at tick t, the ticks t+5 and t+10 ping unanswered
 * and t+15 closes: 10–15 s after the last Pong, so at most 15 s after the cut (the last Pong came before it).
 * 1.5 s slack for timer dispatch on a loaded host.
 */
const HALF_OPEN_TO_CLOSE_MS = 15_000 + 1_500;

/** A WebSocket close code a page script may send (1000 or 3000–4999); others become 1000. */
const sendable = (code: number | undefined) => (code !== undefined && (code === 1000 || (code >= 3000 && code <= 4999)) ? code : 1000);

type Link = { page: WebSocketRoute; server: WebSocketRoute; silenced: boolean; done: boolean };

/**
 * Routes the context's world `/ws`. `pass` forwards to the real server; `cut()` closes the live connection on both
 * sides (the server and the page see a close), `silence()` keeps it open but drops every frame both ways (a
 * half-open TCP connection: neither side sees a close). While cut or silenced, new connections are held: the page
 * sees an open socket that never answers, so nothing reaches the server. `restore()` closes the held sockets and lets
 * the next connection through. The client resets its reconnect attempt only on a Pong, which a held socket never
 * sends: every held socket the watchdog closes (10–15 s each) doubles the next delay (0.5 s · 2^attempt, cap 30 s).
 * Each hold here is shorter than one such cycle, so after `restore()` the next attempt is at most a couple of seconds
 * away; a longer hold would run into `reconnect()`'s 20 s wait.
 */
async function routeWorldSocket(context: BrowserContext) {
  let mode: "pass" | "hold" = "pass";
  let live: Link | null = null;
  const held: WebSocketRoute[] = [];
  const serverConnections: number[] = [];
  /** Closes the page itself started (its own watchdog), with the time. */
  const pageCloses: { at: number; silenced: boolean }[] = [];
  const end = (link: Link) => {
    link.done = true;
    if (live === link) live = null;
  };
  await context.routeWebSocket(
    (url) => url.pathname === "/ws",
    (ws) => {
      if (mode === "hold") {
        held.push(ws);
        ws.onMessage(() => {});
        return;
      }
      const server = ws.connectToServer();
      const link: Link = { page: ws, server, silenced: false, done: false };
      live = link;
      serverConnections.push(Date.now());
      ws.onMessage((message) => {
        if (!link.silenced) server.send(message);
      });
      server.onMessage((message) => {
        if (!link.silenced) ws.send(message);
      });
      ws.onClose(() => {
        if (link.done) return;
        pageCloses.push({ at: Date.now(), silenced: link.silenced });
        end(link);
        void server.close({ code: 1000 }).catch(() => {});
      });
      server.onClose((code, reason) => {
        if (link.done) return;
        end(link);
        void ws.close({ code: sendable(code), reason }).catch(() => {});
      });
    },
  );
  const current = () => {
    if (live === null) throw new Error("no live world socket to drop");
    return live;
  };
  return {
    /** Drops the live world socket (both sides closed); returns the time of the cut. */
    async cut() {
      const link = current();
      mode = "hold";
      end(link);
      const at = Date.now();
      await Promise.all([link.server.close({ code: 1000 }).catch(() => {}), link.page.close({ code: 1000 }).catch(() => {})]);
      return at;
    },
    /** Silences the live world socket both ways without closing it; returns the time of the cut. */
    silence() {
      const link = current();
      mode = "hold";
      link.silenced = true;
      return Date.now();
    },
    async restore() {
      mode = "pass";
      await Promise.all(held.splice(0).map((ws) => ws.close({ code: 1000 }).catch(() => {})));
    },
    serverConnections: () => serverConnections.length,
    pageCloses: () => [...pageCloses],
  };
}
type WorldSocketRoute = Awaited<ReturnType<typeof routeWorldSocket>>;

/** Joins with voice, with the world `/ws` routed through a `WorldSocketRoute`. */
async function joinRouted(browser: Parameters<typeof joinWithVoice>[0], baseURL: string | undefined, name: string) {
  let route: WorldSocketRoute | null = null;
  const user = await joinWithVoice(browser, baseURL, name, async (context) => {
    route = await routeWorldSocket(context);
  });
  if (route === null) throw new Error("world socket route not installed");
  return { ...user, route: route as WorldSocketRoute };
}

/** Records a measured latency in the run output and as a test annotation (evidence for the bounds above). */
function measured(type: string, ms: number) {
  test.info().annotations.push({ type, description: `${ms} ms` });
  console.log(`measured ${type}: ${ms} ms`);
}

const clientEvents = (page: Page, name: string) =>
  page.evaluate(
    (n) =>
      ((globalThis as unknown as { __LOFT_E2E__?: { events?: { name: string }[] } }).__LOFT_E2E__?.events ?? []).filter((e) => e.name === n)
        .length,
    name,
  );

/** Speaker S and hostile listener L two tiles apart; S's mic is on and L receives S's tone. */
async function talking(speaker: VoiceUser, listener: VoiceUser) {
  await walkTo(speaker.page, speaker.id, cell(3, 4));
  await walkTo(listener.page, listener.id, cell(5, 4));
  await expect.poll(() => allowedOf(speaker.page), { message: "S allows L in range" }).toContain(listener.id);
  await forceSubscribe(listener.page, speaker.id);
  await setMic(speaker.page, true);
  await hears(listener.page, speaker.id, "L hears S in range");
  await bytesGrow(listener.page, 8_000, "L receives S's audio");
}

/** S's LiveKit connection is up and still publishing to the SFU (while it may allow nobody). */
async function liveKitStillUp(speaker: Page) {
  expect(await voice(speaker, "status"), "S's voice room is still connected (no LiveKit reconnect)").toBe("connected");
  // Peer connections LiveKit legitimately closed or replaced earlier are ignored; the outbound bytes below are the proof.
  const states = (await peerStates(speaker)).filter((state) => state !== "closed");
  expect(states, "S has a connected LiveKit peer connection").toContain("connected");
  const sent = await audioBytesSent(speaker);
  await expect.poll(() => audioBytesSent(speaker), { message: "S keeps sending its mic to the SFU", timeout: 15_000 }).toBeGreaterThan(sent + 8_000);
}

/** The route lets the next connection through; the user is back in the world with a fresh set. */
async function reconnect(user: VoiceUser & { route: WorldSocketRoute }) {
  const before = user.route.serverConnections();
  await user.route.restore();
  await expect.poll(() => user.route.serverConnections(), { message: "the world socket reconnects", timeout: 20_000 }).toBeGreaterThan(before);
  await expect(user.page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open", { timeout: 15_000 });
}

/**
 * Samples S's voice hook inside the page (every task turn, no Node round trip) until a set is applied, keeping every
 * non-empty allow list seen while the version is still "0" (no set since the world socket closed). A client that put
 * its last allow list back on reconnect, before the first new set, shows up here however short that window is.
 */
async function watchAllowsBeforeFirstSet(page: Page) {
  await page.evaluate(() => {
    type Hook = { version(): string; allowedIds(): string[] };
    const g = globalThis as unknown as { __loftVoice?: Hook; __loftAllowsBeforeSet?: string[][] };
    const seen: string[][] = [];
    g.__loftAllowsBeforeSet = seen;
    const timer = setInterval(() => {
      const hook = g.__loftVoice;
      if (!hook) return;
      if (hook.version() !== "0") {
        clearInterval(timer);
        return;
      }
      const allowed = hook.allowedIds();
      if (allowed.length > 0) seen.push(allowed);
    }, 0);
  });
}

const allowsBeforeFirstSet = (page: Page) =>
  page.evaluate(() => (globalThis as unknown as { __loftAllowsBeforeSet?: string[][] }).__loftAllowsBeforeSet ?? null);

test.describe.configure({ mode: "serial" });

test("a speaker whose world socket alone drops allows nobody at once; LiveKit stays up; the next set reopens", async ({ browser, baseURL }) => {
  test.setTimeout(150_000);
  const run = Math.random().toString(36).slice(2, 6);
  const s = await joinRouted(browser, baseURL, `에스${run}`);
  const l = await joinWithVoice(browser, baseURL, `엘${run}`);
  await talking(s, l);

  const cutAt = await s.route.cut();
  await expect.poll(() => allowedOf(s.page), { message: "R19 ①: S allows nobody once its world socket closed" }).toEqual([]);
  await notAllowed(l.page, s.id, "LiveKit refuses L S's track");
  await bytesStopped(l.page, "no audio bytes reach L from S");
  const lastByteAt = await audioReceivedAt(l.page);
  measured("closed → last byte", lastByteAt - cutAt);
  expect(lastByteAt - cutAt, "L's last audio byte came within the bound after the cut").toBeLessThanOrEqual(CLOSED_TO_SILENCE_MS);
  await silent(l.page, s.id, "L no longer hears S");

  // S's LiveKit never noticed: still connected and publishing, while L stays at 0 new bytes and nothing of S's
  // reconnect attempts reached the server.
  const lBytes = await audioBytes(l.page);
  await liveKitStillUp(s.page);
  expect(await audioBytes(l.page), "L got no byte while S kept publishing").toBe(lBytes);
  expect(s.route.serverConnections(), "S's held reconnects never reached the server").toBe(1);

  // While S is cut, L walks out of range: the server works out the new hearing without S. When S comes back, its
  // first set must not hold L — a client that restored its last allow list instead of waiting for the new set would
  // let L in here. Only a later set (L walks back) reopens.
  expect(await voice(s.page, "version"), "S applied no set while cut").toBe("0");
  await walkTo(l.page, l.id, cell(12, 5));
  await watchAllowsBeforeFirstSet(s.page);
  await reconnect(s);
  await expect.poll(() => voice(s.page, "version"), { message: "S applied its first set after the reconnect", timeout: 20_000 }).not.toBe("0");
  expect(await allowsBeforeFirstSet(s.page), "S allowed nobody from the reconnect until its first set").toEqual([]);
  expect(await allowedOf(s.page), "S's first set after the reconnect does not hold far L").not.toContain(l.id);
  await notAllowed(l.page, s.id, "LiveKit still refuses far L S's track");
  const sent = await audioBytesSent(s.page);
  await expect.poll(() => audioBytesSent(s.page), { message: "S keeps publishing after the reconnect", timeout: 15_000 }).toBeGreaterThan(sent + 8_000);
  // Against the baseline taken while S was cut, not after the first set: a stale list that reopened until that set
  // would have let bytes through in between.
  expect(await audioBytes(l.page), "far L got no byte from the cut through S's reconnect and first set").toBe(lBytes);

  // L walks back: the next set reopens S to L.
  await walkTo(l.page, l.id, cell(5, 4));
  await expect.poll(() => allowedOf(s.page), { message: "S allows L again after the new set", timeout: 20_000 }).toContain(l.id);
  await hears(l.page, s.id, "L hears S again");
  await bytesGrow(l.page, 8_000, "L receives S's audio again");
  expect(await voice(s.page, "status"), "S's voice room was never reconnected").toBe("connected");

  expect(await troubleOf(s.page)).toEqual([]);
  expect(await troubleOf(l.page)).toEqual([]);
  await s.page.context().close();
  await l.page.context().close();
});

test("a speaker's half-open world socket: the Pong watchdog closes it within 15 s and the speaker allows nobody", async ({ browser, baseURL }) => {
  test.setTimeout(150_000);
  const run = Math.random().toString(36).slice(2, 6);
  const s = await joinRouted(browser, baseURL, `에스${run}`);
  const l = await joinWithVoice(browser, baseURL, `엘${run}`);
  await talking(s, l);

  // Neither side sees a close: the server keeps S in every hearing pair and S keeps its last allow list. Only S's
  // watchdog can end it.
  const cutAt = s.route.silence();
  await expect.poll(() => s.route.pageCloses().length, { message: "S's watchdog closes the silent socket", timeout: HALF_OPEN_TO_CLOSE_MS + 5_000 }).toBe(1);
  const [close] = s.route.pageCloses();
  expect(close?.silenced, "the close S started is the silenced socket's").toBe(true);
  const closedAfter = (close?.at ?? 0) - cutAt;
  measured("silenced → watchdog close", closedAfter);
  expect(closedAfter, "the watchdog closed within 10–15 s of the last Pong").toBeLessThanOrEqual(HALF_OPEN_TO_CLOSE_MS);
  expect(await clientEvents(s.page, "socket_pong_timeout"), "S recorded the Pong timeout").toBe(1);

  await expect.poll(() => allowedOf(s.page), { message: "R19 ①: S allows nobody after the watchdog" }).toEqual([]);
  await notAllowed(l.page, s.id, "LiveKit refuses L S's track");
  await bytesStopped(l.page, "no audio bytes reach L from S");
  const lastByteAt = await audioReceivedAt(l.page);
  measured("watchdog close → last byte", lastByteAt - (close?.at ?? 0));
  // Until the watchdog, the half-open window: L still received S (the KI-024 hazard the watchdog bounds).
  expect(lastByteAt, "L still received S while the socket was half open").toBeGreaterThan(cutAt);
  expect(lastByteAt - cutAt, "L's last byte came within the watchdog bound plus ①'s").toBeLessThanOrEqual(HALF_OPEN_TO_CLOSE_MS + CLOSED_TO_SILENCE_MS);

  const lBytes = await audioBytes(l.page);
  await liveKitStillUp(s.page);
  expect(await audioBytes(l.page), "L got no byte while S kept publishing").toBe(lBytes);

  await reconnect(s);
  await expect.poll(() => allowedOf(s.page), { message: "S allows L again after the new set", timeout: 20_000 }).toContain(l.id);
  await hears(l.page, s.id, "L hears S again");
  await bytesGrow(l.page, 8_000, "L receives S's audio again");

  expect(await troubleOf(s.page)).toEqual([]);
  expect(await troubleOf(l.page)).toEqual([]);
  await s.page.context().close();
  await l.page.context().close();
});

test("a listener whose world socket alone drops leaves the speaker's allow list (server V2b) and gets no byte", async ({ browser, baseURL }) => {
  test.setTimeout(150_000);
  const run = Math.random().toString(36).slice(2, 6);
  const s = await joinWithVoice(browser, baseURL, `에스${run}`);
  const l = await joinRouted(browser, baseURL, `엘${run}`);
  await talking(s, l);

  // L's world socket closes; L's LiveKit stays up and L keeps force-subscribing to S. Only the server dropping L from
  // S's set (and S applying it) can stop the bytes.
  const cutAt = await l.route.cut();
  await expect.poll(() => allowedOf(s.page), { message: "V2b: S's allow list drops L whose socket closed" }).not.toContain(l.id);
  await notAllowed(l.page, s.id, "LiveKit refuses L S's track");
  await bytesStopped(l.page, "no audio bytes reach L");
  const lastByteAt = await audioReceivedAt(l.page);
  measured("listener closed → last byte", lastByteAt - cutAt);
  expect(lastByteAt - cutAt, "L's last audio byte came within the bound after the cut").toBeLessThanOrEqual(LISTENER_CLOSED_TO_SILENCE_MS);
  await silent(l.page, s.id, "L no longer hears S");
  expect(await voice(l.page, "status"), "L's voice room is still connected").toBe("connected");
  expect(l.route.serverConnections(), "L's held reconnects never reached the server").toBe(1);

  await reconnect(l);
  await expect.poll(() => allowedOf(s.page), { message: "S allows L again after L is back", timeout: 20_000 }).toContain(l.id);
  await hears(l.page, s.id, "L hears S again");
  await bytesGrow(l.page, 8_000, "L receives S's audio again");

  expect(await troubleOf(s.page)).toEqual([]);
  expect(await troubleOf(l.page)).toEqual([]);
  await s.page.context().close();
  await l.page.context().close();
});
