import { describe, expect, it } from "vitest";
import { afterSent, createSendAttempts, isSendKey, messageLength, MAX_MESSAGE_LENGTH, parseHandle } from "./composer";

const key = (over: Partial<{ key: string; shiftKey: boolean; isComposing: boolean; keyCode: number; altKey: boolean; ctrlKey: boolean; metaKey: boolean }>) => ({ key: "Enter", shiftKey: false, isComposing: false, keyCode: 13, altKey: false, ctrlKey: false, metaKey: false, ...over });

describe("composer keys (R23)", () => {
  it("Enter sends", () => expect(isSendKey(key({}))).toBe(true));
  it("Shift+Enter is a newline", () => expect(isSendKey(key({ shiftKey: true }))).toBe(false));
  it("Enter that confirms a Korean IME composition never sends", () => {
    expect(isSendKey(key({ isComposing: true }))).toBe(false);
    // Chromium reports the composition-ending Enter as keyCode 229 on some IMEs.
    expect(isSendKey(key({ keyCode: 229 }))).toBe(false);
  });
  it("other keys and modified Enter do not send", () => {
    expect(isSendKey(key({ key: "a", keyCode: 65 }))).toBe(false);
    expect(isSendKey(key({ ctrlKey: true }))).toBe(false);
  });
});

describe("counter", () => {
  it("counts code points like the server (emoji are one)", () => {
    expect(messageLength("안녕")).toBe(2);
    expect(messageLength("🎵a")).toBe(2);
    expect(MAX_MESSAGE_LENGTH).toBe(500);
  });
});

describe("clientId per attempt (R24 two tabs / retry)", () => {
  it("a retry of the same text to the same person reuses the id; a success or an edit starts a new one", () => {
    let n = 0;
    const attempts = createSendAttempts(() => `id-${++n}`);
    const first = attempts.clientIdFor("u1", "안녕");
    expect(attempts.clientIdFor("u1", "안녕")).toBe(first);
    expect(attempts.clientIdFor("u1", "안녕!")).not.toBe(first);
    const edited = attempts.clientIdFor("u1", "안녕!");
    expect(attempts.clientIdFor("u2", "안녕!")).not.toBe(edited);
    const other = attempts.clientIdFor("u2", "안녕!");
    attempts.succeeded(other);
    expect(attempts.clientIdFor("u2", "안녕!")).not.toBe(other);
  });
});

describe("handle", () => {
  it.each([["루나#2620", { name: "루나", tag: "2620" }], [" 새벽 노래#0001 ", { name: "새벽 노래", tag: "0001" }], ["루나", null], ["#1234", null], ["루나#12", null], ["루나#12345", null]] as const)("%s", (input, parsed) => {
    expect(parseHandle(input)).toEqual(parsed);
  });
});

describe("afterSent (FWW m3: clear only what was sent)", () => {
  it("empties the field when nothing was typed meanwhile", () => expect(afterSent("안녕", "안녕")).toBe(""));
  it("keeps what was typed after the sent text", () => expect(afterSent("안녕다음", "안녕")).toBe("다음"));
  it("drops the line break that separated the next line", () => expect(afterSent("안녕\n다음", "안녕")).toBe("다음"));
  it("keeps everything when the sent text itself was edited", () => expect(afterSent("안x녕", "안녕")).toBe("안x녕"));
});
