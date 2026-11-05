import { create, PerformStateSchema } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { createPerform } from "./perform";

const stage = (version: bigint, itemId = "song", studioId = "room") =>
  create(PerformStateSchema, {
    version,
    itemId,
    studioId,
    performerUserId: "me",
    talkbackEnabled: true,
  });

describe("perform full state", () => {
  it("accepts only increasing versions for this room and matches the current playback item", () => {
    const perform = createPerform();
    perform.setScope("room");
    perform.receive(stage(2n));
    perform.receive(stage(1n, "stale"));
    perform.receive(stage(3n, "foreign", "other"));
    expect(perform.store.getState().stage?.itemId).toBe("song");
    perform.setPlaying("other");
    expect(perform.store.getState().active).toBeNull();
    perform.setPlaying("song");
    expect(perform.store.getState().active?.performerUserId).toBe("me");
    perform.receive(stage(3n, ""));
    expect(perform.store.getState().active).toBeNull();
  });
  it("resets the version barrier on disconnect or room change", () => {
    const perform = createPerform();
    perform.setScope("room");
    perform.receive(stage(10n));
    perform.reset();
    perform.setScope("room");
    perform.setPlaying("song");
    perform.receive(stage(1n));
    expect(perform.store.getState().active?.itemId).toBe("song");
    perform.setScope("other");
    expect(perform.store.getState().active).toBeNull();
  });
});
