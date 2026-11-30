import {
  ClientMessageSchema,
  create,
  fromBinary,
  ServerMessageSchema,
  toBinary,
  type ServerMessage,
} from "@loft/protocol";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { recordClientEvent } from "@/shared/lib/telemetry";

import { nextReconnectDelay } from "./backoff";
import {
  CLOCK_BURST_GAP_MS,
  CLOCK_BURST_PINGS,
  createSocketClient,
  HIDDEN_PONG_TIMEOUT_MS,
  REPLACED_CLOSE_CODE,
  type SocketRejection,
  type SocketStatus,
  UNAUTHENTICATED_CLOSE_CODE,
} from "./socket-client";

const renew = vi.hoisted(() => vi.fn<() => Promise<void>>());
vi.mock("@/shared/api/http", () => ({ authCoordinator: () => ({ renew }) }));

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

/** Minimal stand-in for the browser WebSocket; tests drive its lifecycle by hand. */
class FakeWebSocket {
  static readonly CONNECTING = 0;
  static readonly OPEN = 1;
  static readonly CLOSING = 2;
  static readonly CLOSED = 3;
  static instances: FakeWebSocket[] = [];

  readyState = FakeWebSocket.CONNECTING;
  binaryType = "blob";
  readonly sent: Uint8Array[] = [];
  onopen: ((ev: Event) => void) | null = null;
  onclose: ((ev: CloseEvent) => void) | null = null;
  onerror: ((ev: Event) => void) | null = null;
  onmessage: ((ev: MessageEvent) => void) | null = null;

  constructor(readonly url: string) {
    FakeWebSocket.instances.push(this);
  }

  send(data: Uint8Array) {
    this.sent.push(data);
  }

  close = vi.fn((code = 1000) => {
    if (this.readyState === FakeWebSocket.CLOSED) return;
    this.readyState = FakeWebSocket.CLOSED;
    this.onclose?.({ code } as CloseEvent);
  });

  // test helpers
  open() {
    this.readyState = FakeWebSocket.OPEN;
    this.onopen?.({} as Event);
  }

  fail() {
    this.readyState = FakeWebSocket.CLOSED;
    this.onerror?.({} as Event);
    this.onclose?.({ code: 1006 } as CloseEvent);
  }

  serverClose(code: number) {
    this.readyState = FakeWebSocket.CLOSED;
    this.onclose?.({ code } as CloseEvent);
  }

  receive(data: ArrayBuffer | string) {
    this.onmessage?.({ data } as MessageEvent);
  }

  sentPings() {
    return this.sent
      .map((bytes) => fromBinary(ClientMessageSchema, bytes))
      .filter((m) => m.body.case === "ping")
      .map((m) => (m.body.case === "ping" ? m.body.value.clientSentAtMs : 0n));
  }
}

const toArrayBuffer = (bytes: Uint8Array): ArrayBuffer =>
  bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer;

const serverBytes = (message: ServerMessage) => toArrayBuffer(toBinary(ServerMessageSchema, message));

const pong = (clientSentAtMs: number, serverNowMs: number) =>
  serverBytes(
    create(ServerMessageSchema, {
      seq: 0n,
      body: {
        case: "pong",
        value: { clientSentAtMs: BigInt(clientSentAtMs), serverNowMs: BigInt(serverNowMs) },
      },
    }),
  );

const latest = () => {
  const ws = FakeWebSocket.instances.at(-1);
  if (!ws) throw new Error("no socket created");
  return ws;
};

describe("createSocketClient", () => {
  let clock: number;
  const setup = (random: () => number = () => 0) => {
    const client = createSocketClient({
      url: "ws://test/ws",
      now: () => clock,
      random,
      WebSocketImpl: FakeWebSocket as unknown as typeof WebSocket,
      pingIntervalMs: 5000,
    });
    const statuses: SocketStatus[] = [];
    client.onStatus((s) => statuses.push(s));
    return { client, statuses };
  };

  beforeEach(() => {
    vi.useFakeTimers();
    vi.stubGlobal("document", Object.assign(new EventTarget(), { visibilityState: "visible" }));
    clock = 1_000;
    FakeWebSocket.instances = [];
    vi.mocked(recordClientEvent).mockClear();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  it("opens a binary socket to the url and reports connecting then open", () => {
    const { client, statuses } = setup();

    client.connect();
    expect(latest().url).toBe("ws://test/ws");
    expect(latest().binaryType).toBe("arraybuffer");
    latest().open();

    expect(statuses).toEqual(["connecting", "open"]);
  });

  it("sends a Ping with now() on open, a burst of 4 more 250 ms apart (ruling R38), then one every ping interval", () => {
    const { client } = setup();
    client.connect();
    latest().open();

    expect(latest().sentPings()).toEqual([1_000n]);
    for (let i = 1; i <= CLOCK_BURST_PINGS; i += 1) {
      clock += CLOCK_BURST_GAP_MS;
      vi.advanceTimersByTime(CLOCK_BURST_GAP_MS);
    }
    expect(latest().sentPings()).toEqual([1_000n, 1_250n, 1_500n, 1_750n, 2_000n]);

    clock = 6_000;
    vi.advanceTimersByTime(5000 - CLOCK_BURST_PINGS * CLOCK_BURST_GAP_MS);
    expect(latest().sentPings()).toEqual([1_000n, 1_250n, 1_500n, 1_750n, 2_000n, 6_000n]);
  });

  it("the burst's small-RTT sample wins over a slow first Pong (ruling R38, KI-037)", () => {
    const { client } = setup();
    const offsets: number[] = [];
    client.onClockOffset((o) => offsets.push(o));
    client.connect();
    latest().open();

    // The page was busy loading: the first Pong is handled 380 ms after the Ping (server at 1_010 → offset off by 180).
    clock = 1_380;
    latest().receive(pong(1_000, 1_010));
    // A burst Ping at 1_380 + … is answered within 4 ms; the server clock equals the client's here.
    clock = 1_500;
    vi.advanceTimersByTime(250);
    const sent = Number(latest().sentPings().at(-1));
    clock = sent + 4;
    latest().receive(pong(sent, sent + 2));

    expect(offsets).toEqual([-180, 0]);
  });

  it("burst Pings do not count toward the Pong watchdog, and closing the socket stops the burst", () => {
    const { client, statuses } = setup();
    client.connect();
    const ws = latest();
    ws.open();
    clock += 5000;
    vi.advanceTimersByTime(5000); // the burst and one interval Ping, nothing answered
    expect(statuses.at(-1)).toBe("open");
    expect(ws.sentPings()).toHaveLength(CLOCK_BURST_PINGS + 2);

    client.disconnect();
    expect(FakeWebSocket.instances.at(-1)?.close).toHaveBeenCalledWith(4000, "leaving");
    client.connect();
    const next = latest();
    next.open();
    next.serverClose(1006);
    vi.advanceTimersByTime(CLOCK_BURST_PINGS * CLOCK_BURST_GAP_MS);
    expect(next.sentPings()).toHaveLength(1);
  });

  it("estimates the clock offset from Pong replies and notifies listeners", () => {
    const { client } = setup();
    const offsets: number[] = [];
    client.onClockOffset((o) => offsets.push(o));
    client.connect();
    latest().open();

    // sent at 1000, received at 1040 (RTT 40), server said 6020 → 6020 - (1000 + 20) = 5000
    clock = 1_040;
    latest().receive(pong(1_000, 6_020));

    expect(offsets).toEqual([5000]);
  });

  it("delivers decoded server messages to message listeners", () => {
    const { client } = setup();
    const received: ServerMessage[] = [];
    client.onMessage((m) => received.push(m));
    client.connect();
    latest().open();

    latest().receive(
      serverBytes(create(ServerMessageSchema, { body: { case: "error", value: { code: "COM-400", message: "x" } } })),
    );

    expect(received).toHaveLength(1);
    expect(received[0]?.body.case).toBe("error");
  });

  it.each([1008, 1013])(
    "keeps backing off when the server keeps closing with %i, even though each socket got a Pong (R34)",
    (code) => {
      const { client } = setup(() => 0);
      client.connect();
      const delays: number[] = [];
      for (let round = 0; round < 4; round += 1) {
        latest().open();
        clock += 100;
        latest().receive(pong(clock - 100, clock));
        clock += 3_000; // flooding until the server closes the socket
        const before = FakeWebSocket.instances.length;
        latest().serverClose(code);
        let waited = 0;
        while (FakeWebSocket.instances.length === before) {
          vi.advanceTimersByTime(1);
          waited += 1;
        }
        clock += waited;
        delays.push(waited);
      }

      expect(delays).toEqual([0, 1, 2, 3].map((attempt) => nextReconnectDelay(attempt, () => 0)));
      expect(recordClientEvent).toHaveBeenCalledWith("socket_policy_closed", { code });
    },
  );

  it("lets a Pong reset the backoff again once the hold after a policy close has passed", () => {
    const { client } = setup(() => 0);
    client.connect();
    latest().open();
    latest().serverClose(1008);
    vi.advanceTimersByTime(nextReconnectDelay(0, () => 0));
    latest().open();
    clock += 61_000;
    latest().receive(pong(clock, clock));
    const before = FakeWebSocket.instances.length;

    latest().fail();
    vi.advanceTimersByTime(nextReconnectDelay(0, () => 0));

    expect(FakeWebSocket.instances.length).toBe(before + 1);
  });

  it("reconnects after nextReconnectDelay(0) when the socket closes", () => {
    const { client, statuses } = setup(() => 0);
    client.connect();
    latest().open();

    latest().fail();
    expect(statuses.at(-1)).toBe("closed");
    expect(FakeWebSocket.instances).toHaveLength(1);

    vi.advanceTimersByTime(nextReconnectDelay(0, () => 0) - 1);
    expect(FakeWebSocket.instances).toHaveLength(1);
    vi.advanceTimersByTime(1);
    expect(FakeWebSocket.instances).toHaveLength(2);
    expect(statuses.at(-1)).toBe("connecting");
  });

  it("backs off exponentially and resets the attempt to 0 after the first Pong (Review Focus 5)", () => {
    const { client } = setup(() => 1);
    client.connect();

    // two failures in a row: delays for attempt 0 (500ms) and attempt 1 (1000ms)
    latest().fail();
    vi.advanceTimersByTime(nextReconnectDelay(0, () => 1));
    expect(FakeWebSocket.instances).toHaveLength(2);

    latest().fail();
    vi.advanceTimersByTime(nextReconnectDelay(1, () => 1) - 1);
    expect(FakeWebSocket.instances).toHaveLength(2);
    vi.advanceTimersByTime(1);
    expect(FakeWebSocket.instances).toHaveLength(3);

    // a Pong proves the connection works: the next drop waits only the attempt-0 delay again
    latest().open();
    latest().receive(pong(1_000, 1_000));
    latest().fail();
    vi.advanceTimersByTime(nextReconnectDelay(0, () => 1));
    expect(FakeWebSocket.instances).toHaveLength(4);
  });

  it("keeps backing off when the server accepts and then closes before any Pong", () => {
    const { client } = setup(() => 1);
    client.connect();

    // attempt 0 → 500ms, attempt 1 → 1000ms, attempt 2 → 2000ms: open alone does not reset
    for (let attempt = 0; attempt < 3; attempt++) {
      latest().open();
      latest().fail();
      const before = FakeWebSocket.instances.length;
      vi.advanceTimersByTime(nextReconnectDelay(attempt, () => 1) - 1);
      expect(FakeWebSocket.instances).toHaveLength(before);
      vi.advanceTimersByTime(1);
      expect(FakeWebSocket.instances).toHaveLength(before + 1);
    }
  });

  it("caps the reconnect delay at 30s after many failures (Review Focus 5)", () => {
    const { client } = setup(() => 1);
    client.connect();

    for (let attempt = 0; attempt < 12; attempt++) {
      latest().fail();
      vi.advanceTimersByTime(nextReconnectDelay(attempt, () => 1));
    }
    const before = FakeWebSocket.instances.length;
    latest().fail();
    vi.advanceTimersByTime(30_000 - 1);
    expect(FakeWebSocket.instances).toHaveLength(before);
    vi.advanceTimersByTime(1);
    expect(FakeWebSocket.instances).toHaveLength(before + 1);
  });

  it("4410 waits for shared renewal then reconnects without a hard rejection", async () => {
    let complete!: () => void;
    renew.mockImplementationOnce(() => new Promise<void>(resolve => { complete = resolve; }));
    const { client } = setup(() => 0);
    const rejected = vi.fn();
    client.onRejected(rejected);
    client.connect(); latest().open(); latest().receive(pong(1_000, 1_000));
    latest().serverClose(4410);
    vi.advanceTimersByTime(10_000);
    expect(FakeWebSocket.instances).toHaveLength(1);
    complete(); await Promise.resolve(); await Promise.resolve();
    vi.advanceTimersByTime(10_000);
    expect(renew).toHaveBeenCalled();
    expect(FakeWebSocket.instances).toHaveLength(2);
    expect(rejected).not.toHaveBeenCalled();
    client.disconnect();
  });

  it("does not reconnect after the server closes with 4401 and reports unauthenticated", () => {
    const { client, statuses } = setup(() => 0);
    const rejections: SocketRejection[] = [];
    client.onRejected((r) => rejections.push(r));
    client.connect();
    latest().open();
    latest().receive(pong(1_000, 1_000));

    latest().serverClose(UNAUTHENTICATED_CLOSE_CODE);
    vi.advanceTimersByTime(60_000);

    expect(UNAUTHENTICATED_CLOSE_CODE).toBe(4401);
    expect(rejections).toEqual(["unauthenticated"]);
    expect(FakeWebSocket.instances).toHaveLength(1);
    expect(statuses.at(-1)).toBe("closed");
    expect(recordClientEvent).toHaveBeenCalledWith("socket_unauthenticated", { code: 4401 });
  });

  it("does not reconnect after the server closes with 4409 (another tab took over) and reports replaced", () => {
    const { client, statuses } = setup(() => 0);
    const rejections: SocketRejection[] = [];
    client.onRejected((r) => rejections.push(r));
    client.connect();
    latest().open();
    latest().receive(pong(1_000, 1_000));

    latest().serverClose(REPLACED_CLOSE_CODE);
    vi.advanceTimersByTime(60_000);

    // Reconnecting would close the other tab with 4409 in turn, forever.
    expect(REPLACED_CLOSE_CODE).toBe(4409);
    expect(rejections).toEqual(["replaced"]);
    expect(FakeWebSocket.instances).toHaveLength(1);
    expect(statuses.at(-1)).toBe("closed");
    expect(recordClientEvent).toHaveBeenCalledWith("socket_replaced", { code: 4409 });
  });

  it("can connect again after an unauthenticated close", () => {
    const { client } = setup(() => 0);
    client.connect();
    latest().open();
    latest().serverClose(UNAUTHENTICATED_CLOSE_CODE);

    client.connect();

    expect(FakeWebSocket.instances).toHaveLength(2);
  });

  it("resume() after a 4401 goes through the backoff and keeps growing it (review U5 N1)", () => {
    const { client } = setup(() => 1);
    client.connect();

    // two rounds of: open, 4401 before any Pong, resume → waits the attempt-0 then the attempt-1 delay
    for (let attempt = 0; attempt < 2; attempt++) {
      latest().open();
      latest().serverClose(UNAUTHENTICATED_CLOSE_CODE);
      const before = FakeWebSocket.instances.length;
      client.resume();
      vi.advanceTimersByTime(nextReconnectDelay(attempt, () => 1) - 1);
      expect(FakeWebSocket.instances).toHaveLength(before);
      vi.advanceTimersByTime(1);
      expect(FakeWebSocket.instances).toHaveLength(before + 1);
    }
  });

  it("resume() does nothing while the client is connected or reconnecting", () => {
    const { client } = setup(() => 0);
    client.connect();
    const ws = latest();
    ws.open();

    client.resume();
    for (let i = 0; i < 12; i += 1) {
      ws.receive(pong(clock, clock)); // a live server, so the Pong watchdog keeps the socket
      clock += 5000;
      vi.advanceTimersByTime(5000);
    }

    expect(FakeWebSocket.instances).toHaveLength(1);
  });

  it("reports a handshake failure (closed before open) and keeps backing off", () => {
    const { client } = setup(() => 0);
    const rejections: SocketRejection[] = [];
    client.onRejected((r) => rejections.push(r));
    client.connect();

    latest().fail();
    vi.advanceTimersByTime(nextReconnectDelay(0, () => 0));

    expect(rejections).toEqual(["handshake_failed"]);
    expect(FakeWebSocket.instances).toHaveLength(2);
  });

  it("does not report a rejection when an open socket drops", () => {
    const { client } = setup(() => 0);
    const rejections: SocketRejection[] = [];
    client.onRejected((r) => rejections.push(r));
    client.connect();
    latest().open();

    latest().fail();

    expect(rejections).toEqual([]);
  });

  it("ignores undecodable bytes without throwing and records message_decode_failed (Review Focus 2)", () => {
    const { client, statuses } = setup();
    const received: ServerMessage[] = [];
    client.onMessage((m) => received.push(m));
    client.connect();
    latest().open();

    expect(() => latest().receive(new Uint8Array([0xff, 0xff, 0xff, 0xff]).buffer)).not.toThrow();

    expect(recordClientEvent).toHaveBeenCalledWith("message_decode_failed", expect.any(Object));
    expect(received).toEqual([]);
    expect(statuses.at(-1)).toBe("open");
  });

  it("ignores text frames and unknown message kinds as decode failures (Review Focus 2)", () => {
    const { client } = setup();
    const received: ServerMessage[] = [];
    client.onMessage((m) => received.push(m));
    client.connect();
    latest().open();

    latest().receive("not binary");
    // field 99 is not a known ServerMessage body → body.case is undefined
    latest().receive(new Uint8Array([0x9a, 0x06, 0x00]).buffer);

    expect(vi.mocked(recordClientEvent).mock.calls.filter(([name]) => name === "message_decode_failed")).toHaveLength(
      2,
    );
    expect(received).toEqual([]);
  });

  it("keeps notifying other listeners when one throws, and records listener_failed", () => {
    const { client, statuses } = setup();
    const received: ServerMessage[] = [];
    client.onMessage(() => {
      throw new Error("bad subscriber");
    });
    client.onMessage((m) => received.push(m));
    client.onStatus(() => {
      throw new Error("bad status subscriber");
    });
    client.connect();

    expect(() => latest().open()).not.toThrow();
    expect(() => latest().receive(pong(1_000, 2_000))).not.toThrow();

    expect(statuses).toEqual(["connecting", "open"]);
    expect(received).toHaveLength(1);
    expect(recordClientEvent).toHaveBeenCalledWith("listener_failed", expect.objectContaining({ channel: "message" }));
    expect(recordClientEvent).toHaveBeenCalledWith("listener_failed", expect.objectContaining({ channel: "status" }));
  });

  describe("Pong watchdog (M3 final review M1, KI-024)", () => {
    const tick = () => {
      clock += 5000;
      vi.advanceTimersByTime(5000);
      vi.advanceTimersByTime(1);
    };

    const visibility = (state: DocumentVisibilityState) => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: state });
      document.dispatchEvent(new Event("visibilitychange"));
    };

    afterEach(() => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: "visible" });
    });

    it("requires 45 seconds since open and an awake probe before closing once", () => {
      visibility("hidden");
      const { client, statuses } = setup();
      client.connect();
      const ws = latest();
      ws.open();
      for (let i = 0; i < HIDDEN_PONG_TIMEOUT_MS / 5000 - 1; i += 1) tick();
      expect(ws.close).not.toHaveBeenCalled();
      tick(); // threshold reached: send the probe instead of closing
      expect(ws.close).not.toHaveBeenCalled();
      tick(); // five seconds awake with no probe response
      expect(ws.close).toHaveBeenCalledTimes(1);
      expect(statuses.at(-1)).toBe("closed");
      expect(recordClientEvent).toHaveBeenCalledWith("socket_pong_timeout", expect.objectContaining({ hidden: true }));
      client.disconnect();
    });

    it("keeps the 45 s threshold and awake-probe grace with hidden elapsed time", () => {
      visibility("hidden");
      const { client } = setup(); client.connect(); const ws = latest(); ws.open();
      const second = () => { clock += 1000; vi.advanceTimersByTime(1000); };
      for (let i = 0; i < 45; i++) second();
      expect(ws.close).not.toHaveBeenCalled(); // fresh probe, never evidence from a frozen page
      for (let i = 0; i < 4; i++) second();
      expect(ws.close).not.toHaveBeenCalled();
      second(); vi.advanceTimersByTime(1);
      expect(ws.close).toHaveBeenCalledOnce(); client.disconnect();
    });

    it("measures hidden liveness from the latest Pong", () => {
      visibility("hidden");
      const { client } = setup();
      client.connect();
      const ws = latest();
      ws.open();
      for (let i = 0; i < 7; i += 1) tick();
      ws.receive(pong(clock, clock));
      for (let i = 0; i < HIDDEN_PONG_TIMEOUT_MS / 5000 - 1; i += 1) tick();
      expect(ws.close).not.toHaveBeenCalled();
      tick(); // threshold reached: send the probe instead of closing
      expect(ws.close).not.toHaveBeenCalled();
      tick(); // five seconds awake with no probe response
      expect(ws.close).toHaveBeenCalledTimes(1);
      client.disconnect();
    });

    it.each(["visible", "hidden"] as const)("lets a queued Pong rescue a %s socket after the tick", (state) => {
      visibility(state);
      const { client } = setup();
      client.connect();
      const ws = latest();
      ws.open();
      if (state === "visible") tick();
      else clock += 40_000;
      setTimeout(() => ws.receive(pong(clock, clock)), 5000);
      tick();
      vi.advanceTimersByTime(1);
      expect(ws.close).not.toHaveBeenCalled();
      client.disconnect();
    });

    it("discards stale evidence after every frozen tick and allows a network Pong to arrive later", () => {
      visibility("hidden");
      const { client } = setup();
      client.connect();
      const ws = latest();
      ws.open();
      clock += 60_000;
      vi.advanceTimersByTime(5000);
      vi.advanceTimersByTime(1);
      expect(ws.close).not.toHaveBeenCalled();
      expect(ws.sentPings().at(-1)).toBe(BigInt(clock));
      // Still frozen: the previous probe did not get five seconds of awake time.
      clock += 60_000;
      vi.advanceTimersByTime(5000);
      vi.advanceTimersByTime(1);
      expect(ws.close).not.toHaveBeenCalled();
      ws.receive(pong(clock, clock));
      for (let i = 0; i < 8; i += 1) tick();
      expect(ws.close).not.toHaveBeenCalled();
      tick(); // age threshold, fresh probe
      expect(ws.close).not.toHaveBeenCalled();
      tick();
      expect(ws.close).toHaveBeenCalledTimes(1);
      client.disconnect();
    });

    it("a Pong clears a pending hidden probe and restarts its age threshold", () => {
      visibility("hidden");
      const { client } = setup();
      client.connect();
      const ws = latest();
      ws.open();
      for (let i = 0; i < 9; i += 1) tick();
      expect(ws.close).not.toHaveBeenCalled();
      ws.receive(pong(clock, clock));
      for (let i = 0; i < 9; i += 1) tick();
      expect(ws.close).not.toHaveBeenCalled();
      tick();
      expect(ws.close).toHaveBeenCalledTimes(1);
      client.disconnect();
    });

    it("resets unanswered Pings and sends immediately on becoming visible", () => {
      visibility("hidden");
      const { client } = setup();
      client.connect();
      const ws = latest();
      ws.open();
      for (let i = 0; i < 6; i += 1) tick();
      const sent = ws.sentPings().length;
      visibility("visible");
      expect(ws.sentPings()).toHaveLength(sent + 1);
      tick();
      vi.advanceTimersByTime(1);
      expect(ws.close).not.toHaveBeenCalled();
      tick();
      vi.advanceTimersByTime(1);
      expect(ws.close).toHaveBeenCalledTimes(1);
      client.disconnect();
    });

    it("closes a socket whose Pongs stopped, reports closed and reconnects (half-open TCP)", () => {
      const { client, statuses } = setup();
      const rejected: SocketRejection[] = [];
      client.onRejected((r) => rejected.push(r));
      client.connect();
      const ws = latest();
      ws.open();
      ws.receive(pong(1_000, 1_000)); // the first Ping is answered, then the network goes silent

      tick(); // 2nd Ping, unanswered
      tick(); // 3rd Ping, one interval without an answer
      expect(statuses).toEqual(["connecting", "open"]);
      tick(); // two intervals without an answer: the socket is dead

      expect(statuses).toEqual(["connecting", "open", "closed"]);
      expect(ws.readyState).toBe(FakeWebSocket.CLOSED);
      expect(rejected).toEqual([]); // it had opened: not a handshake failure
      expect(recordClientEvent).toHaveBeenCalledWith("socket_pong_timeout", { unanswered: 2 });

      // A late frame from the old socket is ignored, and the client reconnects with its normal backoff.
      ws.receive(pong(6_000, 6_000));
      vi.advanceTimersByTime(nextReconnectDelay(0, () => 0));
      expect(FakeWebSocket.instances).toHaveLength(2);
      expect(statuses.at(-1)).toBe("connecting");
    });

    it("closes a socket that opened but never answered a Ping", () => {
      const { client, statuses } = setup();
      client.connect();
      latest().open();

      tick();
      expect(statuses.at(-1)).toBe("open");
      tick();
      expect(statuses.at(-1)).toBe("closed");
    });

    it("keeps a socket whose Pongs arrive, however late within an interval", () => {
      const { client, statuses } = setup();
      client.connect();
      const ws = latest();
      ws.open();

      for (let i = 0; i < 10; i += 1) {
        tick();
        ws.receive(pong(clock, clock)); // answered just before the next tick
      }
      expect(statuses).toEqual(["connecting", "open"]);
    });

    it("does not count time the timer did not run (a throttled background tab is not a dead socket)", () => {
      const { client, statuses } = setup();
      client.connect();
      const ws = latest();
      ws.open();
      ws.receive(pong(1_000, 1_000));

      // The browser delays the interval by a minute; the Ping it then sends is answered before the next tick.
      clock += 60_000;
      vi.advanceTimersByTime(5000);
      ws.receive(pong(clock, clock));
      tick();
      expect(statuses).toEqual(["connecting", "open"]);
    });
  });

  it("stops pinging and does not reconnect after disconnect()", () => {
    const { client, statuses } = setup();
    client.connect();
    latest().open();

    client.disconnect();
    vi.advanceTimersByTime(60_000);

    expect(FakeWebSocket.instances).toHaveLength(1);
    expect(latest().sentPings()).toHaveLength(1);
    expect(statuses.at(-1)).toBe("closed");
  });

  it("encodes messages passed to send() as binary ClientMessage frames", () => {
    const { client } = setup();
    client.connect();
    latest().open();

    client.send(create(ClientMessageSchema, { body: { case: "ping", value: { clientSentAtMs: 7n } } }));

    expect(latest().sentPings()).toContain(7n);
  });

  it("stops notifying a listener after it unsubscribes", () => {
    const { client } = setup();
    const statuses: SocketStatus[] = [];
    const off = client.onStatus((s) => statuses.push(s));
    off();

    client.connect();

    expect(statuses).toEqual([]);
  });
});
