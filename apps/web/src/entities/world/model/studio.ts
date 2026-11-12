import type { StudioInfo, StudioKind, StudioNoticeKind, StudioSlot, StudioSlotState } from "@loft/protocol";

/**
 * M4 studios on the client: a studio interior is a "room" of the world (its own scope `studio_id`, seq,
 * snapshot and the `studio` map). Floors above 1 show four doors whose state comes from the floor snapshot's
 * `slots` and StudioSlotUpdated; floor 1 has the two public studio doors (`public-1`, `public-2`).
 */

export type WorldStudio = {
  studioId: string;
  name: string;
  /** Empty for public studios. */
  ownerUserId: string;
  locked: boolean;
  /** The floor the studio's door is on. */
  floorId: string;
  slot: number;
  kind: StudioKind;
  announcementsRevision?: bigint;
};

/** One door on the current floor (`StudioSlot`), keyed by its map `slot`. */
export type WorldSlot = { slot: number; state: StudioSlotState; name: string; studioId: string; online: number; plateColor?: string; intro?: string; photoVersion?: number };

/**
 * An EnterStudio in progress. `askPassword` = the server said the studio is locked (STU-002): the password
 * dialog is open until it is cancelled or the entry succeeds; `error` = its last refusal (STU-002/003/004).
 */
export type FriendVisit = { userId: string; owner: string; name: string; floorNumber: number };

export type StudioEntry = {
  visit?: FriendVisit;
  ownVisit?: boolean;
  studioId: string;
  name: string;
  pending: boolean;
  askPassword: boolean;
  error: string | null;
};

/** A live allocation result (direct StudioNotice); the same notice is also stored server-side until acknowledged. */
export type WorldStudioNotice = {
  noticeId: string;
  kind: StudioNoticeKind;
  studioName: string;
  reason: string;
  floorNumber: number;
  slot: number;
};

export const toStudio = (info: StudioInfo): WorldStudio => ({
  studioId: info.studioId,
  name: info.name,
  ownerUserId: info.ownerUserId,
  locked: info.locked,
  floorId: info.floorId,
  slot: info.slot,
  kind: info.kind,
  announcementsRevision: info.announcementsRevision,
});

export const toSlot = (slot: StudioSlot): WorldSlot => ({
  slot: slot.slot,
  state: slot.state,
  name: slot.name,
  studioId: slot.studioId,
  online: slot.online,
  plateColor: slot.plateColor,
  intro: slot.intro,
  photoVersion: Number(slot.photoVersion),
});

/** What a map door means (`door.target` of the Tiled maps). */
export type DoorTarget =
  | { kind: "exit" }
  /** A door of an allocated floor (`studio:<1-4>`, matched to the floor's slots by number). */
  | { kind: "slot"; slot: number }
  /** A public studio door on floor 1 (`public-studio:<n>` ↔ studio id `public-<n>`). */
  | { kind: "public"; studioId: string };

export function parseDoorTarget(target: string): DoorTarget | null {
  if (target === "exit") return { kind: "exit" };
  const slot = /^studio:(\d+)$/.exec(target);
  if (slot) return { kind: "slot", slot: Number(slot[1]) };
  const pub = /^public-studio:(\d+)$/.exec(target);
  if (pub) return { kind: "public", studioId: `public-${pub[1]}` };
  return null;
}

/** Refusals answered inside the password dialog once it is open (not as a world notice). */
const dialogErrors: ReadonlySet<string> = new Set(["STU-002", "STU-003", "STU-004"]);

/**
 * What an Error reply does to a pending entry: `"ask"` opens the password dialog (STU-002 before it was open),
 * `"dialog"` shows the code in the open dialog, `"end"` drops the entry (the code becomes a world notice),
 * `"ignore"` = not an EnterStudio reply (another command's error, e.g. a chat WLD-004): the entry stays. Only
 * STU codes and COM codes (e.g. COM-400 from a server without studios) answer EnterStudio.
 */
export function entryOutcome(code: string, entry: StudioEntry): "ask" | "dialog" | "end" | "ignore" {
  if (entry.ownVisit && (code.startsWith("STU-") || code.startsWith("COM-") || code.startsWith("WLD-"))) return "end";
  if (entry.visit && (code.startsWith("SOC-") || code.startsWith("WLD-"))) return "end";
  if (!code.startsWith("STU-") && !code.startsWith("COM-")) return "ignore";
  if (entry.visit && entry.askPassword) return code === "STU-002" || code === "STU-003" ? "dialog" : "end";
  if (entry.askPassword) return dialogErrors.has(code) ? "dialog" : "end";
  return code === "STU-002" ? "ask" : "end";
}
