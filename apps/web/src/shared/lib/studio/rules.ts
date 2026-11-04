/**
 * Client mirror of the studio rules (M4 plan, error codes STU-009/010/011/014). Lengths are code points,
 * like the server. Used for live form feedback; the server stays the authority.
 */
export const STUDIO_NAME_MAX_LENGTH = 20;
export const STUDIO_INTRO_MAX_LENGTH = 200;
export const STUDIO_PASSWORD_MIN_LENGTH = 4;
export const STUDIO_PASSWORD_MAX_LENGTH = 32;
export const STUDIO_REASON_MAX_LENGTH = 200;

export type StudioTextIssue = "empty" | "tooLong" | "tooShort" | "newline";

export type StudioTextCheck = { ok: true; value: string } | { ok: false; issue: StudioTextIssue };

/** Length in code points (an emoji or a Hangul syllable counts 1). */
export function codePointLength(value: string): number {
  return [...value].length;
}

/** Studio name: trimmed, 1–20 code points, one line (STU-009). */
export function checkStudioName(raw: string): StudioTextCheck {
  const value = raw.trim();
  if (/[\r\n]/u.test(value)) return { ok: false, issue: "newline" };
  if (value === "") return { ok: false, issue: "empty" };
  if (codePointLength(value) > STUDIO_NAME_MAX_LENGTH) return { ok: false, issue: "tooLong" };
  return { ok: true, value };
}

/** Studio intro: 0–200 code points (STU-010). Sent as typed. */
export function checkIntro(raw: string): StudioTextCheck {
  if (codePointLength(raw) > STUDIO_INTRO_MAX_LENGTH) return { ok: false, issue: "tooLong" };
  return { ok: true, value: raw };
}

/** Lock password: 4–32 code points, not trimmed (STU-011). */
export function checkPassword(raw: string): StudioTextCheck {
  const length = codePointLength(raw);
  if (length < STUDIO_PASSWORD_MIN_LENGTH) return { ok: false, issue: "tooShort" };
  if (length > STUDIO_PASSWORD_MAX_LENGTH) return { ok: false, issue: "tooLong" };
  return { ok: true, value: raw };
}

/** Reject / revoke reason: trimmed, 1–200 code points (STU-014). */
export function checkReason(raw: string): StudioTextCheck {
  const value = raw.trim();
  if (value === "") return { ok: false, issue: "empty" };
  if (codePointLength(value) > STUDIO_REASON_MAX_LENGTH) return { ok: false, issue: "tooLong" };
  return { ok: true, value };
}
