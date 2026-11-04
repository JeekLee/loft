import type { MapModel } from "../map-format";
import { loadMap, mapUrlOf } from "../map-source";

/**
 * Test helper: reads the committed web-ready maps and conformance vectors through Vite's glob import, so the
 * tests check the exact files the browser fetches. Imported only by `*.test.ts`.
 */
const webMaps = import.meta.glob<string>("../../../../../public/assets/art/maps/*.json", {
  query: "?raw",
  import: "default",
  eager: true,
});
const vectors = import.meta.glob<string>("../../../../../../../maps/conformance/*.walk.json", {
  query: "?raw",
  import: "default",
  eager: true,
});

const byFileName = (files: Record<string, string>, name: string) => {
  const entry = Object.entries(files).find(([path]) => path.endsWith(`/${name}`));
  if (!entry) throw new Error(`no file ${name}`);
  return entry[1];
};

export const testMapIds = (): string[] =>
  Object.keys(webMaps)
    .map((path) => path.slice(path.lastIndexOf("/") + 1).replace(/\.json$/, ""))
    .sort();

export const loadTestMap = (mapId: string): Promise<MapModel> =>
  loadMap(mapId, async (url) => {
    if (url !== mapUrlOf(mapId)) throw new Error(url);
    return byFileName(webMaps, `${mapId}.json`);
  });

export type WalkVector = {
  model: string;
  width: number;
  height: number;
  tile: number;
  collision: [number, number, number, number][];
  rows: string[];
  blockedCells: [number, number][];
  blockedSteps: [[number, number], [number, number]][];
  doorCells: { target: string; slot?: number; cells: [number, number][] }[];
  spawnCells: [number, number][];
  seatCells: { cell: [number, number]; point: [number, number]; facing: string; group?: string }[];
};

export const walkVectorOf = (mapId: string): WalkVector => JSON.parse(byFileName(vectors, `${mapId}.walk.json`)) as WalkVector;
