// Player adapters behind the playback entity's ports: native audio for normal mp3, shared 48 kHz output for
// perform, and the video player. The composition root wires them into `createPlaybackSession`.
export { createAudioElementPlayer, type AudioElementPlayerOptions } from "./lib/audio-element-player";
export { createPreciseMp3Player, type PreciseMp3Player } from "./lib/precise-mp3-player";

export { bindPlaybackMediaSession, type MediaSessionPlayback } from "./lib/media-session";
export { createSoundCloudPlayer } from "./lib/soundcloud-player";
export { loadSoundCloudApi, soundCloudWidgetUrl, type SCNamespace, type SCWidget, type SCSound } from "./lib/soundcloud-api";
export { soundCloudSnippet } from "@/shared/lib/soundcloud";
