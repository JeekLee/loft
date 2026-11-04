import { describe, expect, it } from "vitest";

import { reconcileSubscriptions, type RemotePublication } from "./subscriptions";

const pub = (identity: string, kind: RemotePublication["kind"], subscribed: boolean, sid = `${identity}-${kind}`) => ({
  identity,
  kind,
  subscribed,
  sid,
});

describe("reconcileSubscriptions", () => {
  it("subscribes audio of wanted people and unsubscribes everyone else", () => {
    const changes = reconcileSubscriptions(
      [pub("a", "audio", false), pub("b", "audio", true), pub("c", "audio", true), pub("d", "audio", false)],
      new Set(["a", "c"]),
    );
    expect(changes).toEqual([
      { sid: "a-audio", identity: "a", subscribe: true },
      { sid: "b-audio", identity: "b", subscribe: false },
    ]);
  });

  it("does nothing when everything already matches", () => {
    expect(reconcileSubscriptions([pub("a", "audio", true), pub("b", "audio", false)], new Set(["a"]))).toEqual([]);
  });

  it("never subscribes video or other kinds, and drops them if subscribed", () => {
    const changes = reconcileSubscriptions(
      [pub("a", "video", false), pub("a", "other", false), pub("b", "video", true)],
      new Set(["a", "b"]),
    );
    expect(changes).toEqual([{ sid: "b-video", identity: "b", subscribe: false }]);
  });

  it("unsubscribes everything for an empty (closed) set", () => {
    const changes = reconcileSubscriptions([pub("a", "audio", true), pub("b", "audio", true)], new Set());
    expect(changes.map((c) => c.subscribe)).toEqual([false, false]);
  });
});
