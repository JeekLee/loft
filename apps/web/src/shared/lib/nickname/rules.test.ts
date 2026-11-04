import { describe, expect, it } from "vitest";

import { checkNickname, NICKNAME_MAX_LENGTH, NICKNAME_MIN_LENGTH, nicknameLength, normalizeNickname } from "./rules";

describe("nickname rules (plan: 닉네임 규칙)", () => {
  it("has the 2–12 length bounds", () => {
    expect(NICKNAME_MIN_LENGTH).toBe(2);
    expect(NICKNAME_MAX_LENGTH).toBe(12);
  });

  it("normalizes: NFC, trims and collapses inner spaces", () => {
    expect(normalizeNickname("  루  나  ")).toBe("루 나");
    // Decomposed jamo (NFD) become one syllable.
    expect(normalizeNickname("루나")).toBe("루나");
  });

  it("counts characters after normalization, one per Hangul syllable", () => {
    expect(nicknameLength("  루  나  ")).toBe(3);
    expect(nicknameLength("가나다라마바사아자차카타")).toBe(12);
  });

  it.each(["루나", "Luna_99", "루 나", "가나다라마바사아자차카타", "ab"])("accepts %j", (name) => {
    expect(checkNickname(name)).toEqual({ ok: true, name: normalizeNickname(name) });
  });

  it.each([
    ["", "tooShort"],
    ["   ", "tooShort"],
    ["a", "tooShort"],
    ["가나다라마바사아자차카타파", "tooLong"],
    ["루나!", "invalidCharacters"],
    ["루나😀", "invalidCharacters"],
    ["ㄹㅜ나", "invalidCharacters"],
    ["Admin", "reserved"],
    ["관 리 자", "reserved"],
    ["LOFT", "reserved"],
    ["system", "reserved"],
  ] as const)("rejects %j as %s", (raw, issue) => {
    expect(checkNickname(raw)).toEqual({ ok: false, issue });
  });
});
