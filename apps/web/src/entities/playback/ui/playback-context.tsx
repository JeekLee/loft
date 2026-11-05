import { createContext, type ReactNode, useContext } from "react";
import { useStore } from "zustand";
import { createStore } from "zustand/vanilla";

import type { PlaybackSession, PlaybackStoreState } from "../model/playback-session";
import { DEFAULT_HALL_VOLUME, DEFAULT_STUDIO_VOLUME } from "../model/preferences";

const PlaybackContext = createContext<PlaybackSession | null>(null);

/** Inert state for readers outside a playback session (feature flag off): nothing plays. */
const inertStore = createStore<PlaybackStoreState>()(() => ({
  channelId: null,
  state: null,
  alignmentAvailable: false,
  presentedNowPlaying: null,
  player: "idle",
  volume: DEFAULT_STUDIO_VOLUME,
  hallVolume: DEFAULT_HALL_VOLUME,
  hallMuted: false,
}));

/** Provides the session the composition root created (`null` when `features.playback` is off). */
export function PlaybackProvider({ playback, children }: { playback: PlaybackSession | null; children: ReactNode }) {
  return <PlaybackContext.Provider value={playback}>{children}</PlaybackContext.Provider>;
}

/** The playback engine (`mountSoundCloud`, `analyser`, volumes, `store`), or `null` when playback is off. */
export function usePlayback(): PlaybackSession | null {
  return useContext(PlaybackContext);
}

/** Selects from the playback state (the inert default when playback is off). */
export function usePlaybackState<T>(selector: (state: PlaybackStoreState) => T): T {
  return useStore(usePlayback()?.store ?? inertStore, selector);
}
