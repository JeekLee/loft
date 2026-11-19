import { features } from "@/shared/config/features";
import { withEasels } from "./easels";
import { type AvatarManifest, loadAvatarManifest } from "@/entities/avatar";
import type { World, WorldFloor } from "@/entities/world";
import { recordClientEvent } from "@/shared/lib/telemetry";

import type { Interaction } from "./interaction";
import { createKeyboard } from "./keyboard";
import { createMapController, type MapController } from "./map-controller";
import type { MapModel, Point } from "./map-format";
import { loadMap as loadMapFile } from "./map-source";

/** What the map shows around the canvas: loading until the floor is drawn, an error with a retry. */
export type MapStatus = { kind: "loading" } | { kind: "ready" } | { kind: "error" };

/** The engine side (Phaser scene): textures for a map, then its display objects. */
export type MapRenderer = {
  /** Loads what drawing `map` needs (textures, fonts); rejects when it can't. */
  prepare(map: MapModel, manifest: AvatarManifest): Promise<void>;
  /** Draws the prepared map for `floor` (the floor number goes on the plate). */
  show(map: MapModel, floor: WorldFloor): void;
  /** Removes everything drawn for the current floor. */
  clear(): void;
};

export type MapSession = {
  controller(): MapController | null;
  manifest(): AvatarManifest | null;
  /** One frame: keys → prediction → Moves, and the interaction hint. */
  frame(dtMs: number): void;
  interact(): void;
  clickAt(point: Point): void;
  /** Loads the current floor again (the error state's retry button). */
  retry(): void;
  /** Removes the key listeners and the store subscription and stops everything; idempotent. */
  dispose(): void;
};

/**
 * Everything the world map does around the engine, without Phaser (so it is tested in jsdom): the window
 * keyboard, the store subscription that follows the floor (by floor id, map and studio room), loading the floor's map and the
 * avatar manifest (failures are recorded and shown with a retry; the next Snapshot retries too), and the
 * per-floor `MapController`. After `dispose()` nothing it owns can send or listen any more.
 */
export function createMapSession(options: {
  world: World;
  renderer: MapRenderer;
  target: Window;
  onStatus: (status: MapStatus) => void;
  onDoor: (target: string) => void;
  onEasel?: (slot: number) => void;
  onWindow?: (kind: "board" | "computer") => void;
  onHint: (hint: Interaction | null) => void;
  loadMap?: (mapId: string) => Promise<MapModel>;
  loadManifest?: () => Promise<AvatarManifest>;
}): MapSession {
  const { world, renderer, onStatus, onDoor, onHint } = options;
  const loadMap = options.loadMap ?? ((mapId: string) => loadMapFile(mapId));
  const loadManifest = options.loadManifest ?? (() => loadAvatarManifest());
  const { store } = world;

  let disposed = false;
  let controller: MapController | null = null;
  let manifest: AvatarManifest | null = null;
  let status: MapStatus | null = null;
  /** Bumped on every load and on dispose: a stale load never builds anything. */
  let generation = 0;
  let lastHint = "";

  const setStatus = (next: MapStatus) => {
    status = next;
    onStatus(next);
  };
  const setHint = (hint: Interaction | null) => {
    const key = JSON.stringify(hint);
    if (key === lastHint) return;
    lastHint = key;
    onHint(hint);
  };

  const drop = () => {
    controller?.dispose();
    controller = null;
    renderer.clear();
    setHint(null);
  };

  const load = (inPlace = false) => {
    const floor = store.getState().floor;
    const current = ++generation;
    if (inPlace) {
      controller?.dispose();
      controller = null;
      setHint(null);
    } else drop();
    if (floor === null) return;
    if (!inPlace) setStatus({ kind: "loading" });
    void (async () => {
      try {
        const [sourceMap, avatars] = await Promise.all([loadMap(floor.mapId), loadManifest()]);
        if (disposed || current !== generation) return;
        const map = withEasels(sourceMap, floor.number, features.studioEvents);
        await renderer.prepare(map, avatars);
        if (disposed || current !== generation) return;
        manifest = avatars;
        renderer.show(map, floor);
        controller = createMapController({ world, map, now: world.now, onDoor, onEasel: options.onEasel, onWindow: options.onWindow });
        setStatus({ kind: "ready" });
      } catch (error) {
        if (disposed || current !== generation) return;
        recordClientEvent("world_map_load_failed", { mapId: floor.mapId, reason: String(error) });
        setStatus({ kind: "error" });
      }
    })();
  };

  const keyboard = createKeyboard(options.target, { onInteract: () => controller?.interact() });
  const unsubscribe = store.subscribe((state, previous) => {
    if (
      state.floor?.floorId !== previous.floor?.floorId ||
      state.floor?.mapId !== previous.floor?.mapId ||
      state.studio?.studioId !== previous.studio?.studioId
    ) {
      const inPlace = state.studio !== null && state.studio.studioId === previous.studio?.studioId;
      if (inPlace) keyboard.reset();
      load(inPlace);
    }
    // A fresh Snapshot after a failure (reconnect, resync) is a good moment to try again.
    else if (status?.kind === "error" && state.snapshots !== previous.snapshots) load();
  });
  load();

  return {
    controller: () => controller,
    manifest: () => manifest,
    frame(dtMs) {
      if (disposed || !controller) return;
      controller.frame(dtMs, keyboard.direction());
      setHint(controller.hint());
    },
    interact() {
      if (!disposed) controller?.interact();
    },
    clickAt(point) {
      if (!disposed) controller?.clickAt(point);
    },
    retry() {
      if (!disposed) load();
    },
    dispose() {
      if (disposed) return;
      disposed = true;
      generation++;
      unsubscribe();
      keyboard.dispose();
      controller?.dispose();
      controller = null;
    },
  };
}
