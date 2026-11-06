import { describe, expect, it } from "vitest";

import { rgbOf, seatIdOf, webUrlOf } from "./map-format";
import { loadMap } from "./map-source";
import { loadTestMap } from "./testing/maps";

describe("map format (Tiled .tmj + .tsj)", () => {
  it("serves tileset images from the web public dir", () => {
    expect(webUrlOf("tiles/interior.png")).toBe("/assets/art/tiles/interior.png");
    expect(() => webUrlOf("../art/x.png")).toThrow();
  });

  it("reads light colors as #AARRGGBB", () => {
    expect(rgbOf("#ffffa94d")).toBe(0xffa94d);
  });

  it("seat id is the Tiled object id (R25)", () => {
    expect(seatIdOf({ id: 52 })).toBe("52");
  });

  it("loads hall-1f: size, tile layers, props by tileset name, seats, doors, elevator, lights", async () => {
    const map = await loadTestMap("hall-1f");
    expect([map.columns, map.rows, map.widthPx, map.heightPx]).toEqual([14, 8, 448, 256]);
    expect(map.layers.map((l) => l.name)).toEqual(["floor", "walls"]);
    for (const layer of map.layers) {
      for (const gid of layer.gids) if (gid !== 0) expect(map.tiles.get(gid)).toBeDefined();
    }

    const counter = map.props.find((p) => p.name === "bar-counter")!;
    expect(map.tiles.get(counter.gid)).toEqual({
      kind: "image",
      url: "/assets/art/props/lpbar/bar-counter.png",
      width: 32,
      height: 32,
    });
    // Tiled anchors tile objects bottom-left: (256, 128) bottom → top-left (256, 96).
    expect(counter).toMatchObject({ x: 256, y: 96, bottom: 128, kind: "standing" });
    expect(map.props.find((p) => p.name === "elevator")?.kind).toBe("wall");
    expect(map.props.find((p) => p.name === "pendant-dome")?.kind).toBe("wall");

    expect(map.seats.map((seat) => seat.id)).toEqual(["52", "53", "54", "55", "56"]);
    expect(map.seats[0]).toEqual({ id: "52", x: 272, y: 141, facing: "up", group: "bar", seatOf: 19 });
    expect(map.doors.map((d) => d.target)).toEqual(["elevator", "public-studio:1", "public-studio:2"]);
    expect(map.elevators).toEqual([{ x: 32, y: 32, width: 64, height: 64 }]);
    expect(map.lights[1]).toEqual({ x: 344, y: 34, rgb: 0xffa94d, radius: 96, intensity: 0.7 });
    expect(map.spawns).toHaveLength(1);
  });

  it("loads floor-template with its four studio doors", async () => {
    const map = await loadTestMap("floor-template");
    expect(map.doors.filter((d) => d.target.startsWith("studio:"))).toHaveLength(4);
    expect(map.doors.find((d) => d.target === "studio:3")?.slot).toBe(3);
    expect(map.floorLabels).toHaveLength(1);
  });

  it("M4: floor-template nameplates by slot, door props with their slot, every tile findable by tileset + name", async () => {
    const map = await loadTestMap("floor-template");
    expect(map.nameplates.map((p) => p.slot)).toEqual([1, 2, 3, 4]);
    expect(map.nameplates[0]).toEqual({ slot: 1, rect: { x: 133, y: 38, width: 22, height: 8 } });
    expect(map.props.filter((p) => p.slot !== null).map((p) => [p.name, p.slot])).toEqual([
      ["studio-door-empty", 1],
      ["studio-door-empty", 2],
      ["studio-door-empty", 3],
      ["studio-door-empty", 4],
    ]);
    // Not placed on the map, still resolvable (the engine swaps door sprites by name).
    const gid = map.tileGids.get("fixtures/studio-door-locked-mint");
    expect(gid).toBeDefined();
    expect(map.tileImages.get(gid!)).toEqual({
      kind: "image",
      url: "/assets/art/fixtures/studio-door-locked-mint.png",
      width: 32,
      height: 64,
    });
    expect(map.tileGids.get("fixtures/studio-door-empty")).toBe(map.props.find((p) => p.slot === 1)?.gid);
  });

  it("M4: the studio map's exit door and booth", async () => {
    const map = await loadTestMap("studio");
    expect(map.doors.map((d) => d.target)).toEqual(["exit"]);
    expect(map.booths).toEqual([{ x: 224, y: 64, width: 64, height: 160 }]);
    expect(map.nameplates).toEqual([]);
  });

  it("fetches /assets/art/maps/<id>.json and retries a failed load", async () => {
    const urls: string[] = [];
    await expect(
      loadMap("nope", async (url) => {
        urls.push(url);
        throw new Error("404");
      }),
    ).rejects.toThrow("404");
    await expect(loadMap("nope", async () => "{")).rejects.toThrow();
    expect(urls).toEqual(["/assets/art/maps/nope.json"]);
  });
});


it("resolves every seat to its explicit prop and both split parts", async () => {
  for (const id of ["hall-1f", "floor-template", "studio"]) {
    const map = await loadTestMap(id);
    for (const seat of map.seats) {
      const owner = map.props.find((p) => p.id === seat.seatOf)!;
      expect(owner.kind).toBe("standing");
      if (id === "studio") {
        expect(owner.seatPart).toBe("back");
        expect(owner.partFacing).toBe(seat.facing);
        const front = map.props.find((p) => p.seatOf === owner.id)!;
        expect(front.seatPart).toBe("front");
        expect(front.partFacing).toBe(seat.facing);
      }
    }
  }
});

 it("parses client-only board and laptop rectangles", async () => {
  expect((await loadTestMap("hall-1f")).boards).toEqual([{ x: 160, y: 34, width: 32, height: 48 }]);
  expect((await loadTestMap("studio")).computers).toEqual([{ x: 112, y: 61, width: 32, height: 20 }]);
  expect((await loadTestMap("floor-template")).boards).toEqual([]);
});
