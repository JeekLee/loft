/** ~1.5 s of all-zero frames at 60 fps while the song plays = the analyser hears nothing (CORS-blocked media). */
export const SILENT_FRAMES_BEFORE_FALLBACK = 90;

/** Averages `bins` (`AnalyserNode.getByteFrequencyData`) into `count` bars of 0..1. */
export function barLevels(bins: Uint8Array, count: number): number[] {
  const size = Math.floor(bins.length / count);
  return Array.from({ length: count }, (_, bar) => {
    if (size === 0) return 0;
    let sum = 0;
    for (let i = bar * size; i < (bar + 1) * size; i += 1) sum += bins[i]!;
    return Math.round((sum / size / 255) * 1000) / 1000;
  });
}

/**
 * Watches the analyser for a media element whose audio the browser hides (a cross-origin mp3 without CORS headers
 * plays, but a `MediaElementAudioSourceNode` reads silence): `frame` returns true once the song has played for a while
 * with only zeros, so the panel switches to the decorative animation. Sound brings the real bars back.
 */
export function createSilenceWatch(limit = SILENT_FRAMES_BEFORE_FALLBACK) {
  let silent = 0;
  return {
    frame(bins: Uint8Array, playing: boolean): boolean {
      if (!playing) return silent >= limit;
      if (bins.some((value) => value !== 0)) silent = 0;
      else silent += 1;
      return silent >= limit;
    },
  };
}
