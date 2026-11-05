import { describe, expect, it } from "vitest";
import { ServerMessageSchema, VoiceAudibleSetSchema, create, fromBinary, toBinary } from "../src/index";

const hex = (bytes: Uint8Array) => Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");

describe("voice server messages round-trip", () => {
  it("keeps every VoiceAudibleSet field", () => {
    const original = create(ServerMessageSchema, {
      seq: 0n,
      scope: { worldId: "loft", floorId: "1" },
      body: {
        case: "voiceAudibleSet",
        value: {
          version: 3n,
          audibleParticipantIds: ["u2", "u7"],
          allowedListenerIds: ["u7"],
          sameRoomParticipantIds: ["u7"],
          fullGainRadiusPx: 64,
          enterRadiusPx: 160,
          leaveRadiusPx: 192,
        },
      },
    });

    const decoded = fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, original));

    expect(decoded).toEqual(original);
    expect(decoded.body.case).toBe("voiceAudibleSet");
  });

  it("decodes an empty audible set (nobody in range) as empty lists, not missing", () => {
    const original = create(VoiceAudibleSetSchema, { version: 1n, fullGainRadiusPx: 64, enterRadiusPx: 160, leaveRadiusPx: 192 });

    const decoded = fromBinary(VoiceAudibleSetSchema, toBinary(VoiceAudibleSetSchema, original));

    expect(decoded.audibleParticipantIds).toEqual([]);
    expect(decoded.sameRoomParticipantIds).toEqual([]);
    expect(decoded.allowedListenerIds).toEqual([]);
    expect(decoded.version).toBe(1n);
  });
});

describe("voice wire bytes (pinned with the Java VoiceProtocolRoundTripTest)", () => {
  it("encodes a direct VoiceAudibleSet to the golden bytes", () => {
    const message = create(ServerMessageSchema, {
      seq: 0n,
      scope: { worldId: "loft", floorId: "1" },
      body: {
        case: "voiceAudibleSet",
        value: {
          version: 3n,
          audibleParticipantIds: ["u2"],
          allowedListenerIds: ["u2"],
          sameRoomParticipantIds: ["u2"],
          fullGainRadiusPx: 64,
          enterRadiusPx: 160,
          leaveRadiusPx: 192,
        },
      },
    });

    // seq 0 omitted | scope=2 {world_id=1 "loft", floor_id=3 "1"} |
    // voice_audible_set=40 (tag c202) len 22 {version=1 3, audible_participant_ids=2 "u2",
    // same_room_participant_ids=3 "u2" (subset of audible), full_gain_radius_px=4 64, enter_radius_px=5 160, leave_radius_px=6 192, allowed_listener_ids=7 "u2"}
    expect(hex(toBinary(ServerMessageSchema, message))).toBe(
      "1209" + "0a046c6f6674" + "1a0131" + "c20216" + "0803" + "12027532" + "1a027532" + "2040" + "28a001" + "30c001" + "3a027532",
    );
  });
});
