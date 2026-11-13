// Continuous WebCodecs audio decoding off the main thread (M21 P3, ADR-0017). Chromium advances an AudioDecoder one
// packet per turn of its owner's event loop, so on a busy page a main-thread decoder falls below real time.
// Protocol (in order): ready{supported} first; output/flushed/error after. A missing AudioDecoder answers
// supported:false and the owner decodes on its own thread instead (Safari before worker WebCodecs).
const supported = typeof AudioDecoder === "function" && typeof EncodedAudioChunk === "function";
self.postMessage({ type: "ready", supported });
let decoder = null, failed = false;
const fail = (error) => {
  if (failed) return;
  failed = true; decoder = null;
  try { self.postMessage({ type: "error", message: String(error) }); } catch { /* the owner already closed */ }
};
self.onmessage = ({ data }) => {
  if (!supported || failed) return;
  try {
    if (data.type === "configure") {
      decoder = new AudioDecoder({
        output(audio) {
          try {
            const planes = [];
            for (let planeIndex = 0; planeIndex < audio.numberOfChannels; planeIndex++) {
              const plane = new Float32Array(audio.numberOfFrames);
              audio.copyTo(plane, { planeIndex, format: "f32-planar" });
              planes.push(plane);
            }
            self.postMessage({ type: "output", timestamp: audio.timestamp, numberOfFrames: audio.numberOfFrames,
              numberOfChannels: audio.numberOfChannels, sampleRate: audio.sampleRate, planes }, planes.map((plane) => plane.buffer));
          } catch (error) { fail(error); }
          finally { audio.close(); }
        },
        error: fail,
      });
      decoder.configure(data.config);
    } else if (data.type === "decode") {
      decoder.decode(new EncodedAudioChunk({ type: "key", timestamp: data.timestamp, data: data.data }));
    } else if (data.type === "flush") {
      const id = data.id;
      decoder.flush().then(() => { if (!failed) self.postMessage({ type: "flushed", id }); }, fail);
    }
  } catch (error) { fail(error); }
};
