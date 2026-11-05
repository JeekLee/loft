/* global AudioWorkletProcessor, currentFrame, registerProcessor */
/* The frame timestamp is the AudioContext frame, never message-arrival wall time. */
class CalibrationRecorder extends AudioWorkletProcessor {
  process(inputs) {
    const channel = inputs[0]?.[0];
    if (channel) {
      const samples = new Float32Array(channel);
      this.port.postMessage({ frame: currentFrame, samples }, [samples.buffer]);
    }
    return true;
  }
}
registerProcessor("loft-calibration-recorder", CalibrationRecorder);
