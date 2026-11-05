/** All transport and graph samples use the shared 48 kHz clock. */
export const RATE = 48000;
export const FRAME = 960;
export const MARKER_LENGTH = 1440;

export function unwrapRtp(value: number, reference: number | null): number {
  if (reference === null) return value;
  return value + Math.round((reference - value) / 0x100000000) * 0x100000000;
}

export function captureSongSample(anchor: { songPosAt(t: number): number }, captureCtxTime: number, latencyMs: number): number | null {
  const value = Math.round((anchor.songPosAt(captureCtxTime) - latencyMs) * 48);
  return Number.isFinite(value) && value >= 0 && value <= 0xffffffff ? value : null;
}

export function markerTone(frequency: number): Float32Array<ArrayBuffer> {
  return Float32Array.from({ length: MARKER_LENGTH }, (_, i) =>
    Math.pow(10, -30 / 20) * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (MARKER_LENGTH - 1))) * Math.sin(2 * Math.PI * frequency * i / RATE));
}

/** Quadrature matched filter: ignores Opus phase rotation, retains the 30 ms Hann envelope. */
export function findMarker(pcm: Float32Array, frequency: number): { offset: number; amplitude: number } | null {
  const n = MARKER_LENGTH;
  if (pcm.length < n) return null;
  const sin = new Float32Array(n), cos = new Float32Array(n);
  let weight = 0;
  for (let i = 0; i < n; i++) {
    const w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (n - 1));
    sin[i] = w * Math.sin(2 * Math.PI * frequency * i / RATE);
    cos[i] = w * Math.cos(2 * Math.PI * frequency * i / RATE);
    weight += w;
  }
  const score = (at: number) => {
    let s = 0, c = 0;
    for (let i = 0; i < n; i++) { s += pcm[at + i]! * sin[i]!; c += pcm[at + i]! * cos[i]!; }
    return Math.hypot(s, c) * 2 / weight;
  };
  let best = 0, peak = 0;
  for (let at = 0; at <= pcm.length - n; at += 16) {
    const value = score(at);
    if (value > peak) { peak = value; best = at; }
  }
  const coarse = best;
  for (let at = Math.max(0, coarse - 16); at <= Math.min(pcm.length - n, coarse + 16); at++) {
    const value = score(at);
    if (value > peak) { peak = value; best = at; }
  }
  return peak >= 0.008 ? { offset: best, amplitude: peak } : null;
}
