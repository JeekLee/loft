import { createContext, type ReactNode, useContext, useLayoutEffect, useRef } from "react";
import { useStore } from "zustand";
import { createStore } from "zustand/vanilla";

import type { PlaybackSession, PlaybackStoreState } from "../model/playback-session";
import { DEFAULT_HALL_VOLUME, DEFAULT_STUDIO_VOLUME } from "../model/preferences";

const PlaybackContext = createContext<PlaybackSession | null>(null);

/** Inert state for readers outside a playback session in isolated compositions: nothing plays. */
const inertStore = createStore<PlaybackStoreState>()(() => ({
  channelId: null,
  state: null,
  preciseFallback: false, alignmentAvailable: false,
  presentedNowPlaying: null,
  player: "idle",
  volume: DEFAULT_STUDIO_VOLUME,
  hallVolume: DEFAULT_HALL_VOLUME,
  hallMuted: false,
}));

/** Provides the session the composition root created (nullable for isolated compositions). */
export function PlaybackProvider({ playback, children }: { playback: PlaybackSession | null; children: ReactNode }) {
  return <PlaybackContext.Provider value={playback}><SoundCloudHost />{children}</PlaybackContext.Provider>;
}

/** The playback engine (`mountSoundCloud`, `analyser`, volumes, `store`), or `null` in isolated compositions without a session. */
export function usePlayback(): PlaybackSession | null {
  return useContext(PlaybackContext);
}

/** Selects from the playback state (the inert fallback in isolated compositions without a session). */
export function usePlaybackState<T>(selector: (state: PlaybackStoreState) => T): T {
  return useStore(usePlayback()?.store ?? inertStore, selector);
}

/** Channel-owned engine: presentation cards may disappear while their outgoing audio is retained. */
function SoundCloudHost() {
  const playback = usePlayback();
  const channelId = usePlaybackState(s => s.channelId);
  return playback && channelId !== null ? <ChannelEngine key={channelId} playback={playback} /> : null;
}

function ChannelEngine({ playback }: { playback: PlaybackSession }) {
  const element = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    playback.mountSoundCloud(element.current);
    return () => playback.mountSoundCloud(null);
  }, [playback]);
  return <div ref={element} data-soundcloud-engine aria-hidden="true" />;
}
