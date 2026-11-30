import { RefreshRecoveryError } from "../http/refresh-coordinator";

import { authCoordinator } from "@/shared/api/http";
import {
  type ClientMessage,
  ClientMessageSchema,
  LEAVING_CLOSE_CODE,
  create,
  fromBinary,
  type ServerMessage,
  ServerMessageSchema,
  toBinary,
} from "@loft/protocol";

import { recordClientEvent } from "@/shared/lib/telemetry";

import { nextReconnectDelay } from "./backoff";
import { type ClockSample, estimateClockOffset } from "./clock";

export type SocketStatus = "connecting" | "open" | "closed";

/**
 * Close code the server uses when the login behind the socket is gone (logout of this session,
 * account deleted). Mirrors HTTP 401; see `RealtimeConnections.UNAUTHENTICATED` on the server.
 */
export const UNAUTHENTICATED_CLOSE_CODE = 4401;

/**
 * Close code the server uses when the same account joined the world from another socket (a second tab or
 * device). Mirrors HTTP 409; see `RealtimeConnections.REPLACED` on the server. Reconnecting would replace the
 * other tab in turn, so the client stops.
 */
export const REPLACED_CLOSE_CODE = 4409;

/**
 * Standard close codes the server uses when this socket sent more than its frame budget (1008 policy violation) or
 * the world was too busy to take its command (1013 try again later); see `RealtimeConnections.FLOODING`/`OVERLOADED`
 * on the server (Ruling R34). The client reconnects with its normal backoff, but a Pong does not reset the attempt
 * count for `POLICY_BACKOFF_HOLD_MS` afterwards: a client that floods again right after reconnecting would otherwise
 * come back every ~3 s forever (it gets a Pong before it is closed again).
 */
export const POLICY_CLOSE_CODES: readonly number[] = [1008, 1013];
export const POLICY_BACKOFF_HOLD_MS = 60_000;

/**
 * Not sent by the server: the code the client records when its Pong watchdog gave up on a silent socket (see
 * `MAX_UNANSWERED_PINGS`). It then reconnects like after any drop.
 */
export const PONG_TIMEOUT_CLOSE_CODE = 4000;

/**
 * Why the server would not (or no longer) serve this socket:
 * - `unauthenticated`: closed with 4401. The client stops reconnecting.
 * - `replaced`: closed with 4409, another tab of the same account took over. The client stops reconnecting;
 *   `resume()` takes the world back to this tab (the server then closes the other tab with 4409).
 * - `handshake_failed`: closed before it ever opened. The browser hides the HTTP status, so this
 *   may be a 401/403 handshake or just the network; the client keeps backing off.
 * `unauthenticated` and `handshake_failed` mean the session should be re-checked (`GET /api/me`).
 */
export type SocketRejection = "unauthenticated" | "replaced" | "handshake_failed";

export type SocketClient = {
  /** Starts connecting and keeps reconnecting (exponential backoff) until `disconnect()`. */
  connect(): void;
  /**
   * Starts again after a 4401 stop, through the normal reconnect backoff: the attempt count is kept (only a Pong
   * resets it), so a server that keeps answering 4401 is retried at most at the capped backoff rate. No-op while
   * the client already wants to be connected.
   */
  resume(): void;
  /** Closes with 4000 LEAVING (silent server leave grace) and cancels pending reconnect or ping. */
  disconnect(): void;
  /** Decoded server messages (Pong included). Returns an unsubscribe function. */
  onMessage(handler: (message: ServerMessage) => void): () => void;
  onStatus(handler: (status: SocketStatus) => void): () => void;
  /** New `serverClock - clientClock` estimate (ms) after each valid Pong. */
  onClockOffset(handler: (offsetMs: number) => void): () => void;
  /** The server rejected the session behind this socket, or may have; see `SocketRejection`. */
  onRejected(handler: (reason: SocketRejection) => void): () => void;
  /** Sends a binary `ClientMessage`; dropped (and recorded) when the socket is not open. */
  send(message: ClientMessage): void;
};

export type SocketClientOptions = {
  url: string;
  now: () => number;
  random: () => number;
  WebSocketImpl?: typeof WebSocket;
  /** Default 5000. */
  pingIntervalMs?: number;
  /** Defaults to HIDDEN_PONG_TIMEOUT_MS; injectable for browser watchdog tests. */
  hiddenPongTimeoutMs?: number;
  /** Defaults to HIDDEN_PROBE_GRACE_MS; injectable for browser watchdog tests. */
  hiddenProbeGraceMs?: number;
};

const DEFAULT_PING_INTERVAL_MS = 5000;
/**
 * KI-024: a half-open TCP connection can retain stale voice permissions until the OS times out. Visible pages
 * close at a tick with two unanswered Pings (10–15 s after the last Pong at the default interval). Hidden pages
 * use wall-clock Pong age instead: a frozen Android renderer can run a tick before dispatching a queued Pong.
 * R17: hidden close additionally requires an unanswered probe with 5 s of running ticks. A gap over twice the
 * interval discards old evidence and probes again: a timer task cannot guarantee queued network messages ran first.
 * Returning to visible resets the counter and immediately probes the connection. Clock-burst Pings stay uncounted.
 */
const MAX_UNANSWERED_PINGS = 2;
export const HIDDEN_PONG_TIMEOUT_MS = 45_000;
export const HIDDEN_PROBE_GRACE_MS = 5000;
/**
 * Ruling R38 (KI-037): right after the socket opens, this many extra Pings follow the first one, this far apart, so the
 * offset estimate (min RTT of the last 8) does not rest on one Pong handled late while the page was still loading.
 * They are not counted by the Pong watchdog (its "2 unanswered at a tick" rule is about the interval Pings), and 5
 * Pings in a second are far inside the server's inbound budget (60/s, burst 30).
 */
export const CLOCK_BURST_PINGS = 4;
export const CLOCK_BURST_GAP_MS = 250;
/** Only the most recent samples feed the offset estimate. */
const MAX_CLOCK_SAMPLES = 8;
const WS_OPEN = 1;

/** A throwing listener is recorded and skipped, so it can't starve the others or escape a socket handler. */
function listeners<T>(channel: string) {
  const set = new Set<(value: T) => void>();
  return {
    add(handler: (value: T) => void) {
      set.add(handler);
      return () => {
        set.delete(handler);
      };
    },
    emit(value: T) {
      for (const handler of set) {
        try {
          handler(value);
        } catch (error) {
          recordClientEvent("listener_failed", { channel, reason: String(error) });
        }
      }
    },
  };
}

export function createSocketClient(options: SocketClientOptions): SocketClient {
  const {
    url,
    now,
    random,
    pingIntervalMs = DEFAULT_PING_INTERVAL_MS,
    hiddenPongTimeoutMs = HIDDEN_PONG_TIMEOUT_MS,
    hiddenProbeGraceMs = HIDDEN_PROBE_GRACE_MS,
  } = options;
  const WebSocketImpl = options.WebSocketImpl ?? WebSocket;

  const messageListeners = listeners<ServerMessage>("message");
  const statusListeners = listeners<SocketStatus>("status");
  const offsetListeners = listeners<number>("clockOffset");
  const rejectedListeners = listeners<SocketRejection>("rejected");

  let socket: WebSocket | null = null;
  let wanted = false;
  let attempt = 0;
  /** Until when a Pong must not reset `attempt` (after a policy close). */
  let holdBackoffUntil = 0;
  let reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  let pingTimer: ReturnType<typeof setInterval> | null = null;
  let burstTimer: ReturnType<typeof setTimeout> | null = null;
  let samples: ClockSample[] = [];
  /** Pings sent on the current socket since its last Pong (see `MAX_UNANSWERED_PINGS`). */
  let unansweredPings = 0;

  let lastPongAt = 0;
  let pongGeneration = 0;
  let lastTickAt = 0;
  let hiddenProbeAt: number | null = null;
  let decisionTimer: ReturnType<typeof setTimeout> | null = null;
  const visibilityChanged = () => {
    if (document.visibilityState !== "visible" || socket?.readyState !== WS_OPEN) return;
    unansweredPings = 0;
    hiddenProbeAt = null;
    lastTickAt = now();
    pongGeneration += 1; // invalidate a decision scheduled before returning
    ping();
  };

  const stopPing = () => {
    if (typeof document !== "undefined") document.removeEventListener("visibilitychange", visibilityChanged);
    if (decisionTimer !== null) clearTimeout(decisionTimer);
    decisionTimer = null;
    if (pingTimer !== null) clearInterval(pingTimer);
    pingTimer = null;
    if (burstTimer !== null) clearTimeout(burstTimer);
    burstTimer = null;
  };

  const sendRaw = (message: ClientMessage) => {
    if (!socket || socket.readyState !== WS_OPEN) {
      recordClientEvent("message_send_dropped", { case: message.body.case });
      return;
    }
    socket.send(toBinary(ClientMessageSchema, message));
  };

  /** `counted`: the Pong watchdog counts it (interval Pings); the clock burst's are not counted. */
  const ping = (counted = true) => {
    if (counted) unansweredPings += 1;
    sendRaw(create(ClientMessageSchema, { body: { case: "ping", value: { clientSentAtMs: BigInt(now()) } } }));
  };

  const handlePong = (clientSentAtMs: bigint, serverNowMs: bigint) => {
    // A Pong proves the server accepted and serves this connection; only now is the backoff reset (not while the
    // hold after a policy close lasts).
    // Resetting on open would let an accept-then-close server (e.g. auth after the upgrade) make
    // the client reconnect every <= 500 ms forever.
    if (now() >= holdBackoffUntil) attempt = 0;
    unansweredPings = 0;
    lastPongAt = now();
    hiddenProbeAt = null;
    pongGeneration += 1;
    samples = [
      ...samples,
      { clientSentAt: Number(clientSentAtMs), serverNow: Number(serverNowMs), clientReceivedAt: now() },
    ].slice(-MAX_CLOCK_SAMPLES);
    const offset = estimateClockOffset(samples);
    if (offset !== null) offsetListeners.emit(offset);
  };

  const handleData = (data: unknown) => {
    let message: ServerMessage;
    try {
      if (!(data instanceof ArrayBuffer)) throw new Error("non-binary frame");
      message = fromBinary(ServerMessageSchema, new Uint8Array(data));
    } catch (error) {
      recordClientEvent("message_decode_failed", { reason: String(error) });
      return;
    }
    if (message.body.case === undefined) {
      recordClientEvent("message_decode_failed", { reason: "unknown message kind" });
      return;
    }
    if (message.body.case === "pong") handlePong(message.body.value.clientSentAtMs, message.body.value.serverNowMs);
    messageListeners.emit(message);
  };

  const scheduleReconnect = () => {
    const delay = nextReconnectDelay(attempt, random);
    recordClientEvent("socket_reconnect_scheduled", { attempt, delay });
    attempt += 1;
    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      open();
    }, delay);
  };

  const open = () => {
    const ws = new WebSocketImpl(url);
    ws.binaryType = "arraybuffer";
    socket = ws;
    let opened = false;
    statusListeners.emit("connecting");

    ws.onopen = () => {
      if (socket !== ws) return;
      opened = true;
      samples = [];
      lastPongAt = now();
      lastTickAt = lastPongAt;
      hiddenProbeAt = null;
      if (typeof document !== "undefined") document.addEventListener("visibilitychange", visibilityChanged);
      unansweredPings = 0;
      recordClientEvent("socket_open");
      statusListeners.emit("open");
      ping();
      const burst = (left: number) => {
        burstTimer = setTimeout(() => {
          burstTimer = null;
          if (socket !== ws) return;
          ping(false);
          if (left > 1) burst(left - 1);
        }, CLOCK_BURST_GAP_MS);
      };
      burst(CLOCK_BURST_PINGS);
      const closeForPongTimeout = (hidden: boolean) => {
        recordClientEvent("socket_pong_timeout", {
          unanswered: unansweredPings,
          ...(hidden ? { hidden: true } : {}),
        });
        // Detach first: the browser may only report close when the dead TCP connection times out.
        ws.onopen = ws.onmessage = ws.onclose = null;
        ws.close();
        handleClose(ws, { code: PONG_TIMEOUT_CLOSE_CODE });
      };
      pingTimer = setInterval(() => {
        if (socket !== ws) return;
        const tickAt = now();
        const wasFrozen = tickAt - lastTickAt > pingIntervalMs * 2;
        lastTickAt = tickAt;
        const hidden = typeof document !== "undefined" && document.visibilityState === "hidden";
        if (wasFrozen) {
          // Time spent unable to dispatch network events is not evidence of an unanswered awake probe.
          pongGeneration += 1;
          hiddenProbeAt = hidden ? tickAt : null;
          ping();
          return;
        }
        if (hidden) {
          if (tickAt - lastPongAt >= hiddenPongTimeoutMs) {
            if (hiddenProbeAt !== null && tickAt - hiddenProbeAt >= hiddenProbeGraceMs) {
              closeForPongTimeout(true);
              return;
            }
            if (hiddenProbeAt === null) hiddenProbeAt = tickAt;
          }
          ping();
          return;
        }
        // Visible policy stays two unanswered Pings at a tick. This task boundary is not a network drain;
        // hidden wake protection comes from the positive probe grace above, not timer/message ordering.
        if (unansweredPings >= MAX_UNANSWERED_PINGS) {
          if (decisionTimer !== null) return;
          const generation = pongGeneration;
          decisionTimer = setTimeout(() => {
            decisionTimer = null;
            if (socket !== ws || generation !== pongGeneration || now() - lastTickAt > pingIntervalMs * 2) return;
            if (typeof document !== "undefined" && document.visibilityState === "hidden") return;
            if (unansweredPings >= MAX_UNANSWERED_PINGS) closeForPongTimeout(false);
          }, 0);
          return;
        }
        ping();
      }, pingIntervalMs);
    };
    ws.onmessage = (event: MessageEvent) => {
      if (socket !== ws) return;
      handleData(event.data);
    };
    ws.onclose = (event: CloseEvent) => {
      handleClose(ws, event);
    };
    const handleClose = (closed: WebSocket, event: Pick<CloseEvent, "code">) => {
      if (socket !== closed) return;
      socket = null;
      stopPing();
      recordClientEvent("socket_closed", { code: event.code });
      if (event.code === 4410) {
        statusListeners.emit("closed");
        void authCoordinator().renew().then(() => { if (wanted) scheduleReconnect(); }).catch((error: unknown) => {
          if (error instanceof RefreshRecoveryError && error.reason === "logged-out") {
            wanted = false;
            rejectedListeners.emit("unauthenticated");
          } else if (wanted) scheduleReconnect();
        });
        return;
      }
      if (event.code === UNAUTHENTICATED_CLOSE_CODE) {
        // Reconnecting cannot help: the login is gone. Stop, and let the session be re-checked.
        wanted = false;
        recordClientEvent("socket_unauthenticated", { code: event.code });
        statusListeners.emit("closed");
        rejectedListeners.emit("unauthenticated");
        return;
      }
      if (event.code === REPLACED_CLOSE_CODE) {
        // Another tab of this account is in the world now; coming back would push it out in turn.
        wanted = false;
        recordClientEvent("socket_replaced", { code: event.code });
        statusListeners.emit("closed");
        rejectedListeners.emit("replaced");
        return;
      }
      if (POLICY_CLOSE_CODES.includes(event.code)) {
        recordClientEvent("socket_policy_closed", { code: event.code });
        holdBackoffUntil = now() + POLICY_BACKOFF_HOLD_MS;
      }
      statusListeners.emit("closed");
      if (!opened) rejectedListeners.emit("handshake_failed");
      if (wanted) scheduleReconnect();
    };
  };

  return {
    connect() {
      if (wanted) return;
      wanted = true;
      attempt = 0;
      open();
    },
    resume() {
      if (wanted) return;
      wanted = true;
      scheduleReconnect();
    },
    disconnect() {
      wanted = false;
      if (reconnectTimer !== null) clearTimeout(reconnectTimer);
      reconnectTimer = null;
      stopPing();
      const ws = socket;
      socket = null;
      if (ws) {
        ws.onopen = ws.onmessage = ws.onclose = null;
        ws.close(LEAVING_CLOSE_CODE, "leaving");
        recordClientEvent("socket_closed", { code: LEAVING_CLOSE_CODE });
      }
      statusListeners.emit("closed");
    },
    onMessage: messageListeners.add,
    onStatus: statusListeners.add,
    onClockOffset: offsetListeners.add,
    onRejected: rejectedListeners.add,
    send: sendRaw,
  };
}
