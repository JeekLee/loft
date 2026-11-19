import { expect, it, vi } from "vitest";
import { createDoorPhotos, doorPhotoKey, visibleDoorIntro } from "./door-photo";
import { StudioSlotState } from "@loft/protocol";

it("keys photos by studio and version and releases on replace, delete and clear", async () => {
  const release = vi.fn();
  const show = vi.fn();
  const load = vi.fn(async () => true);
  const photos = createDoorPhotos({ load, release, show });
  photos.set(1, "studio-a", 1);
  await Promise.resolve();
  expect(load).toHaveBeenCalledWith("door-photo:studio-a:1", "/api/studios/studio-a/door-photo?v=1", expect.any(AbortSignal));
  expect(show).toHaveBeenLastCalledWith(1, "door-photo:studio-a:1");
  photos.set(1, "studio-a", 1);
  expect(load).toHaveBeenCalledTimes(1);
  photos.set(1, "studio-a", 2);
  expect(release).toHaveBeenCalledWith("door-photo:studio-a:1");
  await Promise.resolve();
  photos.set(1, "studio-a", 0);
  expect(release).toHaveBeenCalledWith("door-photo:studio-a:2");
  expect(show).toHaveBeenLastCalledWith(1, null);
  expect(doorPhotoKey("a", 7)).not.toBe(doorPhotoKey("a", 8));
  photos.set(1, "studio-a", 3);
  photos.clear();
  await Promise.resolve();
  expect(show).not.toHaveBeenCalledWith(1, "door-photo:studio-a:3");
});

it("ignores late success and failure, and does not retry a failed version every frame", async () => {
  let finish!: (ok: boolean) => void;
  const release = vi.fn();
  const show = vi.fn();
  const load = vi.fn(() => new Promise<boolean>(resolve => { finish = resolve; }));
  const photos = createDoorPhotos({ load, release, show });
  photos.set(1, "a", 1);
  photos.clear();
  finish(true);
  await Promise.resolve();
  expect(release).toHaveBeenCalledWith("door-photo:a:1");
  expect(show).not.toHaveBeenCalledWith(1, "door-photo:a:1");
  photos.set(1, "a", 2);
  finish(false);
  await Promise.resolve();
  photos.set(1, "a", 2);
  expect(load).toHaveBeenCalledTimes(2);
});

it("shows intro only at a filled door with intro or photo (photo-only still reports)", () => {
  const slot = { slot: 1, studioId: "s", state: StudioSlotState.OCCUPIED, name: "n", online: 0, intro: "hello", photoVersion: 0 };
  expect(visibleDoorIntro(null, slot)).toBeNull();
  expect(visibleDoorIntro({ kind: "door", target: "studio:2" }, slot)).toBeNull();
  expect(visibleDoorIntro({ kind: "door", target: "studio:1" }, slot)).toEqual({ studioId: "s", intro: "hello", photoVersion: 0 });
  expect(visibleDoorIntro({ kind: "door", target: "studio:1" }, { ...slot, intro: "", photoVersion: 2 })?.photoVersion).toBe(2);
  expect(visibleDoorIntro({ kind: "door", target: "studio:1" }, { ...slot, intro: "" })).toBeNull();
  expect(visibleDoorIntro({ kind: "door", target: "studio:1" }, { ...slot, state: StudioSlotState.EMPTY })).toBeNull();
});

it("keeps the intro above the door, clamped to the viewport and clear of shell overlays", async () => {
  const { layoutDoorIntro } = await import("./door-photo");
  const viewport = { x: 0, y: 0, width: 206, height: 300 };
  const size = { width: 350, height: 54 };
  const top = { x: 40, y: 100 };
  const blocker = { x: 0, y: 0, width: 206, height: 40 };
  const p = layoutDoorIntro(top, size, viewport, 2, [blocker]);
  expect(p.x).toBeGreaterThanOrEqual(2);
  expect(p.x + 175).toBeLessThanOrEqual(204);
  expect(p.y).toBeGreaterThanOrEqual(40);
  expect(p.y + 27).toBeLessThan(100);
});

it("does not let an aborted decode release the same photo reloaded on returning to the floor", async () => {
  const completions: ((ok: boolean) => void)[] = [];
  const release = vi.fn();
  const show = vi.fn();
  const photos = createDoorPhotos({ load: () => new Promise(resolve => completions.push(resolve)), release, show });
  photos.set(1, "same", 1);
  photos.clear();
  photos.set(1, "same", 1);
  completions[1]!(true);
  await Promise.resolve();
  const releases = release.mock.calls.length;
  completions[0]!(false);
  await Promise.resolve();
  expect(release).toHaveBeenCalledTimes(releases);
  expect(show).toHaveBeenLastCalledWith(1, "door-photo:same:1");
});

it("moves the intro and photo action off the door only under the events flag", () => {
  const slot = { slot: 1, studioId: "s", name: "s", online: 0, state: StudioSlotState.OCCUPIED, intro: "hello", photoVersion: 2 };
  const hint = { kind: "door", target: "studio:1" } as const;
  expect(visibleDoorIntro(hint, slot, true)).toBeNull();
  expect(visibleDoorIntro(hint, slot, false)).toEqual({ studioId: "s", intro: "hello", photoVersion: 2 });
});
