import { once } from "node:events";

import { ClientMessageSchema, create, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import { WebSocketServer } from "ws";

const interval = 100;
const timeout = 400;
const grace = 300;

// The browser imports the actual Vite module at runtime; keep Node's test TS project independent of app sources.
type SocketModule = {
  createSocketClient(options: Record<string, unknown>): {
    connect(): void;
    disconnect(): void;
    onStatus(listener: (status: string) => void): void;
    onMessage(listener: (message: { body: { case?: string } }) => void): void;
  };
};

type Watchdog = {
  statuses: string[];
  pongs: number;
  openedAt: number;
  closedAt: number | null;
  block: { start: number; end: number } | null;
  /** Production ping/watchdog ticks (the client's `setInterval(…, pingIntervalMs)` callbacks) that ran after `block`. */
  ticksAfterBlock: number;
  arm: boolean;
  stop(): void;
};

async function start(page: Page, url: string) {
  // An empty same-origin document loads the production socket module through Vite, without UI mocks.
  await page.route("**/watchdog-fixture", route => route.fulfill({ contentType: "text/html", body: "<!doctype html><title>Socket watchdog</title>" }));
  await page.context().grantPermissions(["local-network-access"]);
  await page.goto("/watchdog-fixture");
  await page.evaluate(async ({ url, interval, timeout, grace, freezePing }) => {
    const path = "/src/shared/api/realtime/socket-client.ts";
    const { createSocketClient } = await import(path) as SocketModule;
    Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
    document.dispatchEvent(new Event("visibilitychange"));
    const state: Watchdog = {
      statuses: [], pongs: 0, openedAt: 0, closedAt: null, block: null, ticksAfterBlock: 0, arm: false, stop() {},
    };
    let active: WebSocket | null = null;
    const ObservedWebSocket = new Proxy(WebSocket, {
      construct(target, args: ConstructorParameters<typeof WebSocket>) {
        const socket = Reflect.construct(target, args) as WebSocket;
        active = socket;
        return socket;
      },
    });
    // Reproduce timer -> close-decision -> network Pong ordering: let the production tick run, then
    // send a real probe and occupy the renderer while the independent Node server answers it.
    const schedule = window.setInterval.bind(window);
    window.setInterval = ((handler: TimerHandler, delay?: number) => schedule(() => {
      if (typeof handler === "function") handler();
      if (delay === interval && state.block) state.ticksAfterBlock += 1;
      if (!state.arm || Date.now() - state.openedAt < timeout + interval) return;
      state.arm = false;
      const start = Date.now();
      active?.send(new Uint8Array(freezePing));
      while (Date.now() - start < 900) { /* Node's real network reply arrives while JS cannot run */ }
      state.block = { start, end: Date.now() };
    }, delay)) as typeof window.setInterval;
    const client = createSocketClient({
      url, now: () => Date.now(), random: () => 0, WebSocketImpl: ObservedWebSocket,
      pingIntervalMs: interval, hiddenPongTimeoutMs: timeout, hiddenProbeGraceMs: grace,
    });
    client.onStatus(status => {
      state.statuses.push(status);
      if (status === "open" && state.openedAt === 0) state.openedAt = Date.now();
      if (status === "closed" && state.closedAt === null) state.closedAt = Date.now();
    });
    client.onMessage(message => { if (message.body.case === "pong") state.pongs += 1; });
    state.stop = () => client.disconnect();
    (window as unknown as { watchdog: Watchdog }).watchdog = state;
    client.connect();
  }, { url, interval, timeout, grace, freezePing: Array.from(toBinary(ClientMessageSchema, create(ClientMessageSchema, {
    body: { case: "ping", value: { clientSentAtMs: 1n } },
  }))) });
  await expect.poll(() => page.evaluate(() => (window as unknown as { watchdog: Watchdog }).watchdog.statuses)).toContain("open");
}

for (const healthy of [true, false]) test(`hidden real socket ${healthy ? "survives an in-flight Pong across a frozen renderer" : "closes after an unanswered awake probe"}`, async ({ page }) => {
  const server = new WebSocketServer({ host: "127.0.0.1", port: 0 });
  await once(server, "listening");
  const address = server.address();
  if (typeof address !== "object" || address === null) throw new Error("missing WebSocket address");
  const sentAt: number[] = [];
  server.on("connection", socket => {
    let first = true;
    let responding = false;
    socket.on("message", bytes => {
      const message = fromBinary(ClientMessageSchema, new Uint8Array(bytes as Buffer));
      if (!healthy || message.body.case !== "ping") return;
      const clientSentAtMs = message.body.value.clientSentAtMs;
      if (clientSentAtMs === 1n) responding = true;
      if (!first && !responding) return;
      first = false;
      setTimeout(() => {
        if (socket.readyState !== socket.OPEN) return;
        sentAt.push(Date.now());
        socket.send(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
          body: { case: "pong", value: { clientSentAtMs, serverNowMs: BigInt(Date.now()) } },
        })));
      }, 20);
    });
  });
  try {
    await start(page, `ws://127.0.0.1:${address.port}`);
    if (healthy) {
      await expect.poll(() => page.evaluate(() => (window as unknown as { watchdog: Watchdog }).watchdog.pongs)).toBeGreaterThan(0);
      await page.evaluate(() => { (window as unknown as { watchdog: Watchdog }).watchdog.arm = true; });
      await expect.poll(() => page.evaluate(() => (window as unknown as { watchdog: Watchdog }).watchdog.block)).not.toBeNull();
      const block = await page.evaluate(() => (window as unknown as { watchdog: Watchdog }).watchdog.block!);
      expect(sentAt.some(at => at > block.start && at < block.end)).toBe(true);
      // Real time by design (the watchdog under test races real network Pongs against its own timers; the socket is a
      // real Node server, so no fake clock can drive both). Instead of a fixed Node-side sleep — which passes vacuously
      // when a starved renderer runs no timers in that window — wait until the production client itself has ticked
      // through another complete watchdog window after the frozen renderer: (timeout + grace) / interval ticks + 2
      // more, which also takes at least that long in browser time (setInterval never fires early).
      await expect.poll(() => page.evaluate(() => (window as unknown as { watchdog: Watchdog }).watchdog.ticksAfterBlock))
        .toBeGreaterThanOrEqual((timeout + grace) / interval + 2);
      expect(await page.evaluate(() => (window as unknown as { watchdog: Watchdog }).watchdog.statuses)).toEqual(["connecting", "open"]);
    } else {
      // The close deadline itself is asserted below in browser time (`age`), not by this poll's Node-side budget.
      await expect.poll(() => page.evaluate(() => (window as unknown as { watchdog: Watchdog }).watchdog.closedAt)).not.toBeNull();
      const age = await page.evaluate(() => {
        const state = (window as unknown as { watchdog: Watchdog }).watchdog;
        return state.closedAt! - state.openedAt;
      });
      expect(age).toBeGreaterThanOrEqual(timeout + grace);
      expect(age).toBeLessThanOrEqual(timeout + grace + interval * 2);
    }
  } finally {
    await page.evaluate(() => (window as unknown as { watchdog?: Watchdog }).watchdog?.stop());
    for (const socket of server.clients) socket.terminate();
    await new Promise<void>(resolve => server.close(() => resolve()));
  }
});
