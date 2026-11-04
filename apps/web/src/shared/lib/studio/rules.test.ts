import { describe, expect, it } from "vitest";

import { checkIntro, checkPassword, checkReason, checkStudioName, codePointLength } from "./rules";

const repeat = (s: string, n: number) => s.repeat(n);

describe("studio rules (client mirror of STU-009/010/011/014)", () => {
  it("counts code points (an emoji or a Hangul syllable is 1)", () => {
    expect(codePointLength("🎸")).toBe(1);
    expect(codePointLength("다락방")).toBe(3);
  });

  it.each([
    ["", { ok: false, issue: "empty" }],
    ["   ", { ok: false, issue: "empty" }],
    ["a", { ok: true, value: "a" }],
    ["  밤의 작업실 ", { ok: true, value: "밤의 작업실" }],
    [repeat("가", 20), { ok: true, value: repeat("가", 20) }],
    [repeat("가", 21), { ok: false, issue: "tooLong" }],
    ["🎸", { ok: true, value: "🎸" }],
    [repeat("🎸", 21), { ok: false, issue: "tooLong" }],
    ["두\n줄", { ok: false, issue: "newline" }],
  ] as const)("name %j", (raw, expected) => {
    expect(checkStudioName(raw)).toEqual(expected);
  });

  it.each([
    ["", true],
    [repeat("가", 200), true],
    [repeat("가", 201), false],
  ] as const)("intro of %#: ok=%s", (raw, ok) => {
    expect(checkIntro(raw).ok).toBe(ok);
  });

  it.each([
    ["123", false],
    ["1234", true],
    [repeat("a", 32), true],
    [repeat("a", 33), false],
  ] as const)("password %j: ok=%s", (raw, ok) => {
    expect(checkPassword(raw).ok).toBe(ok);
  });

  it.each([
    ["", { ok: false, issue: "empty" }],
    ["  ", { ok: false, issue: "empty" }],
    [" 규칙 위반 ", { ok: true, value: "규칙 위반" }],
    [repeat("가", 200), { ok: true, value: repeat("가", 200) }],
    [repeat("가", 201), { ok: false, issue: "tooLong" }],
  ] as const)("reason %#", (raw, expected) => {
    expect(checkReason(raw)).toEqual(expected);
  });
});
