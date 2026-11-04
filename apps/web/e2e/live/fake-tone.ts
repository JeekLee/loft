import { existsSync, renameSync, statSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";

/**
 * A steady 440 Hz sine WAV (48 kHz, mono, 16-bit, 4 s, amplitude 0.5) for Chromium's
 * `--use-file-for-fake-audio-capture` (looped by Chromium). The default fake microphone only beeps now and then,
 * so a received-RMS check could poll between beeps; a steady tone makes "hears" and "silent" plain thresholds.
 * Written once per machine under the OS temp dir (same content every time): to a temporary name, then renamed, and
 * reused only at its exact size, so an interrupted write is never picked up.
 */
export function fakeToneWav(): string {
  const path = join(tmpdir(), "loft-e2e-tone-440hz-v1.wav");
  const rate = 48_000;
  const samples = rate * 4;
  if (existsSync(path) && statSync(path).size === 44 + samples * 2) return path;
  const data = Buffer.alloc(samples * 2);
  for (let i = 0; i < samples; i += 1) {
    data.writeInt16LE(Math.round(0.5 * 32_767 * Math.sin((2 * Math.PI * 440 * i) / rate)), i * 2);
  }
  const header = Buffer.alloc(44);
  header.write("RIFF", 0, "ascii");
  header.writeUInt32LE(36 + data.length, 4);
  header.write("WAVE", 8, "ascii");
  header.write("fmt ", 12, "ascii");
  header.writeUInt32LE(16, 16); // PCM chunk size
  header.writeUInt16LE(1, 20); // PCM
  header.writeUInt16LE(1, 22); // mono
  header.writeUInt32LE(rate, 24);
  header.writeUInt32LE(rate * 2, 28); // byte rate
  header.writeUInt16LE(2, 32); // block align
  header.writeUInt16LE(16, 34); // bits per sample
  header.write("data", 36, "ascii");
  header.writeUInt32LE(data.length, 40);
  const partial = `${path}.${process.pid}.tmp`;
  writeFileSync(partial, Buffer.concat([header, data]));
  renameSync(partial, path);
  return path;
}
