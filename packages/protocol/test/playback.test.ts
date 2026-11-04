import type { DescMessage } from "@bufbuild/protobuf";
import { describe, expect, it } from "vitest";
import {
  ClientMessageSchema,
  LyricsKind,
  PlaybackSource,
  PlaybackStateSchema,
  ServerMessageSchema,
  create,
  fromBinary,
  toBinary,
} from "../src/index";

const hex = (bytes: Uint8Array) => Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");

const studioScope = { worldId: "loft", studioId: "s1" };

const playing = () =>
  create(ServerMessageSchema, {
    seq: 0n,
    scope: studioScope,
    body: {
      case: "playbackState",
      value: {
        channelId: "studio:s1",
        version: 7n,
        nowPlaying: {
          item: {
            itemId: "i1",
            source: PlaybackSource.UPLOAD,
            sourceRef: "u1",
            title: "t",
            durationMs: 1000,
            addedByUserId: "a",
            addedByName: "b",
            perform: true,
            lyrics: LyricsKind.LRC,
            hasCover: true,
          },
          startedAtServerMs: 1234n,
          delayMs: 500,
        },
        upcoming: [
          {
            itemId: "i2",
            source: PlaybackSource.YOUTUBE,
            sourceRef: "v1",
            title: "y",
            durationMs: 2000,
            thumbnailUrl: "th",
            addedByUserId: "a",
            addedByName: "b",
          },
        ],
        listenerDelayMs: 450,
      },
    },
  });

describe("playback messages round-trip (M5 P1)", () => {
  it("keeps every PlaybackState field", () => {
    const original = playing();

    const decoded = fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, original));

    expect(decoded).toEqual(original);
    expect(decoded.body.case).toBe("playbackState");
  });

  it("decodes an idle channel (no now_playing, empty queue) as missing / empty", () => {
    const original = create(PlaybackStateSchema, { channelId: "hall", version: 1n, listenerDelayMs: 500 });

    const decoded = fromBinary(PlaybackStateSchema, toBinary(PlaybackStateSchema, original));

    expect(decoded.nowPlaying).toBeUndefined();
    expect(decoded.upcoming).toEqual([]);
    expect(decoded.version).toBe(1n);
  });

  it("round-trips RequestPlayback", () => {
    const original = create(ClientMessageSchema, { body: { case: "requestPlayback", value: {} } });

    const decoded = fromBinary(ClientMessageSchema, toBinary(ClientMessageSchema, original));

    expect(decoded.body.case).toBe("requestPlayback");
  });

  it("never carries a media URL (Ruling R9): the only URL field is the public thumbnail_url", () => {
    const urlFields: string[] = [];
    const visit = (desc: DescMessage, seen: Set<string>) => {
      if (seen.has(desc.typeName)) return;
      seen.add(desc.typeName);
      for (const field of desc.fields) {
        if (/url|uri|link|href/i.test(field.name)) urlFields.push(`${desc.typeName}.${field.name}`);
        if (field.message) visit(field.message, seen);
      }
    };
    visit(PlaybackStateSchema, new Set());

    expect(urlFields).toEqual(["loft.v1.PlaybackItem.thumbnail_url"]);
  });
});

describe("playback wire bytes (pinned with the Java PlaybackProtocolRoundTripTest)", () => {
  it("encodes RequestPlayback as oneof field 90", () => {
    const message = create(ClientMessageSchema, { body: { case: "requestPlayback", value: {} } });

    // request_playback=90 (tag d205) len 0
    expect(hex(toBinary(ClientMessageSchema, message))).toBe("d20500");
  });

  it("encodes a direct PlaybackState to the golden bytes", () => {
    expect(hex(toBinary(ServerMessageSchema, playing()))).toBe(PLAYBACK_STATE_GOLDEN);
  });
});

// seq 0 omitted | scope=2 {world_id=1 "loft", studio_id=2 "s1"} | playback_state=90 (tag d205) len 82 {
//   channel_id=1 "studio:s1", version=2 7,
//   now_playing=3 len 36 { item=1 len 28 {item_id "i1", source UPLOAD, source_ref "u1", title "t", duration_ms 1000,
//     added_by_user_id "a", added_by_name "b", perform true, lyrics LRC, has_cover true}, started_at_server_ms=2 1234, delay_ms=3 500 },
//   upcoming=4 len 26 {item_id "i2", source YOUTUBE, source_ref "v1", title "y", duration_ms 2000, thumbnail_url "th",
//     added_by_user_id "a", added_by_name "b"},
//   listener_delay_ms=5 450 }
const PLAYBACK_STATE_GOLDEN =
  "120a" + "0a046c6f6674" + "12027331" +
  "d20552" +
  "0a09" + "73747564696f3a7331" + "1007" +
  "1a24" + "0a1c" + "0a026931" + "1002" + "1a027531" + "220174" + "28e807" + "3a0161" + "420162" + "4801" + "5003" + "5801" +
  "10d209" + "18f403" +
  "221a" + "0a026932" + "1001" + "1a027631" + "220179" + "28d00f" + "32027468" + "3a0161" + "420162" +
  "28c203";
