import {
  type ClientMessage,
  ClientMessageSchema,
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

export type SocketClient = {
  /** Starts connecting and keeps reconnecting (exponential backoff) until `disconnect()`. */
  connect(): void;
  /** Closes the socket and cancels any pending reconnect or ping. */
  disconnect(): void;
  /** Decoded server messages (Pong included). Returns an unsubscribe function. */
  onMessage(handler: (message: ServerMessage) => void): () => void;
  onStatus(handler: (status: SocketStatus) => void): () => void;
  /** New `serverClock - clientClock` estimate (ms) after each valid Pong. */
  onClockOffset(handler: (offsetMs: number) => void): () => void;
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
};

const DEFAULT_PING_INTERVAL_MS = 5000;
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
  const { url, now, random, pingIntervalMs = DEFAULT_PING_INTERVAL_MS } = options;
  const WebSocketImpl = options.WebSocketImpl ?? WebSocket;

  const messageListeners = listeners<ServerMessage>("message");
  const statusListeners = listeners<SocketStatus>("status");
  const offsetListeners = listeners<number>("clockOffset");

  let socket: WebSocket | null = null;
  let wanted = false;
  let attempt = 0;
  let reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  let pingTimer: ReturnType<typeof setInterval> | null = null;
  let samples: ClockSample[] = [];

  const stopPing = () => {
    if (pingTimer !== null) clearInterval(pingTimer);
    pingTimer = null;
  };

  const sendRaw = (message: ClientMessage) => {
    if (!socket || socket.readyState !== WS_OPEN) {
      recordClientEvent("message_send_dropped", { case: message.body.case });
      return;
    }
    socket.send(toBinary(ClientMessageSchema, message));
  };

  const ping = () => {
    sendRaw(create(ClientMessageSchema, { body: { case: "ping", value: { clientSentAtMs: BigInt(now()) } } }));
  };

  const handlePong = (clientSentAtMs: bigint, serverNowMs: bigint) => {
    // A Pong proves the server accepted and serves this connection; only now is the backoff reset.
    // Resetting on open would let an accept-then-close server (e.g. auth after the upgrade) make
    // the client reconnect every <= 500 ms forever.
    attempt = 0;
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
    statusListeners.emit("connecting");

    ws.onopen = () => {
      if (socket !== ws) return;
      samples = [];
      recordClientEvent("socket_open");
      statusListeners.emit("open");
      ping();
      pingTimer = setInterval(ping, pingIntervalMs);
    };
    ws.onmessage = (event: MessageEvent) => {
      if (socket !== ws) return;
      handleData(event.data);
    };
    ws.onclose = (event: CloseEvent) => {
      if (socket !== ws) return;
      socket = null;
      stopPing();
      recordClientEvent("socket_closed", { code: event.code });
      statusListeners.emit("closed");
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
    disconnect() {
      wanted = false;
      if (reconnectTimer !== null) clearTimeout(reconnectTimer);
      reconnectTimer = null;
      stopPing();
      const ws = socket;
      socket = null;
      if (ws) {
        ws.onopen = ws.onmessage = ws.onclose = null;
        ws.close();
        recordClientEvent("socket_closed", { code: 1000 });
      }
      statusListeners.emit("closed");
    },
    onMessage: messageListeners.add,
    onStatus: statusListeners.add,
    onClockOffset: offsetListeners.add,
    send: sendRaw,
  };
}
