/**
 * Tiled map format → the map model the widget uses. This is the only module that knows the Tiled JSON shape
 * (`.tmj` + external `.tsj` tilesets, M2a A5) so a change of the map files (M2a A6: web-ready maps with
 * embedded tilesets) only touches this file and `map-source.ts`.
 *
 * GIDs are resolved through the map's tileset list (firstgid ranges), never by numeric literals.
 */

export type Rect = { x: number; y: number; width: number; height: number };
export type Point = { x: number; y: number };
export type SeatFacing = "up" | "down" | "left" | "right";

/** A tile image: a frame of a grid tileset image or a whole image of an image-collection tileset. */
export type TileImage =
  | { kind: "frame"; url: string; frame: number; columns: number; tileWidth: number; tileHeight: number }
  | { kind: "image"; url: string; width: number; height: number };

export type TileLayer = { name: string; width: number; height: number; gids: number[] };

export type PropKind = "underlay" | "wall" | "standing";

export type MapProp = {
  id: number;
  name: string;
  gid: number;
  /** Top-left corner in map pixels (Tiled anchors tile objects bottom-left; converted here). */
  x: number;
  y: number;
  width: number;
  height: number;
  /** Bottom edge (the line the prop stands on): its depth key. */
  bottom: number;
  kind: PropKind;
};

export type MapSeat = { id: string; x: number; y: number; facing: SeatFacing; group: string | null };
export type MapDoor = { id: number; rect: Rect; target: string };
export type MapLight = { x: number; y: number; rgb: number; radius: number; intensity: number };

export type MapModel = {
  id: string;
  tile: number;
  columns: number;
  rows: number;
  widthPx: number;
  heightPx: number;
  layers: TileLayer[];
  /** Image of every gid used by a tile layer or a prop. */
  tiles: ReadonlyMap<number, TileImage>;
  props: MapProp[];
  collision: Rect[];
  spawns: Rect[];
  doors: MapDoor[];
  elevators: Rect[];
  seats: MapSeat[];
  lights: MapLight[];
};

type TiledProperty = { name: string; type?: string; value: unknown };
type TiledObject = {
  id: number;
  name?: string;
  type?: string;
  x: number;
  y: number;
  width?: number;
  height?: number;
  gid?: number;
  point?: boolean;
  properties?: TiledProperty[];
};
type TiledLayer =
  | { type: "tilelayer"; name: string; width: number; height: number; data: number[] }
  | { type: "objectgroup"; name: string; objects: TiledObject[] };
export type TiledMap = {
  width: number;
  height: number;
  tilewidth: number;
  tileheight: number;
  layers: TiledLayer[];
  tilesets: { firstgid: number; source: string }[];
};
type TiledTile = {
  id: number;
  image?: string;
  imagewidth?: number;
  imageheight?: number;
  properties?: TiledProperty[];
};
export type TiledTileset = {
  name: string;
  columns: number;
  image?: string;
  tilewidth: number;
  tileheight: number;
  tilecount: number;
  tiles?: TiledTile[];
};

/** Tiled stores flip/rotation flags in the top bits of a gid. */
const GID_MASK = 0x0fffffff;

/** Seat id = the Tiled object id as a decimal string (ruling R25, same rule as the server's map loader). */
export const seatIdOf = (object: { id: number }): string => String(object.id);

/**
 * Web URL of an image referenced by a tileset: the art lives in `apps/web/public/`, which Vite serves at `/`
 * (`../../apps/web/public/assets/art/tiles/interior.png` → `/assets/art/tiles/interior.png`).
 */
export function webUrlOf(imagePath: string): string {
  const marker = "public/";
  const at = imagePath.lastIndexOf(marker);
  if (at < 0) throw new Error(`Tileset image outside apps/web/public: ${imagePath}`);
  return `/${imagePath.slice(at + marker.length)}`;
}

const property = (props: TiledProperty[] | undefined, name: string): unknown =>
  props?.find((p) => p.name === name)?.value;

/** `#AARRGGBB` (Tiled color property) → 0xRRGGBB. */
export function rgbOf(color: string): number {
  const hex = color.replace("#", "");
  return Number.parseInt(hex.length === 8 ? hex.slice(2) : hex, 16);
}

const rectOf = (o: TiledObject): Rect => ({ x: o.x, y: o.y, width: o.width ?? 0, height: o.height ?? 0 });

const SEAT_FACINGS: readonly SeatFacing[] = ["up", "down", "left", "right"];

/**
 * Builds the map model. `tilesetOf(source)` returns the parsed external tileset named by the map's
 * `tilesets[].source` (e.g. `tilesets/lpbar.tsj`).
 */
export function parseTiledMap(id: string, map: TiledMap, tilesetOf: (source: string) => TiledTileset): MapModel {
  const tile = map.tilewidth;
  const sets = map.tilesets
    .map((ref) => ({ firstgid: ref.firstgid, set: tilesetOf(ref.source) }))
    .sort((a, b) => b.firstgid - a.firstgid);

  const tileProps = new Map<number, TiledProperty[] | undefined>();
  const tiles = new Map<number, TileImage>();
  const resolve = (rawGid: number): number => {
    const gid = rawGid & GID_MASK;
    if (gid === 0 || tiles.has(gid)) return gid;
    const owner = sets.find((s) => gid >= s.firstgid);
    if (!owner) throw new Error(`gid ${gid} has no tileset in map ${id}`);
    const localId = gid - owner.firstgid;
    const set = owner.set;
    const entry = set.tiles?.find((t) => t.id === localId);
    tileProps.set(gid, entry?.properties);
    if (set.image !== undefined && set.columns > 0) {
      tiles.set(gid, {
        kind: "frame",
        url: webUrlOf(set.image),
        frame: localId,
        columns: set.columns,
        tileWidth: set.tilewidth,
        tileHeight: set.tileheight,
      });
    } else if (entry?.image !== undefined) {
      tiles.set(gid, {
        kind: "image",
        url: webUrlOf(entry.image),
        width: entry.imagewidth ?? tile,
        height: entry.imageheight ?? tile,
      });
    } else {
      throw new Error(`gid ${gid} (tileset ${set.name}, tile ${localId}) has no image`);
    }
    return gid;
  };

  const layers: TileLayer[] = [];
  const objects = (name: string): TiledObject[] => {
    const layer = map.layers.find((l) => l.type === "objectgroup" && l.name === name);
    return layer?.type === "objectgroup" ? layer.objects : [];
  };

  for (const layer of map.layers) {
    if (layer.type !== "tilelayer") continue;
    layers.push({ name: layer.name, width: layer.width, height: layer.height, gids: layer.data.map(resolve) });
  }

  const props: MapProp[] = objects("props").flatMap((o) => {
    if (o.gid === undefined) return [];
    const gid = resolve(o.gid);
    const p = tileProps.get(gid);
    const width = o.width ?? tile;
    const height = o.height ?? tile;
    const kind: PropKind = property(p, "underlay")
      ? "underlay"
      : property(p, "wallMounted") || property(p, "ceiling")
        ? "wall"
        : "standing";
    // Tile objects are anchored bottom-left: y is the bottom edge.
    return [{ id: o.id, name: o.name ?? "", gid, x: o.x, y: o.y - height, width, height, bottom: o.y, kind }];
  });

  const seats: MapSeat[] = objects("seat").map((o) => {
    const facing = property(o.properties, "facing");
    const group = property(o.properties, "group");
    const rect = rectOf(o);
    return {
      id: seatIdOf(o),
      // A point, or the centre of a ≤ 1-tile rect.
      x: rect.x + rect.width / 2,
      y: rect.y + rect.height / 2,
      facing: SEAT_FACINGS.includes(facing as SeatFacing) ? (facing as SeatFacing) : "down",
      group: typeof group === "string" && group.length > 0 ? group : null,
    };
  });

  const lights: MapLight[] = objects("light").map((o) => ({
    x: o.x,
    y: o.y,
    rgb: rgbOf(String(property(o.properties, "color") ?? "#ffffffff")),
    radius: Number(property(o.properties, "radius") ?? tile),
    intensity: Number(property(o.properties, "intensity") ?? 0.5),
  }));

  return {
    id,
    tile,
    columns: map.width,
    rows: map.height,
    widthPx: map.width * tile,
    heightPx: map.height * map.tileheight,
    layers,
    tiles,
    props,
    collision: objects("collision").map(rectOf),
    spawns: objects("spawn").map(rectOf),
    doors: objects("door").map((o) => ({ id: o.id, rect: rectOf(o), target: String(property(o.properties, "target") ?? "") })),
    elevators: objects("elevator").map(rectOf),
    seats,
    lights,
  };
}
