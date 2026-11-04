import { ClientMessageSchema, create, type ServerMessage } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { createPlaybackMock } from "./playback";
import { createMockWorld } from "./world";

const self = { userId: "me", displayName: "루나", tag: "0427" };

function setup() {
  const playback = createPlaybackMock({ now: () => 0 });
  const world = createMockWorld({ self, now: () => 0, random: () => 0.5, playback });
  const out: ServerMessage[] = [];
  world.onSend((m) => out.push(m));
  const send = (body: Parameters<typeof create<typeof ClientMessageSchema>>[1]) => world.handle(create(ClientMessageSchema, body));
  const cases = () => out.map((m) => m.body.case);
  const states = () => out.flatMap((m) => (m.body.case === "playbackState" ? [m] : []));
  return { playback, world, out, send, cases, states };
}

describe("mock world playback push (M5, P1 PlaybackState)", () => {
  it("floor 1: the hall state right after the Snapshot, direct with the hall scope", () => {
    const { playback, send, cases, states } = setup();
    playback.seed("hall", [{ title: "홀 곡" }]);
    send({ body: { case: "joinWorld", value: {} } });
    const snapshotAt = cases().indexOf("snapshot");
    expect(cases()[snapshotAt + 1]).toBe("playbackState");
    const [message] = states();
    expect(message?.seq).toBe(0n);
    expect(message?.scope).toMatchObject({ floorId: "1", studioId: "" });
    expect(message?.body.case === "playbackState" && message.body.value.channelId).toBe("hall");
  });

  it("a change in my channel is pushed; another channel's is not", () => {
    const { playback, send, out, states } = setup();
    send({ body: { case: "joinWorld", value: {} } });
    out.length = 0;
    playback.seed("studio:public-1", [{}]);
    expect(states()).toHaveLength(0);
    playback.seed("hall", [{}]);
    expect(states()).toHaveLength(1);
  });

  it("dispose() drops the playback subscription (review M4)", () => {
    const { playback, world, send, out, states } = setup();
    send({ body: { case: "joinWorld", value: {} } });
    world.dispose();
    out.length = 0;
    playback.seed("hall", [{}]);
    expect(states()).toHaveLength(0);
  });

  it("RequestPlayback: my channel's state, or the EMPTY state on floor 2 (Ruling R19)", () => {
    const { send, out, states } = setup();
    send({ body: { case: "joinWorld", value: {} } });
    out.length = 0;
    send({ body: { case: "requestPlayback", value: {} } });
    expect(states().map((m) => m.body.case === "playbackState" && m.body.value.channelId)).toEqual(["hall"]);
    send({ body: { case: "useElevator", value: { floorId: "2" } } });
    out.length = 0;
    send({ body: { case: "requestPlayback", value: {} } });
    const [empty] = states();
    expect(empty?.scope).toBeUndefined();
    expect(empty?.body.case === "playbackState" && empty.body.value).toMatchObject({ channelId: "", version: 0n });
  });
});
