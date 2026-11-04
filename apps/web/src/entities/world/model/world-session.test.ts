import { fromBinary, ServerMessageSchema, toBinary, type ServerMessage, type ClientMessage } from "@loft/protocol";
import { describe, expect, it, vi } from "vitest";

import type { SocketClient, SocketStatus } from "@/shared/api/realtime";
import { worldMessages as m } from "@/shared/api/mocks";

import { createWorld } from "./world";
import { bindWorldSession } from "./world-session";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

function fakeClient() {
  const status = new Set<(s: SocketStatus) => void>();
  const messages = new Set<(m: ServerMessage) => void>();
  const sent: ClientMessage[] = [];
  const client: Pick<SocketClient, "onStatus" | "onMessage" | "send"> = {
    onStatus: (h) => (status.add(h), () => status.delete(h)),
    onMessage: (h) => (messages.add(h), () => messages.delete(h)),
    send: (msg) => sent.push(msg),
  };
  return {
    client,
    sent,
    emitStatus: (s: SocketStatus) => status.forEach((h) => h(s)),
    // Through the wire format, like the real client.
    emit: (msg: ServerMessage) => messages.forEach((h) => h(fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, msg)))),
    listeners: () => status.size + messages.size,
  };
}

describe("bindWorldSession", () => {
  it("joins when the socket opens, applies messages, and re-joins after a reconnect", () => {
    const world = createWorld({ now: () => 0 });
    const socket = fakeClient();
    bindWorldSession(world, socket.client);

    socket.emitStatus("connecting");
    expect(socket.sent).toHaveLength(0);
    socket.emitStatus("open");
    expect(socket.sent.map((s) => s.body.case)).toEqual(["joinWorld"]);

    socket.emit(m.snapshot({ seq: 3, selfUserId: "u1", presences: [{ userId: "u1" }] }));
    expect(world.store.getState().status).toBe("joined");

    socket.emitStatus("closed");
    expect(world.store.getState().status).toBe("offline");
    socket.emitStatus("connecting");
    socket.emitStatus("open");
    expect(socket.sent.map((s) => s.body.case)).toEqual(["joinWorld", "joinWorld"]);
  });

  it("unbinds and resets the world", () => {
    const world = createWorld({ now: () => 0 });
    const socket = fakeClient();
    const unbind = bindWorldSession(world, socket.client);
    socket.emitStatus("open");
    socket.emit(m.snapshot({ seq: 3, selfUserId: "u1", presences: [{ userId: "u1" }] }));

    unbind();

    expect(socket.listeners()).toBe(0);
    expect(world.store.getState().status).toBe("offline");
    expect(world.store.getState().people).toEqual({});
  });
});
