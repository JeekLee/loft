/** KI-016: a nonzero destination signal prevents Chromium switching to its drifting silent sink. */
export function keepAudioClockAlive(ctx: AudioContext): () => void {
  const source = ctx.createConstantSource();
  source.offset.value = 1e-6;
  source.connect(ctx.destination);
  source.start();
  return () => { source.stop(); source.disconnect(); };
}
