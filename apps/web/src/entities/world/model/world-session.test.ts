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
    expect(world.store.getState().status).toBe("idle");
    expect(world.store.getState().people).toEqual({});
  });
});

describe("friend visit reconnect lifecycle", () => {
  it.each(["awaiting reply", "awaiting password", "awaiting password reply"])("forgets %s, cancels its timer and never resends credentials", phase => {
    const timers = new Map<() => void, boolean>();
    const world = createWorld({ now: () => 0, schedule: callback => {
      timers.set(callback, true);
      return () => { timers.set(callback, false); };
    } });
    const socket = fakeClient();
    const off = bindWorldSession(world, socket.client);
    socket.emitStatus("open");
    socket.emit(m.snapshot({ seq: 1, selfUserId: "me", presences: [{ userId: "me" }] }));
    const target = { userId: "friend", owner: "민트", name: "작업실", floorNumber: 3 };
    world.visitFriendStudio(target);
    const visitTimer = [...timers.keys()].at(-1)!;
    if (phase !== "awaiting reply") socket.emit(m.error("STU-002"));
    if (phase === "awaiting password reply") world.visitFriendStudio(target, "never-resend-this");
    const passwordTimer = [...timers.keys()].at(-1)!;
    expect(world.store.getState().entry).not.toBeNull();
    socket.emitStatus("closed");
    expect(world.store.getState().entry).toBeNull();
    expect(timers.get(visitTimer)).toBe(false);
    expect(timers.get(passwordTimer)).toBe(false);
    socket.emitStatus("connecting"); socket.emitStatus("open");
    socket.emit(m.snapshot({ seq: 2, selfUserId: "me", presences: [{ userId: "me" }] }));
    const reconnected = socket.sent.length;
    // Even a cancelled callback that was already queued cannot resurrect the old entry or send anything.
    visitTimer(); passwordTimer();
    expect(world.store.getState().entry).toBeNull();
    expect(socket.sent.slice(reconnected)).toEqual([]);
    expect(socket.sent.filter(message => message.body.case === "visitFriendStudio")).toHaveLength(phase === "awaiting password reply" ? 2 : 1);
    expect(socket.sent.filter(message => message.body.case === "joinWorld")).toHaveLength(2);
    off();
  });
});
