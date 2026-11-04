import { describe, expect, it } from "vitest";
import { ServerMessageSchema, create, fromBinary, toBinary } from "../src/index";

const hex = (bytes: Uint8Array) => Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");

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

  it("keeps a non-zero seq, the scope and an error body (broadcast shape)", () => {
    const original = create(ServerMessageSchema, {
      seq: 42n,
      scope: { worldId: "w1", studioId: "s1" },
      body: { case: "error", value: { code: "COM-400", message: "bad" } },
    });

    const bytes = toBinary(ServerMessageSchema, original);
    const decoded = fromBinary(ServerMessageSchema, bytes);

    // Wire bytes fixed by the proto field numbers (the Java ProtocolRoundTripTest pins the same bytes):
    // seq=1 varint 42 | scope=2 {world_id=1 "w1", studio_id=2 "s1"} | error=11 {code=1, message=2}.
    expect(hex(bytes)).toBe("082a" + "1208" + "0a027731" + "12027331" + "5a0e" + "0a07434f4d2d343030" + "1203626164");
    expect(decoded.seq).toBe(42n);
    expect(decoded.scope?.worldId).toBe("w1");
    expect(decoded.scope?.studioId).toBe("s1");
    expect(decoded.body.case).toBe("error");
    if (decoded.body.case !== "error") throw new Error("expected error body");
    expect(decoded.body.value.code).toBe("COM-400");
    expect(decoded.body.value.message).toBe("bad");
  });

  it("keeps a seq above Number.MAX_SAFE_INTEGER exactly (uint64 as bigint)", () => {
    const seq = 2n ** 53n + 1n;
    const original = create(ServerMessageSchema, { seq, body: { case: "pong", value: {} } });

    const decoded = fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, original));

    expect(decoded.seq).toBe(seq);
  });
});
