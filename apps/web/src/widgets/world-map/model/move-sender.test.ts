import { Facing } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { type SelfState, stepWithKeys } from "./locomotion";
import { createMoveSender, MOVE_INTERVAL_MS } from "./move-sender";
import { createWalkModel } from "./walk";

function setup() {
  let t = 0;
  const sent: { at: number; x: number; y: number; facing: Facing; moving: boolean }[] = [];
  const sender = createMoveSender({
    now: () => t,
    send: (m) => {
      sent.push({ at: t, ...m });
      return sent.length;
    },
  });
  return { sender, sent, advance: (ms: number) => (t += ms) };
}

const walking = (x: number) => ({ x, y: 40.7, facing: Facing.RIGHT, moving: true });

describe("move sender", () => {
  it("sends at most every 50 ms (20 Hz) while moving, with whole feet pixels", () => {
    const { sender, sent, advance } = setup();
    expect(MOVE_INTERVAL_MS).toBe(50);
    for (let i = 0; i < 30; i++) {
      sender.update(walking(10 + i * 2.13));
      advance(16);
    }
    expect(sent.length).toBeGreaterThanOrEqual(8);
    expect(sent.length).toBeLessThanOrEqual(10);
    for (let i = 1; i < sent.length; i++) expect(sent[i]!.at - sent[i - 1]!.at).toBeGreaterThanOrEqual(50);
    expect(sent[0]).toMatchObject({ x: 10, y: 40, moving: true });
  });

  it("sends one final moving=false when the walk stops (after the interval) and then nothing", () => {
    const { sender, sent, advance } = setup();
    sender.update(walking(10));
    advance(16);
    sender.update({ ...walking(12), moving: false });
    expect(sent).toHaveLength(1);
    advance(40);
    sender.update({ ...walking(12), moving: false });
    expect(sent).toHaveLength(2);
    expect(sent[1]).toMatchObject({ x: 12, moving: false });
    advance(500);
    sender.update({ ...walking(12), moving: false });
    expect(sent).toHaveLength(2);
  });

  it("sends a turn on the spot (facing change while blocked) once", () => {
    const { sender, sent, advance } = setup();
    sender.reset({ x: 10, y: 10, facing: Facing.DOWN, moving: false });
    sender.update({ x: 10, y: 10, facing: Facing.LEFT, moving: false });
    advance(60);
    sender.update({ x: 10, y: 10, facing: Facing.LEFT, moving: false });
    expect(sent).toHaveLength(1);
    expect(sent[0]).toMatchObject({ facing: Facing.LEFT, moving: false });
  });

  it("after reset (correction / snapshot) it sends nothing until the avatar moves again", () => {
    const { sender, sent, advance } = setup();
    sender.update(walking(10));
    advance(60);
    sender.reset({ x: 30, y: 30, facing: Facing.UP, moving: false });
    advance(60);
    sender.update({ x: 30, y: 30, facing: Facing.UP, moving: false });
    expect(sent).toHaveLength(1);
  });
});

describe("move sender settled", () => {
  it("is settled once the stop was sent, not before", () => {
    const { sender, advance } = setup();
    sender.update(walking(10));
    advance(16);
    const stopped = { ...walking(12), moving: false };
    sender.update(stopped);
    expect(sender.settled(stopped)).toBe(false);
    advance(50);
    sender.update(stopped);
    expect(sender.settled(stopped)).toBe(true);
  });
});

describe("move sender chords (I2, ruling R32)", () => {
  // A solid block [0,64)×[64,128); the avatar is above it, left of its right edge, holding down-right:
  // it slides right along the block's top, then turns diagonal once past the corner.
  const walk = createWalkModel({
    tile: 32,
    columns: 6,
    rows: 6,
    widthPx: 192,
    heightPx: 192,
    collision: [{ x: 0, y: 64, width: 64, height: 64 }],
  });

  for (const [startX, frameMs] of [
    [40, 16],
    [41, 16],
    [43, 7],
    [45, 33],
  ] as const) {
    it(`every chord between consecutive Moves passes the server check (start x=${startX}, ${frameMs} ms frames)`, () => {
      let t = 0;
      const sent: { x: number; y: number; moving: boolean }[] = [];
      const sender = createMoveSender({
        now: () => t,
        send: (m) => {
          sent.push(m);
          return sent.length;
        },
        canMove: (a, b) => walk.canMove(a, b),
      });
      let state: SelfState = { x: startX, y: 63.5, facing: Facing.DOWN, moving: false };
      sender.reset(state);
      const accepted = [{ x: Math.floor(state.x), y: Math.floor(state.y) }];
      let corrections = 0;
      for (let i = 0; i < 1200 / frameMs; i++) {
        t += frameMs;
        state = stepWithKeys((a, b) => walk.canMove(a, b), state, { dx: 1, dy: 1 }, frameMs);
        const before = sent.length;
        sender.update(state);
        for (const move of sent.slice(before)) {
          // The server judges each Move from its last accepted position.
          if (walk.canMove(accepted.at(-1)!, move)) accepted.push({ x: move.x, y: move.y });
          else corrections++;
        }
      }
      for (let i = 0; i < 5; i++) {
        t += 50;
        state = { ...state, moving: false };
        sender.update(state);
      }
      expect(state.x).toBeGreaterThan(100);
      expect(corrections).toBe(0);
      expect(sent.at(-1)?.moving).toBe(false);
    });
  }

  it("sends the turn point when the walk changes direction", () => {
    let t = 0;
    const sent: { x: number; y: number }[] = [];
    const sender = createMoveSender({
      now: () => t,
      send: (m) => sent.push(m),
      canMove: () => true,
    });
    sender.reset({ x: 10, y: 10, facing: Facing.DOWN, moving: false });
    let s: SelfState = { x: 10, y: 10, facing: Facing.RIGHT, moving: true };
    for (let i = 0; i < 4; i++) {
      t += 10;
      s = { ...s, x: s.x + 2 };
      sender.update(s);
    }
    t += 10;
    s = { ...s, y: s.y + 2, facing: Facing.DOWN };
    sender.update(s);
    expect(sent.map((m) => [m.x, m.y])).toContainEqual([18, 10]);
  });
});
