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

it("adds invitation kind on MessageItem 6 and summary 5, and gathering id on 7", () => {
  const message = create(ServerMessageSchema, { body: { case: "messagesChanged", value: {
    conversation: { lastMessage: { kind: "GATHERING_INVITE", preview: "이벤트 초대: 공연" } },
    added: [{ kind: "GATHERING_INVITE", gatheringId: "g", body: "공연" }],
  } } });
  const bytes = toBinary(ServerMessageSchema, message);
  expect(fromBinary(ServerMessageSchema, bytes)).toEqual(message);
  // 0x32 = MessageItem field 6; 0x3a = field 7; summary kind = 0x2a.
  const text = Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("");
  expect(text).toContain("3210474154484552494e475f494e56495445");
  expect(text).toContain("3a0167");
  expect(text).toContain("2a10474154484552494e475f494e56495445");
});

it("carries terminal invitation redactions on MessagesChanged tag 5", () => {
  const message = create(ServerMessageSchema, { body: { case: "messagesChanged", value: {
    redacted: [{ message: { id: "m", conversationId: "c", body: "", kind: "GATHERING_INVITE", gatheringId: "g" }, preview: "이벤트 초대" }],
  } } });
  const bytes = toBinary(ServerMessageSchema, message);
  expect(fromBinary(ServerMessageSchema, bytes)).toEqual(message);
  // Envelope 230, then 0x2a = MessagesChanged field 5 (the nested fields are message 1 / preview 2).
  expect(bytes[3]).toBe(0x2a);
});
