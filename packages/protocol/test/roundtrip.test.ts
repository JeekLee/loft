import { describe, expect, it } from "vitest";
import { ServerMessageSchema, create, fromBinary, toBinary } from "../src/index";

describe("ServerMessage binary round-trip", () => {
  it("keeps a pong body and its int64 fields intact", () => {
    const original = create(ServerMessageSchema, {
      seq: 0n,
      body: { case: "pong", value: { clientSentAtMs: 100n, serverNowMs: 150n } },
    });

    const decoded = fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, original));

    expect(decoded.seq).toBe(0n);
    expect(decoded.body.case).toBe("pong");
    if (decoded.body.case !== "pong") throw new Error("expected pong body");
    expect(decoded.body.value.clientSentAtMs).toBe(100n);
    expect(decoded.body.value.serverNowMs).toBe(150n);
  });
});
