// M5 P7: the player adapters behind the playback entity's ports (YouTube IFrame, <audio> into the shared 48 kHz
// AudioContext). The composition root wires them into `createPlaybackSession`.
export { createAudioElementPlayer, type AudioElementPlayerOptions } from "./lib/audio-element-player";
export { loadYouTubeApi, YOUTUBE_API_SRC } from "./lib/youtube-api";
export {
  BLOCKED_AFTER_MS,
  createYouTubePlayer,
  UNPLAYABLE_ERRORS,
  YOUTUBE_HOST,
  type YouTubePlayerOptions,
} from "./lib/youtube-player";
export { createPreciseMp3Player, type PreciseMp3Player } from "./lib/precise-mp3-player";
