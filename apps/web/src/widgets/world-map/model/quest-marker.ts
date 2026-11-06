/** One fade out + fade in is a 1.4 second pulse. Reduced motion is fully bright. */
export function markerPulse(visible: boolean, reducedMotion: boolean) {
  return { animate: visible && !reducedMotion, alpha: reducedMotion ? 1 : 0.72, duration: 700 };
}
