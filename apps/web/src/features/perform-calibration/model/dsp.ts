/** 10 ms Hann-windowed sweep; the same waveform is used by the scheduler and matched filter. */
export function chirp(rate: number, index = 0): Float32Array<ArrayBuffer> {
  return Float32Array.from({ length: Math.round(rate * 0.01) }, (_, i) => {
    const t = i / rate;
    return 0.5 * (1 - Math.cos(2 * Math.PI * t / 0.01)) * Math.sin(2 * Math.PI * ((400 + index * 500) * t + 20_000 * t * t));
  });
}

const quantile = (sorted: number[], p: number) => {
  const index = (sorted.length - 1) * p;
  const lower = Math.floor(index);
  return sorted[lower]! + (sorted[Math.ceil(index)]! - sorted[lower]!) * (index - lower);
};

export function summarize(delays: number[]): number | null {
  if (delays.length < 5 || delays.some((v) => !Number.isFinite(v) || v < 0)) return null;
  const sorted = [...delays].sort((a, b) => a - b);
  if (quantile(sorted, 0.75) - quantile(sorted, 0.25) > 10) return null;
  return quantile(sorted, 0.5);
}

/**
 * Each of the eight chirps has its own frequency band, so delays over 500 ms cannot alias to a
 * following click. Search up to two seconds. Decimation to ~12 kHz keeps the filter inexpensive;
 * the highest sweep ends at 4.3 kHz. Parabolic peak interpolation is sub-sample.
 */
export function detectLatency(samples: Float32Array, rate: number): number | null {
  const stride = Math.max(1, Math.floor(rate / 12_000));
  const data = samples.filter((_, i) => i % stride === 0);
  const hz = rate / stride;
  const delays: number[] = [];
  for (let click = 0; click < 8; click++) {
    const pulse = chirp(rate, click).filter((_, i) => i % stride === 0);
    const pulseEnergy = pulse.reduce((sum, v) => sum + v * v, 0);
    const start = Math.round(click * 0.5 * hz);
    const end = Math.min(start + Math.floor(2 * hz), data.length - pulse.length);
    const scores = new Float32Array(Math.max(0, end - start));
    let best = -1;
    let bestScore = 0;
    for (let pos = start; pos < end; pos++) {
      let dot = 0;
      let energy = 0;
      for (let j = 0; j < pulse.length; j++) {
        const value = data[pos + j]!;
        dot += value * pulse[j]!;
        energy += value * value;
      }
      const score = energy > 1e-6 ? Math.abs(dot) / Math.sqrt(energy * pulseEnergy) : 0;
      scores[pos - start] = score;
      if (score > bestScore) { bestScore = score; best = pos - start; }
    }
    if (bestScore < 0.65 || best < 0) continue;
    const left = scores[best - 1] ?? bestScore;
    const right = scores[best + 1] ?? bestScore;
    const denominator = left - 2 * bestScore + right;
    const offset = best === 0 || best === scores.length - 1 || denominator === 0 ? 0 : Math.max(-0.5, Math.min(0.5, 0.5 * (left - right) / denominator));
    delays.push((best + offset) / hz * 1000);
  }
  return summarize(delays);
}
