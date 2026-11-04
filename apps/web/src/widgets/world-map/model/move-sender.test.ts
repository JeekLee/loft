import { Facing } from "@loft/protocol";
import { describe, expect, it } from "vitest";

import { createMoveSender, MOVE_INTERVAL_MS } from "./move-sender";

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
