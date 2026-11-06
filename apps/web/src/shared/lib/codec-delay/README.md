# Raw decoder calibration pulses

These self-authored fixtures contain a 3 kHz Gaussian pulse: for `n = -96..96`,
`amplitude * cos(2π * 3000 * n / rate) * exp(-n² / 800)`, with silence elsewhere.
No third-party recording is included. Keep MP3 files larger than Vite's 4 KiB inline
threshold: runtime fetch must remain same-origin under production CSP.

- `mp3-{44100,48000}.mp3`: lamejs 1.2.1 bundled `Mp3Encoder(1, rate, 128)`,
  twelve 1152-sample blocks, pulse center 2304, Int16 amplitude 24000;
  concatenate each `encodeBuffer` result and `flush`. No Info/Xing tag.
  The encoder adds 576 samples; runtime measurement subtracts this from the raw offset.
- `opus.json`: Chromium 156 WebCodecs `AudioEncoder`, mono 48 kHz, 64 kbit/s,
  one 7680-sample f32-planar AudioData at timestamp 0, pulse center 2880,
  amplitude .75; encode, flush, then copy each output chunk into a byte array.
  Raw Opus has no container pre-skip. Chromium's existing sender timing includes
  the measured 312-sample raw offset. Receivers subtract only their measured
  difference from 312, preserving the M6 Chromium placement.

The runtime decoder never encodes. All probes use submission FIFO and close all
AudioData and decoder resources. `playwright.decoder.config.ts` runs the same
production measurement in Chromium, Firefox and WebKit.
