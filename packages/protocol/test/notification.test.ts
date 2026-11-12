import { expect, it } from "vitest";
import { ServerMessageSchema, NotificationKind, FriendRequestState, create, fromBinary, toBinary } from "../src/index";

it("pins NotificationsChanged to field 220 and seq zero with Java-compatible bytes", () => {
  const message = create(ServerMessageSchema, { body: { case: "notificationsChanged", value: {} } });
  const bytes = toBinary(ServerMessageSchema, message);
  expect(Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("")).toBe("e20d00");
  expect(fromBinary(ServerMessageSchema, bytes)).toEqual(message);
  expect(message.seq).toBe(0n);
});

it("round trips studio location, reasons, deleted actors and closed friend state", () => {
  const message = create(ServerMessageSchema, {
    body: { case: "notificationsChanged", value: { unreadCount: 2, upserted: [
      { id: "studio", kind: NotificationKind.STUDIO_REVOKED, createdAtMs: 123n, studio: { name: "음악방", floorNumber: 2, slot: 3, reason: "이유\n두 줄" } },
      { id: "friend", kind: NotificationKind.FRIEND_REQUEST_RECEIVED, actor: { userId: "deleted" }, friendRequestState: FriendRequestState.CANCELLED },
    ] } },
  });
  expect(fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, message))).toEqual(message);
});
