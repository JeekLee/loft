/**
 * Test mp3s built in code at test time (no binaries in the repo, plan P2/P10): MPEG-1 Layer III, 44.1 kHz, 128 kbps
 * joint stereo frames with silent (zero) payloads — the same shape as the server's `Mp3Fixtures.cbr`. The server
 * accepts them (frame sync, length by counting frames) and Chromium plays them as silence with a moving
 * `currentTime`, which is all the sync scenarios measure.
 */
const FRAME_BYTES = 417; // 144 * 128000 / 44100, no padding
const SAMPLES_PER_FRAME = 1152;
const SAMPLE_RATE = 44_100;

/** A silent CBR mp3 of about `seconds` seconds (whole frames, 26.12 ms each). */
export function silentMp3(seconds: number): Buffer {
  const frames = Math.ceil((seconds * SAMPLE_RATE) / SAMPLES_PER_FRAME);
  const out = Buffer.alloc(frames * FRAME_BYTES);
  for (let i = 0; i < frames; i++) {
    const at = i * FRAME_BYTES;
    out[at] = 0xff;
    out[at + 1] = 0xfb; // MPEG-1, Layer III, no CRC
    out[at + 2] = 9 << 4; // 128 kbps, 44.1 kHz, no padding
    out[at + 3] = 0x40; // joint stereo
  }
  return out;
}

/** The length the server computes for `silentMp3(seconds)` (whole frames). */
export const silentMp3DurationMs = (seconds: number) =>
  Math.floor((Math.ceil((seconds * SAMPLE_RATE) / SAMPLES_PER_FRAME) * SAMPLES_PER_FRAME * 1000) / SAMPLE_RATE);
