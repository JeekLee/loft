import { describe, expect, it } from "vitest";
import { noticeKinds, worldNoticeKind } from "./catalog";

describe("notice routing", () => {
  it("classifies every known world and studio code", () => {
    expect(Object.keys(noticeKinds)).toHaveLength(22);
    for (let n = 1; n <= 11; n++) expect(noticeKinds).toHaveProperty(`WLD-${String(n).padStart(3, "0")}`);
    for (let n = 1; n <= 7; n++) expect(noticeKinds).toHaveProperty(`STU-${String(n).padStart(3, "0")}`);
    expect(worldNoticeKind("STU-005")).toBe("interaction");
    expect(worldNoticeKind("WLD-004")).toBe("global");
    expect(worldNoticeKind("SOC-009")).toBe("global");
    expect(worldNoticeKind("GTH-016")).toBe("global");
    expect(worldNoticeKind("SOC-010")).toBe("global");
    expect(worldNoticeKind("unknown")).toBe("global");
  });
});
