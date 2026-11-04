import { EmoteKind } from "@loft/protocol";

/** The six fixed emotes in bar order (plan: 👍 😂 😮 ❤️ 👏 🎵). `label` is the i18n key of the accessible name. */
export const emotes = [
  { kind: EmoteKind.THUMBS_UP, emoji: "👍", label: "world.emote.thumbsUp" },
  { kind: EmoteKind.LAUGH, emoji: "😂", label: "world.emote.laugh" },
  { kind: EmoteKind.WOW, emoji: "😮", label: "world.emote.wow" },
  { kind: EmoteKind.HEART, emoji: "❤️", label: "world.emote.heart" },
  { kind: EmoteKind.CLAP, emoji: "👏", label: "world.emote.clap" },
  { kind: EmoteKind.MUSIC, emoji: "🎵", label: "world.emote.music" },
] as const;

export const emoteEmoji = (kind: EmoteKind): string => emotes.find((e) => e.kind === kind)?.emoji ?? "";

/**
 * i18n key for a server error code (docs/NAMING.md; world codes from W2's `WorldErrorCode`).
 * Unknown codes get a generic text.
 */
const noticeKeys = {
  "WLD-001": "world.error.full",
  "WLD-002": "world.error.notJoined",
  "WLD-003": "world.error.chatInvalid",
  "WLD-004": "world.error.tooFast",
  "WLD-005": "world.error.generic",
  "WLD-006": "world.error.unknownFloor",
  "WLD-007": "world.error.sameFloor",
  "WLD-008": "world.error.notAtElevator",
  "WLD-009": "world.error.generic",
  "WLD-010": "world.error.seatTooFar",
  "WLD-011": "world.error.seatTaken",
} as const;

export type WorldNoticeKey = (typeof noticeKeys)[keyof typeof noticeKeys];

export function worldNoticeKey(code: string): WorldNoticeKey {
  return (noticeKeys as Record<string, WorldNoticeKey>)[code] ?? "world.error.generic";
}

/** Error codes that refuse the join itself (R9: the building is full); other errors keep the join going. */
const joinRejectionCodes: ReadonlySet<string> = new Set(["WLD-001"]);

export const isJoinRejection = (code: string): boolean => joinRejectionCodes.has(code);
