import { describe, expect, it } from "vitest";
import { messageTime } from "./time";

// 2026-11-16 19:00 KST = 10:00Z.
const now = () => Date.parse("2026-11-16T10:00:00Z");
describe("messageTime (bubble time, KST like the inbox)", () => {
  it.each([
    ["2026-11-16T09:40:00Z", "오후 6:40"],
    ["2026-11-16T00:05:00Z", "오전 9:05"],
    ["2026-11-15T15:30:00Z", "오전 12:30"],
    ["2026-11-15T14:02:00Z", "어제 오후 11:02"],
    ["2026-11-10T03:00:00Z", "11월 10일 오후 12:00"],
  ])("%s → %s", (at, text) => expect(messageTime(at, now)).toBe(text));
});
