import { expect, it } from "vitest";
import { ServerMessageSchema, create, fromBinary, toBinary } from "../src/index";

it("pins MessagesChanged to field 230 and seq zero with Java-compatible bytes", () => {
  const message = create(ServerMessageSchema, { body: { case: "messagesChanged", value: {} } });
  const bytes = toBinary(ServerMessageSchema, message);
  expect(Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("")).toBe("b20e00");
  expect(fromBinary(ServerMessageSchema, bytes)).toEqual(message);
  expect(message.seq).toBe(0n);
});

it("round trips a summary, plain-text bodies, the read cursor and a tombstone", () => {
  const message = create(ServerMessageSchema, {
    body: { case: "messagesChanged", value: {
      conversation: {
        id: "c1", unreadCount: 2, canSend: false, refusal: "MSG-004",
        counterpart: { userId: "u2", displayName: "솔라", tag: "1234", friend: false, deleted: false },
        lastMessage: { id: "m2", senderIsMe: false, preview: "<b>안녕</b> 둘째 줄", createdAtMs: 123n },
      },
      added: [{ id: "m2", conversationId: "c1", senderId: "u2", body: "<b>안녕</b>\n둘째 줄", createdAtMs: 123n }],
      counterpartReadUpTo: "m1",
      unreadConversations: 3,
    } },
  });
  expect(fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, message))).toEqual(message);
  const tombstone = create(ServerMessageSchema, {
    body: { case: "messagesChanged", value: { conversation: { id: "c1", counterpart: { userId: "gone", deleted: true }, canSend: false, refusal: "MSG-002" } } },
  });
  const decoded = fromBinary(ServerMessageSchema, toBinary(ServerMessageSchema, tombstone));
  expect(decoded).toEqual(tombstone);
  expect(decoded.body.case === "messagesChanged" && decoded.body.value.conversation?.lastMessage).toBeUndefined();
});
