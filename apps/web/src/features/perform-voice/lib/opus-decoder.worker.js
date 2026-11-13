// Listener ring decoder (M21 P3, ADR-0017). Off the main thread: Chromium advances an AudioDecoder one packet per
// turn of its owner's event loop, so a busy page would fall behind real time. Outputs are posted in decode order.
const fail = (error) => {
  try { self.postMessage({ type: "error", message: String(error) }); } catch { /* the owner already closed */ }
};
let decoder = null;
try {
  decoder = new AudioDecoder({
    output(audio) {
      try {
        const pcm = new Float32Array(audio.numberOfFrames);
        audio.copyTo(pcm, { planeIndex: 0, format: "f32-planar" });
        self.postMessage({ type: "output", timestamp: audio.timestamp, pcm }, [pcm.buffer]);
      } catch (error) { fail(error); }
      finally { audio.close(); }
    },
    error: fail,
  });
  decoder.configure({ codec: "opus", sampleRate: 48000, numberOfChannels: 1 });
} catch (error) { decoder = null; fail(error); }
self.onmessage = ({ data }) => {
  if (data.type !== "decode" || !decoder) return;
  try { decoder.decode(new EncodedAudioChunk({ type: "key", timestamp: data.timestamp, data: data.data })); }
  catch (error) { decoder = null; fail(error); }
};
