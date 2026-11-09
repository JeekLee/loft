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
  "SOC-009": "friends.visitDialog.notFriend",
  "SOC-010": "friends.visitDialog.noStudio",
  "door-not-ready": "world.map.doorNotReady",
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
  // M4 studios (docs/NAMING.md).
  "STU-001": "world.studio.error.full",
  "STU-002": "world.studio.error.locked",
  "STU-003": "world.studio.error.wrongPassword",
  "STU-004": "world.studio.error.tooManyAttempts",
  "STU-005": "world.studio.error.empty",
  "STU-006": "world.studio.error.tooFar",
  "STU-007": "world.studio.error.wrongPlace",
  "studio-closed": "world.studio.closed",
} as const;

/** Every known code must choose a surface; unknown replies are global. */
export const noticeKinds = {
  "SOC-009": "global",
  "SOC-010": "global",
  "door-not-ready": "interaction",
  "WLD-001": "global",
  "WLD-002": "global",
  "WLD-003": "global",
  "WLD-004": "global",
  "WLD-005": "global",
  "WLD-006": "global",
  "WLD-007": "interaction",
  "WLD-008": "interaction",
  "WLD-009": "global",
  "WLD-010": "interaction",
  "WLD-011": "interaction",
  "STU-001": "interaction",
  "STU-002": "interaction",
  "STU-003": "interaction",
  "STU-004": "interaction",
  "STU-005": "interaction",
  "STU-006": "interaction",
  "STU-007": "interaction",
  "studio-closed": "global",
} as const satisfies Record<keyof typeof noticeKeys, "interaction" | "global">;
export const worldNoticeKind = (code: string): "interaction" | "global" =>
  (noticeKinds as Record<string, "interaction" | "global">)[code] ?? "global";

/** Client-side notice code: the studio we were in was closed (StudioExited CLOSED). */
export const STUDIO_CLOSED_NOTICE = "studio-closed";

export type WorldNoticeKey = (typeof noticeKeys)[keyof typeof noticeKeys];

export function worldNoticeKey(code: string): WorldNoticeKey {
  return (noticeKeys as Record<string, WorldNoticeKey>)[code] ?? "world.error.generic";
}

/** Error codes that refuse the join itself (R9: the building is full); other errors keep the join going. */
const joinRejectionCodes: ReadonlySet<string> = new Set(["WLD-001"]);

export const isJoinRejection = (code: string): boolean => joinRejectionCodes.has(code);
