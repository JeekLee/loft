import type { PlayerEvent, VideoPlayer } from "@/entities/playback";
import { recordClientEvent } from "@/shared/lib/telemetry";

import { loadYouTubeApi, type YTNamespace, type YTPlayer } from "./youtube-api";

/** Privacy-enhanced embeds (plan "모델 결정"). */
export const YOUTUBE_HOST = "https://www.youtube-nocookie.com";
/** No controls or keyboard (the server's timeline decides), inline on phones, no related videos. */
const PLAYER_VARS = { controls: 0, disablekb: 1, playsinline: 1, rel: 0 } as const;
/** loft-frontend 플레이어: playback that has not started this long after play() is held by the autoplay policy. */
export const BLOCKED_AFTER_MS = 1500;
/** Not found, invalid id, HTML5 error, removed/private, embedding not allowed: the song cannot play here. */
export const UNPLAYABLE_ERRORS: readonly number[] = [2, 5, 100, 101, 150];

const PLAYING = 1;
const PAUSED = 2;

export type YouTubePlayerOptions = { loadApi?: () => Promise<YTNamespace> };

/**
 * The YouTube adapter (plan P7): renders a visible IFrame player into the container the now-playing panel gives
 * (`mount`; the ≥ 200 px height is the panel's job), cues at the session's position, plays, seeks. A video that does
 * not start within 1.5 s of play() is `blocked` (소리 켜기 calls play() again inside the click); errors
 * 2/5/100/101/150 are `unplayable`; an outside pause while it should play is resumed.
 */
export function createYouTubePlayer(options: YouTubePlayerOptions = {}): VideoPlayer {
  const loadApi = options.loadApi ?? loadYouTubeApi;
  const listeners = new Set<(event: PlayerEvent) => void>();
  let container: HTMLElement | null = null;
  let player: YTPlayer | null = null;
  let ready = false;
  let pending: { videoId: string; startMs: number } | null = null;
  let wantPlay = false;
  let volume = 1;
  let blockedTimer: ReturnType<typeof setTimeout> | null = null;
  /** Bumped per mount: a late API load for an old container is dropped. */
  let mountGeneration = 0;

  const emit = (event: PlayerEvent) => listeners.forEach((listener) => listener(event));
  const clearBlocked = () => {
    if (blockedTimer !== null) clearTimeout(blockedTimer);
    blockedTimer = null;
  };
  const startPlaying = () => {
    if (!ready || player === null) return;
    player.playVideo();
    clearBlocked();
    blockedTimer = setTimeout(() => {
      blockedTimer = null;
      if (player?.getPlayerState() === PLAYING) return;
      wantPlay = false;
      emit("blocked");
    }, BLOCKED_AFTER_MS);
  };

  const destroy = () => {
    clearBlocked();
    player?.destroy();
    player = null;
    ready = false;
  };

  const create = (element: HTMLElement) => {
    const mine = ++mountGeneration;
    loadApi().then(
      (YT) => {
        if (mine !== mountGeneration || container !== element) return;
        // YT.Player replaces the element it gets: give it a child so the panel keeps its own container.
        const host = document.createElement("div");
        element.append(host);
        player = new YT.Player(host, {
          host: YOUTUBE_HOST,
          width: "100%",
          height: "100%",
          playerVars: { ...PLAYER_VARS },
          events: {
            onReady: () => {
              if (mine !== mountGeneration) return;
              ready = true;
              player?.setVolume(Math.round(volume * 100));
              if (pending) player?.cueVideoById({ videoId: pending.videoId, startSeconds: pending.startMs / 1000 });
              if (wantPlay) startPlaying();
            },
            onStateChange: ({ data }) => {
              if (data === PLAYING) {
                clearBlocked();
                // It plays (also after a false "blocked" while buffering): keep it playing (review M6).
                wantPlay = true;
                emit("playing");
              } else if (data === PAUSED && wantPlay && blockedTimer === null) {
                // Paused from outside (a click on the video): the room keeps playing, so does this player.
                startPlaying();
              }
            },
            onError: ({ data }) => {
              recordClientEvent("playback_youtube_error", { code: data });
              if (!UNPLAYABLE_ERRORS.includes(data)) return;
              wantPlay = false;
              clearBlocked();
              emit("unplayable");
            },
          },
        });
      },
      (error: unknown) => {
        recordClientEvent("playback_youtube_api_failed", { reason: String(error) });
        if (wantPlay) emit("unplayable");
      },
    );
  };

  return {
    mount(element) {
      if (element === container) return;
      destroy();
      mountGeneration += 1;
      container = element;
      if (element !== null) create(element);
    },
    load(videoId, startMs) {
      pending = { videoId, startMs };
      wantPlay = false;
      clearBlocked();
      if (ready) player?.cueVideoById({ videoId, startSeconds: startMs / 1000 });
    },
    play() {
      wantPlay = true;
      startPlaying();
    },
    seek(ms) {
      if (pending) pending = { ...pending, startMs: ms };
      if (ready) player?.seekTo(ms / 1000, true);
    },
    positionMs() {
      if (!ready || player === null || player.getPlayerState() !== PLAYING) return null;
      return player.getCurrentTime() * 1000;
    },
    setVolume(value) {
      volume = value;
      if (ready) player?.setVolume(Math.round(value * 100));
    },
    stop() {
      wantPlay = false;
      pending = null;
      clearBlocked();
      if (ready) player?.stopVideo();
    },
    onEvent(listener) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    dispose() {
      wantPlay = false;
      pending = null;
      mountGeneration += 1;
      container = null;
      destroy();
      listeners.clear();
    },
  };
}
