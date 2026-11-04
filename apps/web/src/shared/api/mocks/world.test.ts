import { ClientMessageSchema, create, type ServerMessage } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { createMockWorld } from "./world";

const self = { userId: "me", displayName: "루나", tag: "0427" };

function setup(options: Partial<Parameters<typeof createMockWorld>[0]> = {}) {
  let t = 0;
  const world = createMockWorld({ self, now: () => t, random: () => 0.5, ...options });
  const out: ServerMessage[] = [];
  world.onSend((m) => out.push(m));
  const send = (body: Parameters<typeof create<typeof ClientMessageSchema>>[1]) =>
    world.handle(create(ClientMessageSchema, body));
  return { world, out, send, advance: (ms: number) => (t += ms) };
}

describe("mock world", () => {
  it("sequences the joiner's PresenceJoined before the Snapshot, which covers it (R16)", () => {
    const { out, send } = setup();
    send({ body: { case: "joinWorld", value: {} } });

    expect(out.map((m) => m.body.case)).toEqual(["presenceJoined", "snapshot"]);
    const [joined, snapshot] = out;
    expect(joined?.seq).toBe(1n);
    expect(snapshot?.seq).toBe(0n);
    expect(snapshot?.body.case === "snapshot" && snapshot.body.value.seq).toBe(1n);
    expect(snapshot?.scope).toMatchObject({ worldId: "loft", floorId: "1" });
  });

  it("echoes floor broadcasts to the sender and keeps the floor seq contiguous", () => {
    const { out, send } = setup();
    send({ body: { case: "joinWorld", value: {} } });
    send({ body: { case: "sendChat", value: { text: " 안녕 " } } });
    send({ body: { case: "sendEmote", value: { kind: 1 } } });

    const broadcasts = out.filter((m) => m.seq > 0n);
    expect(broadcasts.map((m) => m.seq)).toEqual([1n, 2n, 3n]);
    expect(out.at(-2)?.body).toMatchObject({ case: "chatBubble", value: { userId: "me", text: "안녕" } });
  });

  it("rejects invalid and too fast chat with WLD codes", () => {
    const { out, send, advance } = setup();
    send({ body: { case: "joinWorld", value: {} } });
    const say = (text: string) => send({ body: { case: "sendChat", value: { text } } });
    const lastError = () => {
      const last = out.at(-1);
      return last?.body.case === "error" ? last.body.value.code : null;
    };

    say("   ");
    expect(lastError()).toBe("WLD-003");
    say("가".repeat(81));
    expect(lastError()).toBe("WLD-003");
    say("하나");
    say("둘");
    say("셋");
    expect(lastError()).toBe("WLD-004");
    advance(1000);
    say("넷");
    expect(lastError()).toBeNull();
  });

  it("answers a full building with WLD-001", () => {
    const { out, send } = setup({ full: true });
    send({ body: { case: "joinWorld", value: {} } });
    expect(out.map((m) => (m.body.case === "error" ? m.body.value.code : m.body.case))).toEqual(["WLD-001"]);
  });

  it("sends the mover its new floor's PresenceJoined before FloorChanged, covered by its seq (R16)", () => {
    const { out, send } = setup();
    send({ body: { case: "joinWorld", value: {} } });
    out.length = 0;

    send({ body: { case: "useElevator", value: { floorId: "2" } } });

    expect(out.map((m) => m.body.case)).toEqual(["presenceJoined", "floorChanged"]);
    const [joined, changed] = out;
    expect(joined?.scope?.floorId).toBe("2");
    expect(changed?.body.case === "floorChanged" && changed.body.value.snapshot?.seq).toBe(joined?.seq);
  });
});
