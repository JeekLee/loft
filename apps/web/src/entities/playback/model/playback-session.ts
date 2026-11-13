import { createStore, type StoreApi } from "zustand/vanilla";

import type { SCSound } from "@/shared/lib/soundcloud";
import { createDriftCorrector, expectedPositionMs } from "@/shared/lib/playback";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { HALL_CHANNEL } from "./channel";
import type { AudioTrackPlayer, PreciseAudioTrackPlayer, FetchMedia, PlayerEvent, TrackPlayer, VideoPlayer } from "./ports";
import { createPlaybackPreferences, type KeyValueStorage } from "./preferences";
import type { ChannelId, NowPlaying, PlaybackMedia, PlaybackState } from "./types";

/** Ruling R38: an offset estimate that moves by more than this re-checks the position at once. */
export const OFFSET_REALIGN_MS = 50;
/** R43: tolerate clock-estimate error at the server end; the wire has no completion reason. */
const NATURAL_END_TOLERANCE_MS = 250;
/** Ruling R3: a song that ended here with no new state within this long makes the client ask (`RequestPlayback`). */
export const ENDED_REQUEST_AFTER_MS = 3000;
/** Plan P7: a media URL is refreshed this long before it expires. */
export const MEDIA_REFRESH_BEFORE_MS = 60_000;
/** A failed refresh is retried after 1 s, 2 s, 4 s … (capped), until the URL expires (review M1). */
const REFRESH_RETRY_FIRST_MS = 1000;
const REFRESH_RETRY_MAX_MS = 15_000;

/**
 * - `idle`: nothing to play here (no channel, empty queue, the song is over);
 * - `waiting`: loaded, the song starts for this listener in the future (the 1.5 s lead);
 * - `loading`: asked the player to play (media URL, buffering);
 * - `playing`, `blocked` (autoplay policy, 소리 켜기), `unplayable` (see `PlayerEvent`).
 */
export type PlayerStatus = "idle" | "waiting" | "loading" | "playing" | "blocked" | "unplayable" | "snippet";

export type PlaybackStoreState = {
  /** The channel of where I am (`studio:<id>`, `hall`), `null` elsewhere. */
  channelId: ChannelId | null;
  /** The latest state of that channel, `null` until the server sends one. */
  state: PlaybackState | null;
  /** Item whose player/container is still active, including the natural outgoing audible tail (R39). */
  presentedNowPlaying: NowPlaying | null;
  /** Metadata snapshot for the presented occurrence, retained through its listener-delay tail. */
  presentedPlaylistState?: PlaybackState | null;
  player: PlayerStatus;
  /** Optional provider metadata for the active SoundCloud item, before/without READY absent. */
  soundCloudMetadata?: SCSound | null;
  /** False until precise decode is ready, and on any media-element fallback. */
  alignmentAvailable: boolean;
  /** Explicit precise-player failure, distinct from normal initial decoding. */
  preciseFallback: boolean;
  /** Studio volume 0..1 (plan default 0.8), this browser only. */
  volume: number;
  /** Hall volume 0..1 (ruling R11 default 0.3) and mute, this browser only. */
  hallVolume: number;
  hallMuted: boolean;
};

export type PlaybackUnlock = { report(source: string, resume: () => void): void; clear(source: string): void };

export type PlaybackSessionOptions = {
  now: () => number;
  /** `serverClock − clientClock` (ms), `null` before the first Pong. */
  clockOffset: () => number | null;
  /** Sends `RequestPlayback` (ruling R3). */
  requestPlayback: () => void;
  fetchMedia: FetchMedia;
  soundcloud?: VideoPlayer;
  audio: AudioTrackPlayer;
  preciseAudio?: PreciseAudioTrackPlayer;
  /** The shared 소리 켜기 state (`shared/lib/audio`). */
  unlock: PlaybackUnlock;
  storage: KeyValueStorage | null;
};

export type PlaybackDebugView = {
  /** The player's own position (ms), `null` when not playing. */
  positionMs(): number | null;
  channelId(): string | null;
  itemId(): string | null;
  /** The precise mp3 decoder's thread (M21 P3): "worker", or "main" after a recorded fallback; null when not in use. */
  decoderThread(): string | null;
};

export type PlaybackSession = {
  store: StoreApi<PlaybackStoreState>;
  /** Where I am now (from the world: `channelOf`). */
  setChannel(channelId: ChannelId | null): void;
  /** Older/other-channel states are dropped; equal versions only prompt recovery. */
  receive(state: PlaybackState): void;
  /** The world (re)join finished: ask for the current state (ruling R3). */
  worldJoined(): void;
  /** Retry a stalled current item; pointerdown/media-play are synchronous gesture paths. */
  recover(reason: string): void;
  /** Tab visibility: visible again = ask for the state and measure drift at once (ruling R7). */
  visibilityChanged(visible: boolean): void;
  /**
   * The clock offset estimate changed (a new Pong). Movement of more than 50 ms since the last player alignment
   * checks the position at once with the finer threshold (ruling R38, KI-037).
   */
  clockOffsetChanged(): void;
  /** The now-playing panel's container for the SoundCloud player (P8). */
  mountSoundCloud(element: HTMLElement | null): void;
  /** The mp3 analyser for the visualiser (P8). */
  analyser(): AnalyserNode | null;
  setVolume(value: number): void;
  setHallVolume(value: number): void;
  setHallMuted(muted: boolean): void;
  debugView(): PlaybackDebugView;
  songAnchor(np?: NowPlaying): import("@/shared/lib/audio").SongAnchor | null;
  alignmentAvailable(): boolean;
  /** F9/R32: select this item's role once; later stage changes cannot retime it. */
  setPerformDelay(delayMs: number | null, beforeStartOnly?: boolean): void;
  /** R31/R43: remaining audible tail near natural server completion; null for an explicit early stop. */
  naturalTailRemaining(np: NowPlaying, confirmed?: boolean): number | null;
  dispose(): void;
};

const UNLOCK_SOURCE = "playback";
const keyOf = (np: NowPlaying) => `${np.item.itemId}@${np.startedAtServerMs}`;

/**
 * The web playback engine (plan P7): plays the current channel's song at `serverNow − startedAt − D` on the SoundCloud
 * or the mp3 player, keeps it there (drift correction), and never decides what plays — the server's timeline does.
 * A song reloads when its `(itemId, startedAt)` changes (a playlist plays the same item again with a new start), not
 * when only the queue changed. Unplayable songs are shown and waited out; the next state brings the next song.
 */
export function createPlaybackSession(options: PlaybackSessionOptions): PlaybackSession {
  const { now, clockOffset, requestPlayback, fetchMedia, audio, unlock } = options;
  const prefs = createPlaybackPreferences(options.storage);
  const store = createStore<PlaybackStoreState>()(() => ({
    channelId: null,
    state: null,
    presentedNowPlaying: null,
    presentedPlaylistState: null,
    player: "idle",
    soundCloudMetadata: null,
    alignmentAvailable: false,
    preciseFallback: false,
    volume: prefs.volume(),
    hallVolume: prefs.hallVolume(),
    hallMuted: prefs.hallMuted(),
  }));
  const { getState, setState } = store;

  let transientFailure = false;
  let statusSince = now();
  let recoveryKey: string | null = null;
  let nextRecoveryAt = 0;
  let recoveryDelay = 2000;
  let recovering = false;
  let disposed = false;
  let pointerUsed = false;
  /** The offset used by the last load/seek, so successive small improvements add up (M6). */
  let alignedOffset: number | null = null;
  const itemDelays = new Map<string, number>();
  /** Highest version seen per channel (kept while away: a late, older state never wins). */
  const versions = new Map<ChannelId, bigint>();
  let active: TrackPlayer | null = null;
  let activeKey: string | null = null;
  let activeNowPlaying: NowPlaying | null = null;
  let outgoingNatural = false;
  let handoffTimer: ReturnType<typeof setTimeout> | null = null;
  type PreparedMedia = { media: PlaybackMedia } | { error: unknown };
  let prepared: { key: string; result: Promise<PreparedMedia> } | null = null;
  /** Bumped whenever the loaded song changes: late async results (media URLs) for an older song are ignored. */
  let generation = 0;
  let startTimer: ReturnType<typeof setTimeout> | null = null;
  let continuityTimer: ReturnType<typeof setTimeout> | null = null;
  let endTimer: ReturnType<typeof setTimeout> | null = null;
  let refreshTimer: ReturnType<typeof setTimeout> | null = null;

  const nowPlaying = () => getState().state?.nowPlaying ?? null;
  const expected = (np: NowPlaying) => expectedPositionMs(
    np.item.perform && options.preciseAudio ? { ...np, delayMs: itemDelays.get(keyOf(np)) ?? np.delayMs } : np,
    now(), clockOffset(),
  );
  /** Server-issued instants (`expiresAt`) are compared with the server clock, not the client's. */
  const serverNow = () => now() + (clockOffset() ?? 0);
  let retainedSoundCloud = false;
  let soundcloudOwnsOutput = false;
  const setPlayer = (player: PlayerStatus) => {
    audio.keepAlive?.(!retainedSoundCloud && (active !== options.soundcloud || !soundcloudOwnsOutput || player === "waiting") && player !== "idle" && getState().channelId !== null &&
      (player !== "playing" || active === options.preciseAudio && options.preciseAudio?.isAudible?.() === false));
    if (player !== getState().player) { statusSince = now(); pointerUsed = false; }
    setState({ player });
  };

  const clearTimer = (timer: ReturnType<typeof setTimeout> | null) => {
    if (timer !== null) clearTimeout(timer);
  };
  let earlyHiddenStart = false;
  let loadedSrc: string | null = null;
  let playbackPosition = 0;
  let playbackAt: number | null = null;
  const armCompletion = (position: number, leadMs = 0) => {
    clearTimer(continuityTimer); clearTimer(endTimer);
    const np = activeNowPlaying;
    if (!np) return;
    const mine = generation;
    const remaining = Math.max(0, leadMs) + Math.max(0, np.item.durationMs - Math.max(0, position));
    continuityTimer = setTimeout(() => {
      continuityTimer = null;
      if (mine === generation && !retainedSoundCloud && active !== options.soundcloud && getState().channelId !== null) audio.keepAlive?.(true);
    }, remaining);
    endTimer = setTimeout(() => {
      endTimer = null;
      if (mine === generation && getState().channelId !== null) requestPlayback();
    }, remaining + ENDED_REQUEST_AFTER_MS);
  };
  const notePosition = (position: number, leadMs = 0) => {
    playbackPosition = position;
    playbackAt = leadMs > 0 ? null : now();
    armCompletion(position, active === options.preciseAudio ? Math.max(leadMs, -position) : leadMs);
  };
  const seekActive = (position: number) => {
    active?.seek(position);
    notePosition(position, getState().player === "waiting" && activeNowPlaying ? -expected(activeNowPlaying) : 0);
  };
  const updatePreciseCompletion = () => {
    if (active !== options.preciseAudio || !activeNowPlaying) return;
    const position = active?.positionMs() ?? expected(activeNowPlaying);
    if (position < activeNowPlaying.item.durationMs) notePosition(position);
  };
  let retainedAudio = false;
  const stopActive = (preserveAudio = false, transitioning = false, preserveSoundCloud = false) => {
    clearTimer(startTimer);
    clearTimer(endTimer);
    clearTimer(continuityTimer);
    continuityTimer = null;
    clearTimer(refreshTimer);
    clearTimer(handoffTimer);
    startTimer = endTimer = refreshTimer = handoffTimer = null;
    prepared = null;
    generation += 1;
    earlyHiddenStart = false; loadedSrc = null; playbackAt = null;
    const stopped = active;
    active = null; // Stop callbacks belong to the outgoing source, including audibility changes.
    if (retainedSoundCloud) { options.soundcloud?.stop(); retainedSoundCloud = false; }
    if (preserveSoundCloud && stopped === options.soundcloud && stopped && soundcloudOwnsOutput && getState().player === "playing") {
      retainedSoundCloud = true; options.soundcloud?.relinquishOwnership?.();
    }
    else if (preserveAudio && stopped === audio && audio.prepareNext) retainedAudio = true;
    else stopped?.stop();
    if (!preserveAudio && retainedAudio) { audio.stop(); retainedAudio = false; }
    active = null;
    activeKey = null;
    activeNowPlaying = null;
    outgoingNatural = false;
    if (!retainedSoundCloud) soundcloudOwnsOutput = false;
    audio.keepAlive?.(transitioning && !retainedSoundCloud);
    setState({ presentedNowPlaying: null, presentedPlaylistState: null, soundCloudMetadata: null, preciseFallback: false });
    unlock.clear(UNLOCK_SOURCE);
  };

  const applyVolume = () => {
    const s = getState();
    const value = s.channelId === HALL_CHANNEL ? (s.hallMuted ? 0 : s.hallVolume) : s.volume;
    options.soundcloud?.setVolume(value);
    audio.setVolume(value);
    options.preciseAudio?.setVolume(value);
  };

  const corrector = createDriftCorrector({
    now,
    expectedMs: () => {
      const np = activeNowPlaying;
      if (active === options.preciseAudio && options.preciseAudio?.alignmentAvailable()) {
        options.preciseAudio.refreshAnchor();
        return null;
      }
      if (np === null || active === null || active === options.soundcloud || getState().player !== "playing") return null;
      const position = expected(np);
      return position < 0 || position >= np.item.durationMs ? null : position;
    },
    actualMs: () => active?.positionMs() ?? null,
    seek: (ms) => {
      seekActive(ms);
      alignedOffset = clockOffset();
    },
    onCorrected: (errorMs) => recordClientEvent("playback_drift_corrected", { errorMs, channelId: getState().channelId }),
  });

  /** A visible cue follows the remaining lead even if the clock estimate changes while waiting. */
  const waitForStart = (player: TrackPlayer, np: NowPlaying) => {
    clearTimer(startTimer);
    const mine = generation;
    const position = expected(np);
    setPlayer("waiting");
    notePosition(0, Math.max(0, -position));
    startTimer = setTimeout(() => {
      startTimer = null;
      if (mine !== generation) return;
      const current = expected(np);
      if (current < 0 && document.visibilityState !== "hidden") { waitForStart(player, np); return; }
      if (current >= np.item.durationMs) { setPlayer("idle"); requestPlayback(); return; }
      earlyHiddenStart = current < 0;
      if (current > 0) seekActive(current);
      notePosition(Math.max(0, current));
      corrector.noteSeek();
      setPlayer("loading");
      player.play();
    }, Math.max(0, -position));
  };

  const claimSoundCloud = () => {
    if (active !== options.soundcloud && active !== null) return;
    // READY may take seconds. Keep native continuity until immediately BEFORE the widget play
    // command: an iOS PAUSE can arrive before its async PLAY acknowledgement.
    soundcloudOwnsOutput = true;
    audio.keepAlive?.(false);
    audio.stop(); retainedAudio = false;
  };

  /** Loads/cues at the timeline position; only hidden native/widget starts bypass the lead timer. */
  const begin = (player: TrackPlayer, src: string, np: NowPlaying) => {
    // Legacy/test ports without a ready-widget handover hook relinquish before their play request.
    if (player === options.soundcloud && !options.soundcloud?.onBeforePlay) claimSoundCloud();
    active = player; loadedSrc = src;
    alignedOffset = clockOffset();
    const position = expected(np);
    corrector.noteSeek();
    if (position < 0 && player !== options.preciseAudio && document.visibilityState !== "hidden") {
      player.load(src, 0, true);
      waitForStart(player, np);
      return;
    }
    earlyHiddenStart = position < 0 && player !== options.preciseAudio;
    player.load(src, Math.max(0, position), true);
    notePosition(Math.max(0, position), player === options.preciseAudio ? Math.max(0, -position) : 0);
    setPlayer("loading");
    player.play();
  };

  /** Refreshes the media URL 1 min before it expires (server clock); a failure is retried with backoff until expiry. */
  const scheduleRefresh = (np: NowPlaying, expiresAt: number, mine: number, delayMs?: number, retry = REFRESH_RETRY_FIRST_MS) => {
    const delay = delayMs ?? Math.max(0, expiresAt - MEDIA_REFRESH_BEFORE_MS - serverNow());
    refreshTimer = setTimeout(() => {
      refreshTimer = null;
      if (mine !== generation) return;
      if (expected(np) >= np.item.durationMs) return;
      fetchMedia(np.item.itemId, { fresh: true }).then(
        (media) => {
          if (mine !== generation) return;
          if (media.expiresAt <= expiresAt) {
            // Not a newer URL (a cache or a proxy answered): reloading it would only loop. Retry like a failure.
            recordClientEvent("playback_media_refresh_stale", { retryMs: retry });
            if (serverNow() + retry >= expiresAt) return;
            scheduleRefresh(np, expiresAt, mine, retry, Math.min(retry * 2, REFRESH_RETRY_MAX_MS));
            return;
          }
          const position = Math.max(0, expected(np));
          corrector.noteSeek();
          alignedOffset = clockOffset();
          notePosition(position);
          audio.load(media.audioUrl, position);
          if (getState().player !== "waiting") audio.play();
          scheduleRefresh(np, media.expiresAt, mine);
        },
        (error: unknown) => {
          if (mine !== generation) return;
          recordClientEvent("playback_media_refresh_failed", { reason: String(error), retryMs: retry });
          if (serverNow() + retry >= expiresAt) return;
          scheduleRefresh(np, expiresAt, mine, retry, Math.min(retry * 2, REFRESH_RETRY_MAX_MS));
        },
      );
    }, delay);
  };

  const startItem = (np: NowPlaying, natural = false) => {
    const mediaResult = prepared?.key === keyOf(np) ? prepared.result : null;
    const position = expected(np);
    stopActive(natural, true, np.item.source === "UPLOAD" && !np.item.perform && position < np.item.durationMs);
    transientFailure = false;
    statusSince = now(); pointerUsed = false;
    activeKey = keyOf(np);
    activeNowPlaying = np;
    setState({ presentedNowPlaying: np, presentedPlaylistState: getState().state });
    const mine = generation;
    armCompletion(Math.max(0, position), Math.max(0, -position));
    if (position >= np.item.durationMs) {
      clearTimer(continuityTimer); continuityTimer = null;
      setPlayer("idle");
      return;
    }
    if (np.item.source === "SOUNDCLOUD") {
      if (options.soundcloud) begin(options.soundcloud, np.item.sourceRef, np);
      else setPlayer("unplayable");
      return;
    }
    setPlayer("loading");
    const result = mediaResult ?? fetchMedia(np.item.itemId).then(
      (media): PreparedMedia => ({ media }), (error: unknown): PreparedMedia => ({ error }),
    );
    result.then((value) => {
      if (mine !== generation) return;
      if ("error" in value) {
        recordClientEvent("playback_media_failed", { itemId: np.item.itemId, reason: String(value.error) });
        // HTTP 4xx is definitive; offline/5xx/transport failures can recover.
        const error = value.error as { status?: number; response?: { status?: number } } | null;
        const status = error?.status ?? error?.response?.status;
        transientFailure = status === undefined || status < 400 || status >= 500;
        setPlayer("unplayable");
        return;
      }
      const player = np.item.perform && options.preciseAudio ? options.preciseAudio : audio;
      if (player === options.preciseAudio) options.preciseAudio.prepare(np, value.media, itemDelays.get(keyOf(np)) ?? np.delayMs);
      begin(player, value.media.audioUrl, np);
      if (player === audio) scheduleRefresh(np, value.media.expiresAt, mine);
    });
  };

  const apply = () => {
    const np = nowPlaying();
    if (np !== null && keyOf(np) === activeKey) return;
    const old = activeNowPlaying;
    const serverEnd = old === null ? 0 : old.startedAtServerMs + old.item.durationMs;
    // R39/R43: state has no completion reason. At/near the estimated server end preserve the listener's tail;
    // earlier removal interrupts immediately. Once confirmed, clock refinements only move the audible deadline.
    const natural = old !== null && (outgoingNatural || serverNow() >= serverEnd - NATURAL_END_TOLERANCE_MS);
    if (natural && expected(old) < old.item.durationMs) {
      outgoingNatural = true;
      // Prepare the next media without loading over the outgoing source (same-kind adapters are reused).
      if (np?.item.source === "UPLOAD" && prepared?.key !== keyOf(np)) {
        prepared = {
          key: keyOf(np),
          result: fetchMedia(np.item.itemId).then(
            (media): PreparedMedia => {
              if (prepared?.key === keyOf(np) && !np.item.perform) audio.prepareNext?.(media.audioUrl);
              return { media };
            }, (error: unknown): PreparedMedia => ({ error }),
          ),
        };
      } else if (np?.item.source !== "UPLOAD") prepared = null;
      clearTimer(handoffTimer);
      handoffTimer = setTimeout(() => {
        handoffTimer = null;
        apply();
      }, old.item.durationMs - expected(old));
      return;
    }
    if (np === null) {
      stopActive();
      setPlayer("idle");
      return;
    }
    startItem(np, natural);
  };

  /** Inside the 소리 켜기 click: jump to where everyone is and play (SoundCloud `play`, `<audio>.play()`). */
  const resumeInGesture = () => {
    const np = activeNowPlaying;
    if (active === null || np === null) return;
    const position = expected(np);
    if (position >= 0) seekActive(position);
    clearTimer(startTimer); startTimer = null;
    setPlayer("loading");
    active.play();
    alignedOffset = clockOffset();
    corrector.noteSeek();
  };

  const recover = (reason: string) => {
    const np = activeNowPlaying;
    const state = getState().player;
    if (disposed || recovering || !np || !getState().channelId || outgoingNatural || state === "playing" || state === "idle" || state === "snippet") return;
    const position = expected(np);
    if (position < 0 || position >= np.item.durationMs) return;
    const gesture = reason === "pointerdown" || reason === "media-play" || reason === "unlock";
    if (state === "blocked" && !gesture) { unlock.report(UNLOCK_SOURCE, () => recover("unlock")); return; }
    if (state === "unplayable" && !transientFailure || state === "loading" && now() - statusSince < 3000) return;
    const key = keyOf(np);
    if (recoveryKey !== key) { recoveryKey = key; nextRecoveryAt = 0; recoveryDelay = 2000; }
    if (!gesture && now() < nextRecoveryAt) return;
    nextRecoveryAt = now() + recoveryDelay;
    recoveryDelay = Math.min(30000, recoveryDelay * 2);
    recovering = true;
    recordClientEvent("playback_recovered", { reason, state, itemId: np.item.itemId });
    try {
      if ((state === "blocked" || state === "waiting") && active) resumeInGesture();
      else startItem(np);
    } finally { recovering = false; }
  };
  const onPointer = () => {
    if (getState().player === "playing" || pointerUsed) return;
    pointerUsed = true;
    recover("pointerdown");
  };
  let observingPointer = false;

  const onPlayerEvent = (player: TrackPlayer) => (event: PlayerEvent, positionMs?: number) => {
    if (player !== active) {
      if (retainedSoundCloud && player === options.soundcloud && event === "ended") {
        // The retained tail can finish during a slow mp3 fetch. Only then may silent native output take over.
        player.pause?.(); retainedSoundCloud = false;
        soundcloudOwnsOutput = false;
        setPlayer(getState().player);
      }
      return;
    }
    if ((event === "interrupted" || event === "ended") && (getState().player === "snippet" || getState().player === "unplayable" && !transientFailure)) return;
    switch (event) {
      case "ended":
        if (getState().player === "waiting") return;
        if ((player === audio || player === options.preciseAudio && options.preciseAudio?.usingFallback?.()) && activeNowPlaying) {
          const actual = positionMs ?? playbackPosition + (playbackAt === null ? 0 : now() - playbackAt);
          if (actual < activeNowPlaying.item.durationMs - NATURAL_END_TOLERANCE_MS && expected(activeNowPlaying) < activeNowPlaying.item.durationMs - NATURAL_END_TOLERANCE_MS) {
            transientFailure = true; setPlayer("unplayable"); recover("early-ended"); return;
          }
        }
        if (player === options.soundcloud) { player.pause?.(); soundcloudOwnsOutput = false; }
        audio.keepAlive?.(true);
        playbackAt = null;
        armCompletion(activeNowPlaying?.item.durationMs ?? 0);
        return;
      case "seeked":
        if (positionMs !== undefined) notePosition(positionMs,
          getState().player === "waiting" && activeNowPlaying ? Math.max(0, -expected(activeNowPlaying)) : 0);
        return;
      case "interrupted": {
        const np = activeNowPlaying;
        if (np === null || getState().player === "waiting") return;
        if (player === audio || player === options.preciseAudio && options.preciseAudio?.usingFallback?.()) { transientFailure = true; setPlayer("unplayable"); recover("audio-interrupted"); return; }
        if (player !== options.soundcloud || getState().player === "unplayable" || getState().player === "snippet" || getState().player === "blocked") return;
        const position = expected(np);
        if (position < 0 || position >= np.item.durationMs) return;
        // User actions bypass drift's quiet period; our seek's callbacks are suppressed by the adapter.
        corrector.noteSeek();
        alignedOffset = clockOffset();
        seekActive(position);
        player.play();
        return;
      }
      case "playing":
        if (retainedSoundCloud && player === audio) {
          // Desktop can overlap; iOS has already paused SC when native play acquired the session.
          // The old widget is no longer the active owner, so its PAUSE is never an OS interruption.
          options.soundcloud?.pause?.(); retainedSoundCloud = false; soundcloudOwnsOutput = false;
        }
        if (getState().player === "snippet" || getState().player === "unplayable" && !transientFailure) return;
        nextRecoveryAt = 0; recoveryDelay = 2000; transientFailure = false;
        notePosition(positionMs ?? player.positionMs() ?? playbackPosition + (playbackAt === null ? 0 : now() - playbackAt));
        unlock.clear(UNLOCK_SOURCE);
        setPlayer("playing");
        return;
      case "blocked":
        setPlayer("blocked");
        unlock.report(UNLOCK_SOURCE, () => recover("unlock"));
        recordClientEvent("playback_autoplay_blocked", { channelId: getState().channelId });
        return;
      case "snippet":
        unlock.clear(UNLOCK_SOURCE);
        setPlayer("snippet");
        return;
      case "transient":
      case "unplayable":
        transientFailure = event === "transient";
        unlock.clear(UNLOCK_SOURCE);
        setPlayer("unplayable");
        recordClientEvent("playback_unplayable", { itemId: nowPlaying()?.item.itemId });
        return;
    }
  };
  const offBeforeSoundCloudPlay = options.soundcloud?.onBeforePlay?.(claimSoundCloud);
  const offSoundCloud = options.soundcloud?.onEvent(onPlayerEvent(options.soundcloud));
  const offSoundCloudMetadata = options.soundcloud?.onMetadata?.(sound => {
    if (active === options.soundcloud && activeNowPlaying?.item.source === "SOUNDCLOUD") setState({ soundCloudMetadata: sound });
  });
  const offAudio = audio.onEvent(onPlayerEvent(audio));
  const offPrecise = options.preciseAudio?.onEvent(onPlayerEvent(options.preciseAudio));
  const offAudibility = options.preciseAudio?.onAudibilityChange?.(() => {
    if (active === options.preciseAudio) setPlayer(getState().player);
  });
  const offAlignment = options.preciseAudio?.onAlignmentChange((alignmentAvailable) => setState({
    alignmentAvailable, preciseFallback: active === options.preciseAudio && options.preciseAudio?.usingFallback?.() === true,
  }));
  // The 1 s drift check starts with the first channel, not at creation: a session StrictMode creates and drops
  // (useState initialiser run twice) never leaves an interval behind (review M5).

  return {
    store,
    recover,
    setChannel(channelId) {
      if (channelId === getState().channelId) return;
      stopActive();
      itemDelays.clear();
      setState({ channelId, state: null, player: "idle" });
      applyVolume();
      if (channelId !== null) {
        if (!observingPointer && typeof document !== "undefined") { document.addEventListener("pointerdown", onPointer, true); observingPointer = true; }
        corrector.start();
        // Don't rely on the server pushing on every way in (e.g. StudioExited onto floor 1): ask once (review I3).
        requestPlayback();
      }
    },
    receive(state) {
      const channelId = getState().channelId;
      if (state.channelId === "") {
        // Ruling R19: the server's answer to a RequestPlayback it cannot serve (no channel or no music here): nothing
        // plays. Not a versioned state of any channel, so the version floor stays.
        stopActive();
        setState({ state: null, player: "idle" });
        return;
      }
      if (state.channelId !== channelId) {
        recordClientEvent("playback_state_out_of_scope", { channelId: state.channelId, current: channelId });
        return;
      }
      // Review C1/I1: the server re-sends the unchanged state (same version) on every way back in and on every
      // RequestPlayback. Against the state held, an equal version only prompts recovery; with no state
      // held (just came back, or after the EMPTY state) the equal version is the current state and is applied.
      // Only an older version is stale: a late, older state never wins.
      const held = getState().state;
      const last = versions.get(channelId);
      const floor = held?.version ?? last;
      if (floor !== undefined && (state.version < floor || (held !== null && state.version === floor))) {
        if (state.version < floor) {
          recordClientEvent("playback_state_stale", { channelId, version: String(state.version), last: String(floor) });
        } else recover("equal-version");
        return;
      }
      versions.set(channelId, state.version);
      const presented = getState().presentedNowPlaying;
      const sameOccurrence = presented && state.nowPlaying && keyOf(presented) === keyOf(state.nowPlaying);
      setState({ state, ...(sameOccurrence ? { presentedPlaylistState: state } : {}) });
      apply();
    },
    worldJoined() {
      if (getState().channelId !== null) requestPlayback();
      options.preciseAudio?.refreshAnchor();
      updatePreciseCompletion();
      corrector.checkNow();
      recover("socket-open");
    },
    visibilityChanged(visible) {
      if (!visible) return;
      if (getState().channelId !== null) requestPlayback();
      options.preciseAudio?.refreshAnchor("visible");
      updatePreciseCompletion();
      if (earlyHiddenStart && active && activeNowPlaying) {
        const position = expected(activeNowPlaying);
        if (position < 0) {
          if (active.pause) active.pause();
          else if (loadedSrc !== null) active.load(loadedSrc, 0, true);
          seekActive(0);
          earlyHiddenStart = false;
          waitForStart(active, activeNowPlaying);
          return;
        }
        earlyHiddenStart = false;
      }
      if (active === options.soundcloud && activeNowPlaying !== null && getState().player === "playing") {
        const position = expected(activeNowPlaying);
        if (position >= 0 && position < activeNowPlaying.item.durationMs) {
          // Async embeds resume only after measuring/correcting; a parallel play can echo PAUSE.
          if (active?.resync) { active.resync(position); notePosition(position); }
          else { seekActive(position); active?.play(); }
          alignedOffset = clockOffset();
        }
      }
      corrector.checkNow();
      recover("visible");
    },
    clockOffsetChanged() {
      options.preciseAudio?.refreshAnchor();
      updatePreciseCompletion();
      const offset = clockOffset();
      if (offset === null) return;
      // Before the first estimate the position was computed with 0 (`expectedPositionMs`).
      const moved = Math.abs(offset - (alignedOffset ?? 0));
      if (getState().player === "waiting" && active && activeNowPlaying) {
        alignedOffset = offset;
        waitForStart(active, activeNowPlaying);
      }
      if (moved > OFFSET_REALIGN_MS) {
        if (active === options.soundcloud && activeNowPlaying && getState().player === "playing" && document.visibilityState !== "hidden") {
          const position = expected(activeNowPlaying);
          if (position >= 0 && position < activeNowPlaying.item.durationMs) { seekActive(position); alignedOffset = offset; }
        }
        corrector.realign();
      }
      if (handoffTimer !== null) apply();
    },
    mountSoundCloud: (element) => options.soundcloud?.mount(element),
    analyser: () => active === options.preciseAudio ? options.preciseAudio!.analyser() : audio.analyser(),
    setPerformDelay(delayMs, beforeStartOnly = false) {
      const np = nowPlaying();
      if (!np || itemDelays.has(keyOf(np))) return;
      const effective = beforeStartOnly && serverNow() >= np.startedAtServerMs ? np.delayMs : delayMs ?? np.delayMs;
      itemDelays.set(keyOf(np), effective);
      if (activeKey === keyOf(np) && active === options.preciseAudio) {
        options.preciseAudio?.setDelay(effective);
        updatePreciseCompletion();
      }
      // Only the current and outgoing item can still own audio.
      for (const key of itemDelays.keys()) if (key !== activeKey && key !== keyOf(np)) itemDelays.delete(key);
    },
    naturalTailRemaining: (np, confirmed = false) => confirmed || outgoingNatural && activeKey === keyOf(np) || serverNow() >= np.startedAtServerMs + np.item.durationMs - NATURAL_END_TOLERANCE_MS
      ? Math.max(0, np.item.durationMs - expected(np)) : null,
    songAnchor: (np) => {
      if (active !== options.preciseAudio) return null;
      if (!np || keyOf(np) === activeKey) return options.preciseAudio?.anchor() ?? null;
      return options.preciseAudio?.prepareAnchor?.(np, itemDelays.get(keyOf(np)) ?? np.delayMs) ?? null;
    },
    alignmentAvailable: () => active === options.preciseAudio && options.preciseAudio?.alignmentAvailable() === true,
    setVolume(value) {
      prefs.setVolume(value);
      setState({ volume: Math.min(1, Math.max(0, value)) });
      applyVolume();
    },
    setHallVolume(value) {
      prefs.setHallVolume(value);
      setState({ hallVolume: Math.min(1, Math.max(0, value)) });
      applyVolume();
    },
    setHallMuted(muted) {
      prefs.setHallMuted(muted);
      setState({ hallMuted: muted });
      applyVolume();
    },
    debugView: () => ({
      positionMs: () => active?.positionMs() ?? null,
      channelId: () => getState().channelId,
      itemId: () => activeNowPlaying?.item.itemId ?? null,
      decoderThread: () => options.preciseAudio?.decoderThread?.() ?? null,
    }),
    dispose() {
      disposed = true;
      if (observingPointer) document.removeEventListener("pointerdown", onPointer, true);
      stopActive();
      corrector.stop();
      offSoundCloud?.();
      offBeforeSoundCloudPlay?.();
      offSoundCloudMetadata?.();
      offAudio();
      offPrecise?.();
      offAlignment?.();
      offAudibility?.();
      options.preciseAudio?.dispose();
      options.soundcloud?.dispose();
      audio.dispose();
    },
  };
}
