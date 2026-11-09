import { expect, it } from "vitest";
import { ClientMessageSchema, ServerMessageSchema, create, fromBinary, toBinary } from "../src/index";

const hex = (bytes: Uint8Array) => Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("");

it("pins VisitFriendStudio to client field 180 and preserves friend and password", () => {
  const message = create(ClientMessageSchema, {
    body: { case: "visitFriendStudio", value: { friendUserId: "f", password: "p" } },
  });
  const bytes = toBinary(ClientMessageSchema, message);
  expect(hex(bytes)).toBe("a20b060a0166120170");
  expect(fromBinary(ClientMessageSchema, bytes)).toEqual(message);
});

it("pins the empty FriendsChanged hint to server field 180 with seq zero", () => {
  const message = create(ServerMessageSchema, { body: { case: "friendsChanged", value: {} } });
  const bytes = toBinary(ServerMessageSchema, message);
  expect(hex(bytes)).toBe("a20b00");
  expect(fromBinary(ServerMessageSchema, bytes)).toEqual(message);
});
