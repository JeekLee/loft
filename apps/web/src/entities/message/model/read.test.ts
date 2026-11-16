import { describe, expect, it } from "vitest";
import { readTarget } from "./read";

const base = { shown: true, visible: true, unreadCount: 2, newestId: "m3", requested: null as string | null };
describe("readTarget (R24: read only a shown thread in a visible document)", () => {
  it("reads up to the newest message when shown, visible and unread", () => expect(readTarget(base)).toBe("m3"));
  it("never reads a thread that is not shown", () => expect(readTarget({ ...base, shown: false })).toBeNull());
  it("waits while the document is hidden", () => expect(readTarget({ ...base, visible: false })).toBeNull());
  it("does nothing when nothing is unread", () => expect(readTarget({ ...base, unreadCount: 0 })).toBeNull());
  it("does nothing without messages", () => expect(readTarget({ ...base, newestId: null })).toBeNull());
  it("does not repeat a request already sent for the same newest message", () => expect(readTarget({ ...base, requested: "m3" })).toBeNull());
  it("asks again when a newer message arrived after the last request", () => expect(readTarget({ ...base, requested: "m2" })).toBe("m3"));
});
