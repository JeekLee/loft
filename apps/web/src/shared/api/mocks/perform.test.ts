import { create, ClientMessageSchema, type ServerMessage } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { createPerformMock, performStateMessage } from "./perform";
import { createMockWorld } from "./world";

it("pushes versioned full states including empty, clears holders on disable, and uses seq 0", () => {
  const mock = createPerformMock();
  const out: string[] = [];
  mock.onChange((id) => out.push(id));
  mock.setStage("room", "song", "a");
  const first = mock.read("room");
  mock.hold("room", "b", true);
  expect(mock.read("room").talkbackUserIds).toEqual(["b"]);
  mock.setEnabled("room", "b", false);
  expect(mock.read("room").talkbackEnabled).toBe(true);
  mock.setEnabled("room", "a", false);
  expect(mock.read("room").talkbackUserIds).toEqual([]);
  mock.setStage("room", "", "");
  expect(mock.read("room").version).toBeGreaterThan(first.version);
  expect(mock.read("room").itemId).toBe("");
  expect(out).toHaveLength(4);
  expect(performStateMessage(first, "world")).toMatchObject({
    seq: 0n,
    scope: { studioId: "room" },
    body: { case: "performState" },
  });
});

describe("empty room", () => {
  it("provides an explicit empty state", () => expect(createPerformMock().read("room").itemId).toBe(""));
});

it("pushes directly after StudioEntered, on stage changes and after a reconnect snapshot, scoped to this room", () => {
  const perform = createPerformMock();
  const world = createMockWorld({ self: { userId: "me", displayName: "Me", tag: "1234" }, now: () => 0, perform });
  const out: ServerMessage[] = [];
  world.onSend((message) => out.push(message));
  const send = (body: Parameters<typeof create<typeof ClientMessageSchema>>[1]) =>
    world.handle(create(ClientMessageSchema, body));
  send({ body: { case: "joinWorld", value: {} } });
  send({ body: { case: "move", value: { x: 112, y: 112 } } });
  send({ body: { case: "enterStudio", value: { studioId: "public-1" } } });
  const entry = out.findIndex((message) => message.body.case === "studioEntered");
  expect(out[entry + 1]?.body).toMatchObject({ case: "performState", value: { itemId: "" } });
  out.length = 0;
  perform.setStage("other", "foreign", "x");
  expect(out).toHaveLength(0);
  perform.setStage("public-1", "song", "me");
  expect(out.at(-1)?.seq).toBe(0n);
  expect(out.at(-1)?.body).toMatchObject({ case: "performState", value: { itemId: "song" } });
  send({ body: { case: "joinWorld", value: {} } });
  const snapshot = out.findIndex((message) => message.body.case === "snapshot");
  expect(out[snapshot + 1]?.body.case).toBe("performState");
  world.dispose();
  out.length = 0;
  perform.setStage("public-1", "", "");
  expect(out).toHaveLength(0);
});
