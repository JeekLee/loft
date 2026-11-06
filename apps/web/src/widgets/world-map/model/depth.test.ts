import { describe, expect, it } from "vitest";

import { avatarDepth, DEPTH, labelDepth, propDepth, seatedDepth } from "./depth";
import type { MapProp } from "./map-format";
import { loadTestMap as loadMap } from "./testing/maps";

const prop = (over: Partial<MapProp>): MapProp => ({
  id: 1,
  name: "p",
  gid: 1,
  x: 0,
  y: 96,
  width: 32,
  height: 32,
  bottom: 128,
  kind: "standing",
  slot: null,
  ...over,
});

describe("depth (y sort by the feet line)", () => {
  it("keeps the interaction prompt above the lowest avatar's labels, bubbles and emotes", async () => {
    for (const id of ["hall-1f", "floor-template", "studio"]) {
      const map = await loadMap(id);
      expect(DEPTH.prompt).toBeGreaterThan(labelDepth(map.heightPx) + 0.2);
      expect(DEPTH.prompt).toBeGreaterThan(avatarDepth(map.heightPx));
    }
  });
  it("draws an avatar behind a prop whose foot line is lower, in front when its feet are lower", () => {
    const counter = prop({ bottom: 128 });
    expect(avatarDepth(127)).toBeLessThan(propDepth(counter));
    expect(avatarDepth(129)).toBeGreaterThan(propDepth(counter));
  });

  it("orders avatars among themselves by feet y", () => {
    expect(avatarDepth(100)).toBeLessThan(avatarDepth(101));
  });

  it("follows M2a's layer order: tiles, rugs, wall pieces, y-sorted, lights, night tint, labels", () => {
    expect(DEPTH.walls).toBeGreaterThan(DEPTH.floor);
    expect(propDepth(prop({ kind: "underlay", bottom: 999 }))).toBeGreaterThan(DEPTH.walls);
    expect(propDepth(prop({ kind: "underlay", bottom: 999 }))).toBeLessThan(avatarDepth(0));
    expect(propDepth(prop({ kind: "wall", bottom: 999 }))).toBeGreaterThan(propDepth(prop({ kind: "underlay" })));
    expect(propDepth(prop({ kind: "wall", bottom: 999 }))).toBeLessThan(avatarDepth(0));
    expect(DEPTH.light).toBeGreaterThan(avatarDepth(10_000));
    expect(DEPTH.night).toBeGreaterThan(DEPTH.light);
    expect(DEPTH.labels).toBeGreaterThan(DEPTH.night);
  });

  it("shades the frame over the night tint but under the labels (M2b)", () => {
    expect(DEPTH.vignette).toBeGreaterThan(DEPTH.night);
    expect(DEPTH.vignette).toBeLessThan(labelDepth(0));
  });

  it("draws a seated avatar just above its seat prop (hall-1f stools and booth)", async () => {
    const map = await loadMap("hall-1f");
    let withProp = 0;
    for (const seat of map.seats) {
      const depth = seatedDepth(map, seat);
      const under = map.props.find(
        (p) => p.kind === "standing" && seat.x >= p.x && seat.x < p.x + p.width && seat.y >= p.y && seat.y < p.bottom,
      );
      if (under) {
        withProp++;
        expect(depth).toBeGreaterThan(propDepth(under));
        expect(depth).toBeLessThan(propDepth(under) + 1);
      }
    }
    // Every hall seat sits on a prop (stools, booth, café chairs).
    expect(withProp).toBe(map.seats.length);
    // A seat with no prop under it: just above its cell's foot line.
    expect(seatedDepth({ ...map, props: [] }, { id: "x", x: 40, y: 40, facing: "down", group: null })).toBe(
      avatarDepth(64) + 0.5,
    );
  });
});

describe("explicit seat ownership and split furniture", () => {
  const seat = { id: "s", x: 16, y: 112, facing: "down" as const, group: null, seatOf: 7 };
  it("uses the linked chair even when a larger overlapping prop sorts lower", () => {
    const owner = prop({ id: 7 });
    const overlapping = prop({ id: 8, bottom: 192, height: 96 });
    expect(seatedDepth({ tile: 32, props: [overlapping, owner] }, seat)).toBe(propDepth(owner) + 0.5);
  });
  it("never guesses ownership from a containing bounding box", () => {
    expect(seatedDepth({ tile: 32, props: [prop({ bottom: 192 })] }, seat)).toBe(avatarDepth(128) + 0.5);
  });
  it.each(["down", "up", "left", "right"] as const)("places the %s sitter between its parts", (facing) => {
    const back = prop({ id: 7, seatPart: "back", partFacing: facing });
    const front = prop({ id: 8, seatOf: 7, seatPart: "front", partFacing: facing });
    const depth = seatedDepth({ tile: 32, props: [front, back] }, { ...seat, facing });
    expect(depth).toBe(avatarDepth(128) - 0.5);
    expect(propDepth(facing === "up" ? front : back)).toBeLessThan(depth);
    expect(propDepth(facing === "up" ? back : front)).toBeGreaterThan(depth);
    for (const part of [front, back]) {
      expect(avatarDepth(127)).toBeLessThan(propDepth(part));
      expect(avatarDepth(128)).toBeGreaterThan(propDepth(part));
      expect(avatarDepth(129)).toBeGreaterThan(propDepth(part));
      expect(labelDepth(0)).toBeGreaterThan(propDepth(part));
    }
  });
});

it("keeps every real split seat between its oriented furniture parts", async () => {
  for (const id of ["hall-1f", "floor-template", "studio"]) {
    const map = await loadMap(id);
    for (const seat of map.seats) {
      const owner = map.props.find(p => p.id === seat.seatOf)!;
      const body = seatedDepth(map, seat);
      if (owner.seatPart === "back") {
        const front = map.props.find(p => p.seatOf === owner.id)!;
        expect(owner.partFacing).toBe(seat.facing);
        expect(front.partFacing).toBe(seat.facing);
        const [far, near] = seat.facing === "up" ? [front, owner] : [owner, front];
        expect(propDepth(far)).toBeLessThan(body);
        expect(propDepth(near)).toBeGreaterThan(body);
      } else {
        expect(body).toBeGreaterThan(propDepth(owner));
      }
    }
  }
});
