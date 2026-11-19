import { describe, expect, it } from "vitest";
import {
  ClientMessageSchema,
  ServerMessageSchema,
  create,
  fromBinary,
  toBinary,
} from "../src";

describe("gatherings", () => {
  it("round-trips the additive batched announcement hint", () => {
    const message = create(ServerMessageSchema, {
      body: { case: "studioAnnouncementsChanged", value: { studioIds: ["a", "b"] } },
    });
    const bytes = toBinary(ServerMessageSchema, message);
    expect(Array.from(bytes)).toEqual([0x92, 0x0f, 0x06, 0x12, 0x01, 0x61, 0x12, 0x01, 0x62]);
    expect(fromBinary(ServerMessageSchema, bytes)).toEqual(message);
    expect(message.seq).toBe(0n);
  });
  it("round-trips the studio announcement hint in field 242", () => {
    const message = create(ServerMessageSchema, {
      body: { case: "studioAnnouncementsChanged", value: { studioId: "s" } },
    });
    const bytes = toBinary(ServerMessageSchema, message);
    expect(Array.from(bytes)).toEqual([0x92, 0x0f, 0x03, 0x0a, 0x01, 0x73]);
    expect(fromBinary(ServerMessageSchema, bytes)).toEqual(message);
    expect(message.seq).toBe(0n);
  });
  it("round-trips the direct revision hint in field 241", () => {
    const message = create(ServerMessageSchema, {
      body: { case: "gatheringsChanged", value: { revision: 42n } },
    });
    const bytes = toBinary(ServerMessageSchema, message);
    expect(Array.from(bytes)).toEqual([0x8a, 0x0f, 0x02, 0x08, 0x2a]);
    expect(fromBinary(ServerMessageSchema, bytes)).toEqual(message);
    expect(message.seq).toBe(0n);
  });
  it("round-trips the visit target in client field 240", () => {
    const message = create(ClientMessageSchema, {
      body: { case: "visitGatheringStudio", value: { gatheringId: "g-1" } },
    });
    const bytes = toBinary(ClientMessageSchema, message);
    expect(Array.from(bytes)).toEqual([0x82, 0x0f, 0x05, 0x0a, 0x03, 0x67, 0x2d, 0x31]);
    expect(fromBinary(ClientMessageSchema, bytes)).toEqual(message);
  });
});
