// A worker per receiver: the control port survives unsubscribe/resubscribe. No frame
// or acknowledgement round trip to the main thread is on NetEq's critical path.
self.onrtctransform = ({ transformer }) => {
  const { port } = transformer.options;
  let generation = 0, enabled = transformer.options.enabled;
  port.onmessage = ({ data }) => {
    if (data.type === "route") { generation = data.generation; enabled = data.enabled; }
  };
  const transform = new TransformStream({
    transform(frame, controller) {
      if (!enabled) { controller.enqueue(frame); return; }
      try {
        // The native writable transfers the frame's ArrayBuffer. Snapshot before
        // enqueue: handing it off can synchronously detach the original data.
        const data = frame.data.slice(0), metadata = frame.getMetadata();
        port.postMessage({ type: "frame", generation, data, timestamp: frame.timestamp ?? metadata.rtpTimestamp, metadata }, [data]);
      } catch {
        // A copy failure must never stop ordinary decoded voice.
        enabled = false;
        try { port.postMessage({ type: "error" }); } catch { /* a closed port must not stop NetEq */ }
      } finally {
        controller.enqueue(frame);
      }
    },
  });
  transformer.readable.pipeThrough(transform).pipeTo(transformer.writable)
    .catch(() => port.postMessage({ type: "error" }));
};
