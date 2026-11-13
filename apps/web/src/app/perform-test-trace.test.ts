import { afterEach, describe, expect, it, vi } from "vitest";

import type { SongAnchor } from "@/shared/lib/audio";

const env = vi.hoisted(() => ({ production: false }));
vi.mock("@/shared/config/client-env", () => ({ get IS_PRODUCTION_BUILD() { return env.production; } }));
vi.mock("@/shared/lib/audio", () => ({ sharedAudio: { context: () => ({ currentTime: 0 }) } }));

const { installAnchorMoveLog } = await import("./perform-test-trace");

type MoveWindow = { __loftAnchorMoves?: { ctxTime: number; deltaMs: number; songBeforeMs: number; songAfterMs: number }[] };

/** A song anchor like createSongAnchor's: zero = ctx seconds of song 0; a move shifts zero and notifies. */
function fakeAnchor(zero: number) {
  const listeners = new Set<(deltaMs: number) => void>();
  const anchor: SongAnchor & { move(deltaMs: number): void } = {
    ctxTimeAt: (songMs) => zero + songMs / 1000,
    songPosAt: (ctx) => (ctx - zero) * 1000,
    onMove(cb) { listeners.add(cb); return () => { listeners.delete(cb); }; },
    move(deltaMs) { zero += deltaMs / 1000; listeners.forEach((cb) => cb(deltaMs)); },
  };
  return anchor;
}

function fakePlayback(anchor: SongAnchor | null) {
  const subscribers = new Set<() => void>();
  let current = anchor;
  return {
    songAnchor: () => current,
    store: { subscribe: (cb: () => void) => { subscribers.add(cb); return () => { subscribers.delete(cb); }; } } as never,
    swap(next: SongAnchor | null) { current = next; subscribers.forEach((cb) => cb()); },
  };
}

describe("installAnchorMoveLog", () => {
  afterEach(() => { env.production = false; delete (globalThis as MoveWindow).__loftAnchorMoves; });

  it("records each move of the active anchor with the song positions before and after", () => {
    let ctx = 10;
    const anchor = fakeAnchor(2), playback = fakePlayback(anchor);
    const off = installAnchorMoveLog(playback, () => ctx);
    anchor.move(-20.2); // zero earlier: the song jumps ahead (a forward re-anchor)
    ctx = 11;
    anchor.move(30);
    const moves = (globalThis as MoveWindow).__loftAnchorMoves!;
    expect(moves).toHaveLength(2);
    expect(moves[0]!.ctxTime).toBe(10);
    expect(moves[0]!.deltaMs).toBe(-20.2);
    expect(moves[0]!.songBeforeMs).toBeCloseTo(8000, 6);
    expect(moves[0]!.songAfterMs).toBeCloseTo(8020.2, 6);
    expect(moves[1]!.songAfterMs).toBeLessThan(moves[1]!.songBeforeMs);
    off();
    expect((globalThis as MoveWindow).__loftAnchorMoves).toBeUndefined();
  });

  it("follows the anchor the session switches to and stops listening to the old one", () => {
    const first = fakeAnchor(0), second = fakeAnchor(5), playback = fakePlayback(first);
    installAnchorMoveLog(playback, () => 6);
    playback.swap(second);
    first.move(-50);
    second.move(-25);
    expect((globalThis as MoveWindow).__loftAnchorMoves!.map((m) => m.deltaMs)).toEqual([-25]);
  });

  it("installs nothing in a production build", () => {
    env.production = true;
    const anchor = fakeAnchor(0);
    installAnchorMoveLog(fakePlayback(anchor), () => 1);
    anchor.move(-40);
    expect((globalThis as MoveWindow).__loftAnchorMoves).toBeUndefined();
  });
});
