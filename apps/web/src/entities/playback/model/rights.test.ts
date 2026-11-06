import { StudioKind } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { canModifyItem } from "./rights";

const item = (userId: string) => ({ addedBy: { userId, name: "x" } });
const PUBLIC = { kind: StudioKind.PUBLIC, ownerUserId: "" };
const ALLOCATED = { kind: StudioKind.ALLOCATED, ownerUserId: "owner" };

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

  it("decides by the kind, not the owner id (review M3)", () => {
    // A public studio that carries an owner id is still public; an allocated one with no owner yet is still allocated.
    expect(canModifyItem({ kind: StudioKind.PUBLIC, ownerUserId: "x" }, { userId: "me", isAdmin: false }, item("other"))).toBe(false);
    expect(canModifyItem({ kind: StudioKind.ALLOCATED, ownerUserId: "" }, { userId: "me", isAdmin: false }, item("other"))).toBe(true);
  });

  it("an unknown kind (older server) falls back to the owner id: empty = public", () => {
    expect(canModifyItem({ kind: StudioKind.UNSPECIFIED, ownerUserId: "" }, { userId: "me", isAdmin: false }, item("other"))).toBe(false);
    expect(canModifyItem({ kind: StudioKind.UNSPECIFIED, ownerUserId: "o" }, { userId: "me", isAdmin: false }, item("other"))).toBe(true);
  });

  it("an unknown viewer (not loaded yet) may change nothing in a public studio", () => {
    expect(canModifyItem(PUBLIC, { userId: null, isAdmin: false }, item("me"))).toBe(false);
  });
});

it("matches the restricted policy table for every role, item ownership and action", () => {
  for (const studio of [PUBLIC, ALLOCATED]) {
    for (const policy of ["ANYONE", "OWNER_AND_REGULARS"] as const) {
      for (const role of ["owner", "regular", "other", "admin"]) {
        for (const own of [true, false]) {
          for (const action of ["remove", "move", "skip"] as const) {
            const viewer = { userId: role, isAdmin: role === "admin", isRegular: role === "regular" };
            const expected = studio.kind === StudioKind.PUBLIC ? own || viewer.isAdmin
              : policy === "ANYONE" || role === "owner" || role === "regular" || own && action !== "move";
            expect(canModifyItem(studio, viewer, item(own ? role : "someone-else"), action, policy)).toBe(expected);
          }
        }
      }
    }
  }
});
