import { DisconnectReason } from "livekit-client";
import { describe, expect, it } from "vitest";

import { toDisconnectReason, toMicResult } from "./livekit-room";

const domError = (name: string) => Object.assign(new Error(name), { name });

describe("toDisconnectReason", () => {
  it.each([
    [DisconnectReason.CLIENT_INITIATED, "client"],
    [DisconnectReason.DUPLICATE_IDENTITY, "duplicate_identity"],
    [DisconnectReason.PARTICIPANT_REMOVED, "removed"],
    [DisconnectReason.ROOM_DELETED, "removed"],
    [DisconnectReason.SERVER_SHUTDOWN, "transient"],
    [DisconnectReason.JOIN_FAILURE, "transient"],
    [undefined, "transient"],
  ])("%s → %s", (reason, expected) => {
    expect(toDisconnectReason(reason)).toBe(expected);
  });
});

describe("toMicResult", () => {
  it.each([
    ["NotAllowedError", "denied"],
    ["NotFoundError", "not_found"],
    ["OverconstrainedError", "not_found"],
    ["NotReadableError", "error"],
    ["AbortError", "error"],
  ])("%s → %s", (name, expected) => {
    expect(toMicResult(domError(name))).toBe(expected);
  });
});
