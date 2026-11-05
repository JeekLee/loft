/** Synthetic singer: 30 ms Hann tones, 120 BPM. No acoustic-device/calibration accuracy is implied. */
export const RATE = 48_000;
export const beatMs = (beat: number) => 500 + beat * 500;
export const clickHz = (beat: number) => 500 + (beat % 8) * 150;
export const beepHz = (beat: number) => 2000 + (beat % 8) * 300;
export function tone(hz: number, rate = RATE): Float32Array {
  const out = new Float32Array(Math.round(rate * 0.03));
  for (let i = 0; i < out.length; i++)
    out[i] = 0.3 * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (out.length - 1))) * Math.sin(2 * Math.PI * hz * i / rate);
  return out;
}

/** Hann quadrature matched filter, computed with three complex prefix sums per frequency.
 * Search is ±200ms; each frequency repeats only every four seconds. Absolute calibrated
 * amplitude guards (S1 v2) keep missing/fractured beeps out of successful measurements.
 */
function detect(pcm: Float32Array, rate: number, expected: number, hz: number) {
  const width = Math.round(rate * 0.03), theta = 2 * Math.PI / (width - 1);
  const lo = Math.max(0, Math.round(expected - rate * 0.2));
  const hi = Math.min(pcm.length, Math.round(expected + rate * 0.23));
  const samples = pcm.subarray(lo, hi);
  const sums = [-1, 0, 1].map((side) => {
    const real = new Float64Array(samples.length + 1), imaginary = new Float64Array(samples.length + 1);
    for (let i = 0; i < samples.length; i++) {
      const phase = (2 * Math.PI * hz / rate + side * theta) * i;
      real[i + 1] = real[i]! + samples[i]! * Math.cos(phase);
      imaginary[i + 1] = imaginary[i]! - samples[i]! * Math.sin(phase);
    }
    return { real, imaginary };
  });
  const energy: number[] = [];
  for (let lag = 0; lag + width <= samples.length; lag++) {
    let real = 0, imaginary = 0;
    for (let band = 0; band < 3; band++) {
      const sum = sums[band]!, phase = (band - 1) * theta * lag, weight = band === 1 ? 0.5 : -0.25;
      const r = sum.real[lag + width]! - sum.real[lag]!, im = sum.imaginary[lag + width]! - sum.imaginary[lag]!;
      real += weight * (r * Math.cos(phase) - im * Math.sin(phase));
      imaginary += weight * (r * Math.sin(phase) + im * Math.cos(phase));
    }
    energy.push(Math.hypot(real, imaginary) * 16 / (3 * (width - 1)));
  }
  let best = 0;
  for (let i = 1; i < energy.length; i++) if (energy[i]! > energy[best]!) best = i;
  const a = energy[best - 1] ?? 0, b = energy[best] ?? 0, c = energy[best + 1] ?? 0;
  const adjustment = a - 2 * b + c === 0 ? 0 : 0.5 * (a - c) / (a - 2 * b + c);
  const noise = energy.filter((_, i) => Math.abs(i - best) > rate * 0.04).sort((a, b) => a - b);
  return { onset: lo + best + adjustment, amplitude: b,
    snr: b / Math.max(1e-6, noise[Math.floor(noise.length / 2)] ?? 0) };
}
export type BeatResult = { kind: "ok" | "late" | "partial" | "missing"; errorMs: number; clickSample: number; beepSample: number; clickAmplitude: number; beepAmplitude: number };
export function analyseBeat(pcm: Float32Array, rate: number, expected: number, clickFrequency: number, beepFrequency: number,
  nominalClick = 0.3, nominalBeep = 0.3): BeatResult {
  const click = detect(pcm, rate, expected, clickFrequency), beep = detect(pcm, rate, expected, beepFrequency);
  const errorMs = (beep.onset - click.onset) * 1000 / rate;
  const missing = click.amplitude < nominalClick * 0.2 || beep.amplitude < nominalBeep * 0.2 || click.snr < 8 || beep.snr < 8;
  const partial = click.amplitude < nominalClick * 0.7 || beep.amplitude < nominalBeep * 0.7;
  return { kind: missing ? "missing" : partial ? "partial" : Math.abs(errorMs) > 50 ? "late" : "ok", errorMs, clickSample: click.onset, beepSample: beep.onset,
    clickAmplitude: click.amplitude, beepAmplitude: beep.amplitude };
}
export function summariseErrors(errors: readonly number[]) {
  if (!errors.length) throw new Error("No measured beats");
  const sorted = errors.map(Math.abs).sort((a, b) => a - b);
  const at = (p: number) => sorted[Math.ceil(sorted.length * p) - 1]!;
  return { n: sorted.length, p50: at(0.5), p95: at(0.95), max: sorted.at(-1)! };
}
