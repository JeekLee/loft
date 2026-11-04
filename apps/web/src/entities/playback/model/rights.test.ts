import { describe, expect, it } from "vitest";

import { canModifyItem } from "./rights";

const item = (userId: string) => ({ addedBy: { userId, name: "x" } });
const PUBLIC = { ownerUserId: "" };
const ALLOCATED = { ownerUserId: "owner" };

/** Ruling R15 / plan "권한": the same table the server (P4) enforces; the UI only hides what would be refused. */
describe("canModifyItem (delete, reorder, skip)", () => {
  it("public studio: the adder and an admin only", () => {
    expect(canModifyItem(PUBLIC, { userId: "me", isAdmin: false }, item("me"))).toBe(true);
    expect(canModifyItem(PUBLIC, { userId: "me", isAdmin: false }, item("other"))).toBe(false);
    expect(canModifyItem(PUBLIC, { userId: "me", isAdmin: true }, item("other"))).toBe(true);
  });

  it("allocated studio: anyone inside, owner or not", () => {
    expect(canModifyItem(ALLOCATED, { userId: "me", isAdmin: false }, item("other"))).toBe(true);
    expect(canModifyItem(ALLOCATED, { userId: "owner", isAdmin: false }, item("other"))).toBe(true);
  });

  it("an unknown viewer (not loaded yet) may change nothing in a public studio", () => {
    expect(canModifyItem(PUBLIC, { userId: null, isAdmin: false }, item("me"))).toBe(false);
  });
});
