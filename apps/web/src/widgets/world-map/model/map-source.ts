import { type MapModel, parseTiledMap, type TiledMap } from "./map-format";

/**
 * Where the maps come from: the web-ready maps M2a generates into `public/assets/art/maps/<map_id>.json`
 * (`FloorInfo.map_id`, e.g. "hall-1f"), served as static files next to the art. Only the floor being shown is
 * fetched, once.
 */
export type ReadText = (url: string) => Promise<string>;

const fetchText: ReadText = async (url) => {
  const response = await fetch(url);
  if (!response.ok) throw new Error(`Map ${url}: HTTP ${response.status}`);
  return response.text();
};

export const mapUrlOf = (mapId: string) => `/assets/art/maps/${encodeURIComponent(mapId)}.json`;

const cache = new Map<string, Promise<MapModel>>();

/** Loads and parses a floor's map (cached per id; a failed load is retried next time). */
export function loadMap(mapId: string, readText: ReadText = fetchText): Promise<MapModel> {
  const cached = cache.get(mapId);
  if (cached) return cached;
  const promise = readText(mapUrlOf(mapId)).then((text) => parseTiledMap(mapId, JSON.parse(text) as TiledMap));
  promise.catch(() => cache.delete(mapId));
  cache.set(mapId, promise);
  return promise;
}
