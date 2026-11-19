import { StudioSlotState } from "@loft/protocol";
import type { WorldSlot } from "@/entities/world";
import { avoidPromptOverlays } from "./prompt-layout";
import type { Point, Rect } from "./map-format";
import type { Interaction } from "./interaction";

export const doorPhotoKey = (studioId: string, version: number) => `door-photo:${studioId}:${version}`;

/** Owns pending requests and GPU texture lifetime, including late completions after changing floors. */
export function createDoorPhotos(port: {
  load(key: string, url: string, signal: AbortSignal): Promise<boolean>;
  show(slot: number, key: string | null): void;
  release(key: string): void;
}) {
  const current = new Map<number, { key: string; abort: AbortController }>();
  const remove = (slot: number) => {
    const old = current.get(slot);
    if (!old) return;
    current.delete(slot);
    old.abort.abort();
    port.show(slot, null);
    port.release(old.key);
  };
  return {
    set(slot: number, studioId: string, version: number) {
      const key = version > 0 && studioId ? doorPhotoKey(studioId, version) : null;
      if (current.get(slot)?.key === key) return;
      remove(slot);
      if (!key) return;
      const request = { key, abort: new AbortController() };
      current.set(slot, request);
      void port.load(key, `/api/studios/${encodeURIComponent(studioId)}/door-photo?v=${version}`, request.abort.signal).then(ok => {
        if (current.get(slot) !== request) { if (ok) port.release(key); return; }
        if (ok) port.show(slot, key);
      }).catch(() => { /* An unavailable photo leaves the framed door visible; retry on a new version. */ });
    },
    clear() { for (const slot of current.keys()) remove(slot); },
  };
}

/** Uses the controller's nearest interaction, exactly the same reach and precedence as the E prompt. */
export function visibleDoorIntro(hint: Interaction | null, slot: WorldSlot | undefined, studioEvents = false) {
  if (studioEvents) return null;
  if (hint?.kind !== "door" || !slot || hint.target !== `studio:${slot.slot}` ||
      !slot.studioId || ![StudioSlotState.OCCUPIED, StudioSlotState.LOCKED].includes(slot.state) ||
      (!slot.intro && !(slot.photoVersion! > 0))) return null;
  return { studioId: slot.studioId, intro: slot.intro ?? "", photoVersion: slot.photoVersion ?? 0 };
}

/** Above the door with a five-screen-pixel gap, using the shared M11b overlay avoidance. */
export function layoutDoorIntro(doorTop: Point, size: { width: number; height: number }, viewport: Rect, zoom: number, blockers: readonly Rect[]): Point {
  return avoidPromptOverlays({ x: doorTop.x, y: doorTop.y - (size.height + 13) / zoom }, size, viewport, zoom, blockers);
}
