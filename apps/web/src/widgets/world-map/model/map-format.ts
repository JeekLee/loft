/**
 * Tiled map format → the map model the widget uses. This is the only module that knows the Tiled JSON shape:
 * the web-ready maps `apps/web/public/assets/art/maps/<map>.json` (M2a R24: embedded tilesets, image paths
 * relative to `assets/art/`), generated from the `maps/*.tmj` sources the server reads.
 *
 * GIDs are resolved through the map's own tileset list (firstgid ranges + tile ids), never by numeric literals.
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
  /** Studio door props carry their door `slot` (floor template, M4); null otherwise. */
  slot: number | null;
  /** Split seat furniture; the original owner carries the back part. */
  seatPart?: "back" | "front";
  partFacing?: SeatFacing;
  seatOf?: number;
};

export type MapSeat = { id: string; x: number; y: number; facing: SeatFacing; group: string | null; seatOf?: number | null };
export type MapDoor = { id: number; rect: Rect; target: string; slot: number | null };
export type MapLight = { x: number; y: number; rgb: number; radius: number; intensity: number };
/** Where the engine writes a studio's name (floor template, paired with the door by `slot`). */
export type MapNameplate = { slot: number; rect: Rect };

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
  /** Client-only window interaction rectangles, at most one of each per map. */
  boards: Rect[];
  computers: Rect[];
  /** Client-only, non-colliding door easels, installed only on 2F+ under the events flag. */
  easels?: { slot: number; rect: Rect }[];
  seats: MapSeat[];
  lights: MapLight[];
  /** Where the floor number is drawn (floor template). */
  floorLabels: Rect[];
  /** M4: studio name plates by door slot (floor template). */
  nameplates: MapNameplate[];
  /** M4: the studio map's booth (closed until M6: the walk treats it as blocked, like the server). */
  booths: Rect[];
  /** Every named tile of the map's tilesets, `<tileset>/<tile name>` → gid (loft-art: resolve by name, never by number). */
  tileGids: ReadonlyMap<string, number>;
  /** Image of every named tile (`tileGids` values), placed on the map or not (e.g. door state sprites). */
  tileImages: ReadonlyMap<number, TileImage>;
  /** Photo area in sprite pixels, published by the art pipeline. */
  tilePhotoRects?: ReadonlyMap<number, Rect>;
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
  tilesets: (TiledTileset & { firstgid: number })[];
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

/** Web URL of a tileset image: web-ready map paths are relative to `assets/art/` (served from `public/`). */
export function webUrlOf(imagePath: string): string {
  if (imagePath.startsWith("/") || imagePath.includes("..")) throw new Error(`Unexpected tileset image path: ${imagePath}`);
  return `/assets/art/${imagePath}`;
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

/** Builds the map model from a web-ready map (tilesets embedded). */
export function parseTiledMap(id: string, map: TiledMap): MapModel {
  const tile = map.tilewidth;
  const sets = map.tilesets.map((set) => ({ firstgid: set.firstgid, set })).sort((a, b) => b.firstgid - a.firstgid);

  const tileProps = new Map<number, TiledProperty[] | undefined>();
  const tiles = new Map<number, TileImage>();
  const imageOf = (gid: number): { image: TileImage; properties: TiledProperty[] | undefined } => {
    const owner = sets.find((s) => gid >= s.firstgid);
    if (!owner) throw new Error(`gid ${gid} has no tileset in map ${id}`);
    const localId = gid - owner.firstgid;
    const set = owner.set;
    const entry = set.tiles?.find((t) => t.id === localId);
    if (set.image !== undefined && set.columns > 0) {
      return {
        image: {
          kind: "frame",
          url: webUrlOf(set.image),
          frame: localId,
          columns: set.columns,
          tileWidth: set.tilewidth,
          tileHeight: set.tileheight,
        },
        properties: entry?.properties,
      };
    }
    if (entry?.image !== undefined) {
      return {
        image: { kind: "image", url: webUrlOf(entry.image), width: entry.imagewidth ?? tile, height: entry.imageheight ?? tile },
        properties: entry.properties,
      };
    }
    throw new Error(`gid ${gid} (tileset ${set.name}, tile ${localId}) has no image`);
  };
  const resolve = (rawGid: number): number => {
    const gid = rawGid & GID_MASK;
    if (gid === 0 || tiles.has(gid)) return gid;
    const { image, properties } = imageOf(gid);
    tileProps.set(gid, properties);
    tiles.set(gid, image);
    return gid;
  };

  const tileGids = new Map<string, number>();
  const tileImages = new Map<number, TileImage>();
  const tilePhotoRects = new Map<number, Rect>();
  for (const { firstgid, set } of sets) {
    for (const entry of set.tiles ?? []) {
      const name = property(entry.properties, "name");
      if (typeof name !== "string") continue;
      const gid = firstgid + entry.id;
      tileGids.set(`${set.name}/${name}`, gid);
      tileImages.set(gid, imageOf(gid).image);
      const raw = property(entry.properties, "photoRect");
      if (typeof raw === "string") {
        const parts = raw.split(",").map(Number);
        const [x, y, width, height] = parts;
        if (parts.length === 4 && parts.every(Number.isFinite) && x! >= 0 && y! >= 0 && width! > 0 && height! > 0) {
          tilePhotoRects.set(gid, { x: x!, y: y!, width: width!, height: height! });
        }
      }
    }
  }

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
    const slot = property(o.properties, "slot");
    // Tile objects are anchored bottom-left: y is the bottom edge.
    return [
      {
        id: o.id,
        name: o.name ?? "",
        gid,
        x: o.x,
        y: o.y - height,
        width,
        height,
        bottom: o.y,
        kind,
        slot: typeof slot === "number" ? slot : null,
        seatPart: property(p, "seatPart") as MapProp["seatPart"],
        partFacing: property(p, "partFacing") as SeatFacing | undefined,
        seatOf: typeof property(o.properties, "seatOf") === "number" ? Number(property(o.properties, "seatOf")) : undefined,
      },
    ];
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
      seatOf: typeof property(o.properties, "seatOf") === "number" ? Number(property(o.properties, "seatOf")) : null,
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
    doors: objects("door").map((o) => {
      const slot = property(o.properties, "slot");
      return {
        id: o.id,
        rect: rectOf(o),
        target: String(property(o.properties, "target") ?? ""),
        slot: typeof slot === "number" ? slot : null,
      };
    }),
    elevators: objects("elevator").map(rectOf),
    boards: objects("board").map(rectOf),
    computers: objects("computer").map(rectOf),
    seats,
    lights,
    floorLabels: objects("floorLabel").map(rectOf),
    nameplates: objects("nameplate").flatMap((o) => {
      const slot = property(o.properties, "slot");
      return typeof slot === "number" ? [{ slot, rect: rectOf(o) }] : [];
    }),
    booths: objects("booth").map(rectOf),
    tileGids,
    tileImages,
    tilePhotoRects,
  };
}
