import { createContext, type ReactNode, useContext } from "react";
import { useStore } from "zustand";

import type { World, WorldState } from "../model/world";

const WorldContext = createContext<World | null>(null);

/** Provides the world created by the app's composition root (its lifetime = the provider's). */
export function WorldProvider({ world, children }: { world: World; children: ReactNode }) {
  return <WorldContext.Provider value={world}>{children}</WorldContext.Provider>;
}

/** The world controller: commands (`sendChat`, `openElevator`, …) and `store` for non-React readers (the map). */
export function useWorld(): World {
  const world = useContext(WorldContext);
  if (world === null) throw new Error("useWorld needs a <WorldProvider>");
  return world;
}

/**
 * Selects from the world state. Select narrowly: `people` doesn't change on movement, `positions` does
 * (20 Hz) — React components must not select positions; the map subscribes to `world.store` directly.
 */
export function useWorldState<T>(selector: (state: WorldState) => T): T {
  return useStore(useWorld().store, selector);
}
