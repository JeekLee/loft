import { expect, it } from "vitest";
import { ServerMessageSchema, NeonSign, create, fromBinary, toBinary } from "../src/index";

it("pins StudioNeonChanged to field 240 and round trips scoped signs and snapshots", () => {
  const empty = create(ServerMessageSchema, { body: { case: "studioNeonChanged", value: {} } });
  expect(Array.from(toBinary(ServerMessageSchema, empty))).toEqual([0x82, 0x0f, 0]);
  for (const sign of [NeonSign.OFF, NeonSign.LISTEN, NeonSign.LIVE]) {
    const message = create(ServerMessageSchema, { seq: 17n, scope: { worldId: "loft", floorId: "1" },
      body: { case: "studioNeonChanged", value: { neon: { studioId: "public-1", sign } } } });
    expect(fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, message))).toEqual(message);
  }
  const baseline = create(ServerMessageSchema, { body: { case: "snapshot", value: {
    seq: 17n, neons: [{ studioId: "public-1", sign: NeonSign.LISTEN }],
  } } });
  expect(fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, baseline))).toEqual(baseline);
});
