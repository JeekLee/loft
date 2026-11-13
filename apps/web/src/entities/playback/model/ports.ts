import type { SCSound } from "@/shared/lib/soundcloud";
import type { SongAnchor } from "@/shared/lib/audio";

import type { NowPlaying, PlaybackMedia } from "./types";

/**
 * What a player reports:
 * - `playing`: sound is coming out (also after an unlock);
 * - `interrupted`: the video may have been paused or moved externally; the session checks its timeline;
 * - `ended`: natural source completion; `seeked`: an adapter cue/realignment (optional position payload).
 * - `blocked`: the browser's autoplay policy holds it until a user gesture (소리 켜기);
 * - `transient`: retryable timeout/network failure; renders the unplayable copy until recovery.
 * - `unplayable`: the source failed for good (a failed embed or broken mp3). No client-side skip: the
 *   server timeline goes on and the next state brings the next song.
 */
export type PlayerEvent = "playing" | "blocked" | "unplayable" | "interrupted" | "snippet" | "ended" | "seeked" | "transient";

/**
 * One kind of player (SoundCloud widget, `<audio>` into the shared AudioContext). The session drives it; it never
 * decides what to play or when.
 */
export type TrackPlayer = {
  /** Prepares `src` paused at `startMs`. Native audio may retain the outgoing natural tail when requested. */
  load(src: string, startMs: number, preserveOutgoing?: boolean): void;
  /** Starts (or resumes) playback. Must be callable inside a user gesture (the 소리 켜기 click). */
  play(): void;
  /** Pause without unloading; used to restore a visible future-start cue. */
  pause?(): void;
  seek(ms: number): void;
  /** Current position in ms while playing, else `null`. */
  positionMs(): number | null;
  /** Async embeds can re-measure immediately on visibility return, bypassing drift quiet time. */
  resync?(expectedMs: number): void;
  /** 0..1. */
  setVolume(value: number): void;
  /** Stops and unloads. */
  stop(): void;
  onEvent(listener: (event: PlayerEvent, positionMs?: number) => void): () => void;
  dispose(): void;
};

/** Embedded players render into a stable playback-channel container. */
export type VideoPlayer = TrackPlayer & {
  /** Synchronous ownership handover immediately before the ready widget is asked to play. */
  onBeforePlay?(listener: () => void): () => void;
  /** Leave the outgoing tail audible, but never let its drift/interruption handlers reclaim output. */
  relinquishOwnership?(): void;
  /** Provider metadata supplements the canonical oEmbed fields; never changes the playback timeline. */
  onMetadata?(listener: (sound: SCSound) => void): () => void;
  /** Persistent engine container (SoundCloud is visually clipped at 320×166); null on channel exit/provider unmount. */
  mount(element: HTMLElement | null): void;
};

/** The mp3 player exposes its analyser for the bar visualiser (P8); `null` before first use. */
export type AudioTrackPlayer = TrackPlayer & {
  analyser(): AnalyserNode | null;
  /** Native adapter: buffer the next URL without replacing the audible element. */
  prepareNext?(src: string): void;
  /** Native silent samples cover channel lead/fetch/adapter handovers, outside the shared context. */
  keepAlive?(enabled: boolean): void;
};

/**
 * `GET …/media` for an upload item. `fresh: true` (the URL refresh before expiry) must ask the server, never answer
 * from a cache: a cached URL is the one about to expire (P8 re-review N1).
 */
export type FetchMedia = (itemId: string, options?: { fresh?: boolean }) => Promise<PlaybackMedia>;

/** Optional precise adapter. The session owns selection; F7/F9 share its actual anchor and alignment state. */
export type PreciseAudioTrackPlayer = AudioTrackPlayer & {
  prepare(np: NowPlaying, media: PlaybackMedia, delayMs?: number): void;
  anchor(): SongAnchor | null;
  /** Prepare the next shared mapping without replacing the outgoing source; null while calibration is pending. */
  prepareAnchor?(np: NowPlaying, delayMs: number): SongAnchor | null;
  /** Decoded output has reached SongAnchor zero, or the fallback element is playing. */
  isAudible?(): boolean;
  onAudibilityChange?(cb: (audible: boolean) => void): () => void;
  /** Only the media-element fallback emits native interruption/completion events. */
  usingFallback?(): boolean;
  /** Where the precise decoder runs ("worker" | "main" | "pending"), null without one (M21 P3, diagnostics). */
  decoderThread?(): string | null;
  alignmentAvailable(): boolean;
  onAlignmentChange(cb: (available: boolean) => void): () => void;
  /** Re-measure the shared mapping. "visible": the tab came back, so output stamps from before it was hidden are dropped. */
  refreshAnchor(reason?: "visible"): void;
  setDelay(delayMs: number): void;
};
