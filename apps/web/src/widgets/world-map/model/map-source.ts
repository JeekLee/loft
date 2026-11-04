import { type MapModel, parseTiledMap, type TiledMap, type TiledTileset } from "./map-format";

/**
 * Where the maps come from: the repo-root `maps/` (M2a source files, read-only for the web). Vite bundles
 * them through `import.meta.glob` as lazy raw-text chunks, so the production build contains them without
 * copying or editing the files and only the floor being shown is fetched.
 */
const mapFiles = import.meta.glob<string>("../../../../../../maps/*.tmj", { query: "?raw", import: "default" });
const tilesetFiles = import.meta.glob<string>("../../../../../../maps/tilesets/*.tsj", {
  query: "?raw",
  import: "default",
});

const fileName = (path: string) => path.slice(path.lastIndexOf("/") + 1);

const byName = <T>(files: Record<string, T>) =>
  new Map(Object.entries(files).map(([path, value]) => [fileName(path), value] as const));

const maps = byName(mapFiles);
const tilesets = byName(tilesetFiles);

/** Map ids that exist (`FloorInfo.map_id`, e.g. "hall-1f"). */
export const knownMapIds = (): string[] => [...maps.keys()].map((name) => name.replace(/\.tmj$/, ""));

const cache = new Map<string, Promise<MapModel>>();

/** Loads and parses `maps/<mapId>.tmj` with its tilesets (cached per id). */
export function loadMap(mapId: string): Promise<MapModel> {
  const cached = cache.get(mapId);
  if (cached) return cached;
  const load = async () => {
    const mapText = maps.get(`${mapId}.tmj`);
    if (!mapText) throw new Error(`Unknown map ${mapId}`);
    const map = JSON.parse(await mapText()) as TiledMap;
    const sets = new Map<string, TiledTileset>();
    await Promise.all(
      map.tilesets.map(async (ref) => {
        const text = tilesets.get(fileName(ref.source));
        if (!text) throw new Error(`Unknown tileset ${ref.source} in map ${mapId}`);
        sets.set(ref.source, JSON.parse(await text()) as TiledTileset);
      }),
    );
    return parseTiledMap(mapId, map, (source) => sets.get(source)!);
  };
  const promise = load();
  promise.catch(() => cache.delete(mapId));
  cache.set(mapId, promise);
  return promise;
}
