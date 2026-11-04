/**
 * Client mirror of the server's nickname rules (plan "닉네임 규칙", `NicknameName` in the
 * identity domain). Used for live form feedback; the server stays the authority.
 */
export const NICKNAME_MIN_LENGTH = 2;
export const NICKNAME_MAX_LENGTH = 12;

const RESERVED = new Set(["admin", "administrator", "loft", "system", "관리자", "운영자", "시스템"]);
/** Hangul syllables, Latin letters, digits, `_` and (inner) spaces. */
const ALLOWED = /^[가-힣A-Za-z0-9_ ]+$/u;

export type NicknameIssue = "tooShort" | "tooLong" | "invalidCharacters" | "reserved";

export type NicknameCheck = { ok: true; name: string } | { ok: false; issue: NicknameIssue };

/** NFC → trim → collapse runs of whitespace to one space. */
export function normalizeNickname(raw: string): string {
  return raw.normalize("NFC").trim().replace(/\s+/gu, " ");
}

/** Length in characters (code points) after normalization; a Hangul syllable counts 1. */
export function nicknameLength(raw: string): number {
  return [...normalizeNickname(raw)].length;
}

export function checkNickname(raw: string): NicknameCheck {
  const name = normalizeNickname(raw);
  const length = [...name].length;
  if (length > 0 && !ALLOWED.test(name)) return { ok: false, issue: "invalidCharacters" };
  if (length < NICKNAME_MIN_LENGTH) return { ok: false, issue: "tooShort" };
  if (length > NICKNAME_MAX_LENGTH) return { ok: false, issue: "tooLong" };
  if (RESERVED.has(name.replace(/ /gu, "").toLowerCase())) return { ok: false, issue: "reserved" };
  return { ok: true, name };
}
