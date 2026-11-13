import { ClientMessageSchema, create, fromBinary, ServerMessageSchema, toBinary, type ClientMessage } from "@loft/protocol";
import type { Page, WebSocketRoute } from "@playwright/test";

/** A ServerMessage as `create(ServerMessageSchema, …)` takes it. */
export type ServerBody = Parameters<typeof create<typeof ServerMessageSchema>>[1];
type SnapshotInit = Extract<NonNullable<NonNullable<ServerBody>["body"]>, { case: "snapshot" }>["value"];

/**
 * Answers the client's Ping like the server does. Without it the client's Pong watchdog (M3 final review M1) treats
 * a routed socket as dead after two ping intervals (~10 s) and reconnects. Returns true when `data` was a Ping.
 * `now` is the server clock in the Pong (default wall clock; playback specs pass their fake clock).
 */
export function answerPing(ws: WebSocketRoute, data: string | Buffer, now: () => number = Date.now): boolean {
  if (typeof data === "string") return false;
  const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
  if (message.body.case !== "ping") return false;
  const pong = create(ServerMessageSchema, {
    body: { case: "pong", value: { clientSentAtMs: message.body.value.clientSentAtMs, serverNowMs: BigInt(now()) } },
  });
  ws.send(Buffer.from(toBinary(ServerMessageSchema, pong)));
  return true;
}

export type FakeSocket = { send(body: ServerBody): void; close(code?: number, reason?: string): void };
export type FakeWorldOptions = {
  /**
   * The snapshot from the spec's CURRENT state (seq, presences, away flags …). Called for every `joinWorld` and every
   * `requestSnapshot`, so a reconnect or resync never rolls the client back to the fixture's initial data.
   */
  snapshot: () => SnapshotInit;
  /** Snapshot scope; default `{ worldId: "loft", floorId: snapshot.floor.floorId }`. */
  scope?: (snapshot: SnapshotInit) => NonNullable<ServerBody>["scope"];
  /**
   * Every client message except Ping, including `joinWorld`/`requestSnapshot` (after their snapshot reply).
   * Scenario-specific replies stay in the spec.
   */
  onClient?: (message: ClientMessage, socket: FakeSocket) => void;
  /** Server clock for Pong. */
  now?: () => number;
};
export type FakeWorld = {
  /** Every decoded client message except Ping, oldest first (all connections). */
  readonly sent: ClientMessage[];
  /** `body.case` of `sent`, for compact assertions. */
  cases(): string[];
  /** Number of connections the page opened so far. */
  connections(): number;
  /** Sends to the newest open connection. */
  send(body: ServerBody): void;
  /** Closes the newest connection from the server side (the client reconnects with backoff). */
  drop(code?: number, reason?: string): void;
  /** One line per frame, both directions (for failure attachments). */
  wire(): string[];
};

// Weak: pages from raw `browser.newContext()` (not watched by diagnostics) must not be kept alive per worker.
/** Wire detail for client messages whose value matters when diagnosing (M21 H review M4). */
function detail(message: ClientMessage) {
  switch (message.body.case) {
    case "setAway": return ` away=${message.body.value.away}`;
    case "move": return ` ${message.body.value.x},${message.body.value.y}${message.body.value.moving ? "" : " stop"}`;
    default: return "";
  }
}

const live = new WeakMap<Page, FakeWorld[]>();
/** Fake worlds routed on `page` (diagnostics attaches their wire on failure, then forgets them). */
export const fakeWorldsOf = (page: Page) => live.get(page) ?? [];
export const forgetFakeWorlds = (page: Page) => live.delete(page);

/**
 * Shared fake `/ws` for hermetic specs: answers Ping, answers `joinWorld` and `requestSnapshot` with
 * `options.snapshot()` (current state), records what the client sent, and hands the rest to `onClient`.
 */
export async function fakeWorld(page: Page, options: FakeWorldOptions): Promise<FakeWorld> {
  const sent: ClientMessage[] = [];
  const wire: string[] = [];
  const sockets: FakeSocket[] = [];
  const t0 = Date.now();
  const log = (line: string) => wire.push(`${String(Date.now() - t0).padStart(6)}ms ${line}`);
  await page.routeWebSocket(/\/ws$/, ws => {
    const n = sockets.length + 1;
    let open = true;
    const socket: FakeSocket = {
      send(body) {
        const message = create(ServerMessageSchema, body);
        // A broadcast lost in a reconnect gap must be visible in the wire attachment.
        if (!open) { log(`#${n} ⊘ ${message.body.case} (closed, not sent)`); return; }
        log(`#${n} ← ${message.body.case}${message.seq ? ` seq=${message.seq}` : ""}`);
        ws.send(Buffer.from(toBinary(ServerMessageSchema, message)));
      },
      close(code = 4001, reason = "fake world drop") { if (!open) return; open = false; log(`#${n} × close ${code}`); void ws.close({ code, reason }); },
    };
    sockets.push(socket);
    log(`#${n} open`);
    ws.onClose(() => { open = false; });
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data, options.now)) return;
      const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
      sent.push(message);
      log(`#${n} → ${message.body.case}${detail(message)}`);
      if (message.body.case === "joinWorld" || message.body.case === "requestSnapshot") {
        const value = options.snapshot();
        socket.send({ scope: options.scope?.(value) ?? { worldId: "loft", floorId: value.floor?.floorId ?? "1" }, body: { case: "snapshot", value } });
      }
      options.onClient?.(message, socket);
    });
  });
  const world: FakeWorld = {
    sent,
    cases: () => sent.map(m => m.body.case ?? "unknown"),
    connections: () => sockets.length,
    send: body => sockets.at(-1)?.send(body),
    drop: (code, reason) => sockets.at(-1)?.close(code, reason),
    wire: () => wire.slice(),
  };
  live.set(page, [...fakeWorldsOf(page), world]);
  return world;
}
