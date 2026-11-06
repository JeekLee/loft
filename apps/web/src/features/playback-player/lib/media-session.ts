import { soundCloudArtworkUrl, soundCloudLabels } from "@/shared/lib/soundcloud";
import type { FetchMedia, PlaybackSession } from "@/entities/playback";

/** Local listening controls only: the shared timeline is never paused or sought. */
export function createMediaSession(options: {
  target?: MediaSession | null;
  metadata?: (value: MediaMetadataInit) => MediaMetadata;
  setMuted(muted: boolean): void;
  recover?(): void;
}) {
  const target = options.target === undefined ? globalThis.navigator?.mediaSession : options.target;
  const metadata = options.metadata ?? ((value: MediaMetadataInit) => new MediaMetadata(value));
  const setHandler = (action: MediaSessionAction, handler: MediaSessionActionHandler | null) => {
    // Chromium versions can expose Media Session while not supporting every action.
    try { target?.setActionHandler(action, handler); } catch { /* Unsupported action. */ }
  };
  for (const action of ["seekto", "seekbackward", "seekforward", "previoustrack", "nexttrack", "stop"] as const) setHandler(action, null);
  setHandler("play", () => { options.setMuted(false); options.recover?.(); });
  setHandler("pause", () => options.setMuted(true));
  let lastMetadata = "";
  return {
    update(value: MediaMetadataInit | null, playing: boolean, muted: boolean) {
      if (!target) return;
      const key = JSON.stringify(value);
      if (key !== lastMetadata) {
        target.metadata = value === null ? null : metadata(value);
        lastMetadata = key;
      }
      target.playbackState = value === null ? "none" : playing && !muted ? "playing" : "paused";
    },
    dispose() {
      if (target) { target.metadata = null; target.playbackState = "none"; }
      setHandler("play", null);
      setHandler("pause", null);
    },
  };
}

export type MediaSessionPlayback = Pick<PlaybackSession, "store" | "setVolume" | "setHallMuted"> & Partial<Pick<PlaybackSession, "recover">>;

/** Bound to the socket lifetime; leaving clears metadata and pending cover requests cannot restore it. */
export function bindPlaybackMediaSession(playback: MediaSessionPlayback, studioName: () => string, fetchMedia: FetchMedia) {
  if (!globalThis.navigator?.mediaSession) return { refresh() {}, dispose() {} };
  let disposed = false;
  let coverItem: string | null = null;
  let cover: string | null = null;
  let generation = 0;
  let lastStudioVolume = playback.store.getState().volume || 0.8;
  const media = createMediaSession({ recover: () => playback.recover?.("media-play"), setMuted(muted) {
    const state = playback.store.getState();
    if (!state.presentedNowPlaying) return;
    if (state.channelId === "hall") playback.setHallMuted(muted);
    else {
      if (muted && state.volume > 0) lastStudioVolume = state.volume;
      playback.setVolume(muted ? 0 : lastStudioVolume);
    }
  } });
  const refresh = () => {
    if (disposed) return;
    const state = playback.store.getState();
    const item = state.player === "idle" ? undefined : state.presentedNowPlaying?.item;
    if (state.volume > 0) lastStudioVolume = state.volume;
    const id = item?.itemId ?? null;
    if (id !== coverItem) {
      coverItem = id;
      cover = null;
      const mine = ++generation;
      if (item?.hasCover && item.source === "UPLOAD") {
        void fetchMedia(item.itemId).then((value) => {
          if (disposed || mine !== generation) return;
          cover = value.coverUrl;
          refresh();
        }, () => { /* Artwork failure must not affect audio. */ });
      }
    }
    const artwork = cover ?? item?.thumbnailUrl ?? (item?.source === "SOUNDCLOUD" ? soundCloudArtworkUrl(state.soundCloudMetadata) : null);
    const labels = item?.source === "SOUNDCLOUD" ? soundCloudLabels(item.title, state.soundCloudMetadata?.user?.username ?? item.addedBy.name) : { title: item?.title, artist: item?.addedBy.name };
    media.update(item ? {
      ...labels,
      album: `Loft · ${state.channelId === "hall" ? "1층" : studioName()}`,
      // The API provides one image URL with no dimensions; do not invent image sizes.
      artwork: artwork ? [{ src: artwork }] : [],
    } : null, state.player === "playing", state.channelId === "hall" ? state.hallMuted || state.hallVolume === 0 : state.volume === 0);
  };
  const off = playback.store.subscribe(refresh);
  refresh();
  return { refresh, dispose() { disposed = true; generation++; off(); media.dispose(); } };
}
