import { describe, expect, it } from "vitest";
import { Facing, ClientMessageSchema, ServerMessageSchema, PerformStateSchema, create, fromBinary, toBinary } from "../src/index";

describe("perform protocol", () => {
  it("round trips direct stage moves with signed coordinates and facing at server tag 121", () => {
    const message = create(ServerMessageSchema, { body: { case: "stageMove", value: { x: -240, y: 144, facing: Facing.LEFT } } });
    expect(fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, message))).toEqual(message);
    expect(message.body.case).toBe("stageMove");
    expect(message.seq).toBe(0n);
    expect(Array.from(toBinary(ServerMessageSchema, message).slice(0, 2))).toEqual([0xca, 0x07]);
  });
  it("round trips talkback holds and releases", () => {
    for (const holding of [true, false]) {
      const message = create(ClientMessageSchema, { body: { case: "talkbackHold", value: { holding } } });
      expect(fromBinary(ClientMessageSchema, toBinary(ClientMessageSchema, message))).toEqual(message);
      expect(Array.from(toBinary(ClientMessageSchema, message).slice(0, 2))).toEqual([0xc2, 0x07]);
    }
  });

  it("round trips talkback reception switches", () => {
    for (const enabled of [true, false]) {
      const message = create(ClientMessageSchema, { body: { case: "setTalkbackEnabled", value: { enabled } } });
      expect(fromBinary(ClientMessageSchema, toBinary(ClientMessageSchema, message))).toEqual(message);
      expect(Array.from(toBinary(ClientMessageSchema, message).slice(0, 2))).toEqual([0xca, 0x07]);
    }
  });

  it("round trips signed margins and unsigned chunk counts", () => {
    const message = create(ClientMessageSchema, {
      body: {
        case: "performMarginReport",
        value: { itemId: "item", chunks: 0xffffffff, lateChunks: 2, minMarginMs: -120, p01MarginMs: -30 },
      },
    });
    expect(fromBinary(ClientMessageSchema, toBinary(ClientMessageSchema, message))).toEqual(message);
    expect(Array.from(toBinary(ClientMessageSchema, message).slice(0, 2))).toEqual([0xd2, 0x07]);
  });

  it("round trips the full direct room stage and empty state", () => {
    for (const value of [
      {
        studioId: "studio",
        version: 1793836800000001n,
        itemId: "item",
        performerUserId: "u1",
        talkbackEnabled: true,
        talkbackUserIds: ["u2", "u3"],
        performerConnected: true,
      },
      { studioId: "studio", version: 1793836800000002n },
    ]) {
      const message = create(ServerMessageSchema, {
        scope: { worldId: "loft", studioId: "studio" },
        body: { case: "performState", value },
      });
      expect(fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, message))).toEqual(message);
      expect(message.seq).toBe(0n);
      expect(message.body.case).toBe("performState");
      if (message.body.case === "performState") expect(message.body.value).toEqual(create(PerformStateSchema, value));
    }
    expect(create(PerformStateSchema).talkbackUserIds).toEqual([]);
  });
});
