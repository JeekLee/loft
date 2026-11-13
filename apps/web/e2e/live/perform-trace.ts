/// <reference lib="dom" />
/** Browser-only observers installed before app load. All instrumentation is opt-in and test-owned. */
export function installPerformObservers(diagnostics: boolean) {
  type Event = { type: string; at: number; ctxTime?: number; [key: string]: unknown };
  const g = globalThis as { __loftWorldSend?: (bytes: number[]) => void; __loftRingTest?: { injectLate(): void }; __loftTrace?: Event[]; __loftTraceEvent?: (type: string, data: Record<string, unknown>) => void };
  const NativeSocket = WebSocket;
  globalThis.WebSocket = class extends NativeSocket {
    constructor(url: string | URL, protocols?: string | string[]) {
      super(url, protocols);
      if (new URL(String(url), location.href).pathname === "/ws") g.__loftWorldSend = (bytes) => {
        if (this.readyState !== NativeSocket.OPEN) throw new Error("Real world socket is not open");
        this.send(new Uint8Array(bytes));
      };
    }
  };
  let context: BaseAudioContext | undefined, decodedTimestamp: number | undefined;
  const trace = (type: string, data: Record<string, unknown>) => {
    if (!diagnostics) return;
    const events = g.__loftTrace ??= [];
    if (events.length < 30_000) events.push({ type, at: performance.now(), ctxTime: context?.currentTime, ...data });
  };
  if (diagnostics) g.__loftTraceEvent = trace;
  const Native = AudioWorkletNode;
  globalThis.AudioWorkletNode = class extends Native {
    constructor(ctx: BaseAudioContext, name: string, options?: AudioWorkletNodeOptions) {
      super(ctx, name, options); context = ctx;
      if (name !== "loft-perform-ring") return;
      g.__loftRingTest = { injectLate: () => {
        for (let i = 0; i < 10; i++) this.port.postMessage({ type: "chunk", target: Math.round((ctx.currentTime - 0.1) * 48000), pcm: new Float32Array(960) });
      } };
      if (!diagnostics) return;
      const pending: Record<string, unknown>[] = [], port = this.port, post = port.postMessage.bind(port);
      const writable = port as unknown as { postMessage(data: unknown, transfer?: Transferable[]): void };
      writable.postMessage = (data: { type?: string; target?: number; pcm?: Float32Array; frames?: number }, transfer?: Transferable[]) => {
        if (data.type === "chunk") {
          const meta = { target: data.target, frames: data.pcm?.length, timestamp: decodedTimestamp };
          pending.push(meta); trace("ring-placement", meta);
        } else trace("ring-command", { command: data.type, frames: data.frames });
        post(data, transfer ?? []);
      };
      port.addEventListener("message", ({ data }: MessageEvent<Record<string, unknown>>) => {
        if (typeof data.marginMs === "number") trace("ring-margin", { ...pending.shift(), ...data });
        else if (data.diagnostic) trace("concealment", data);
      });
      port.start();
    }
  };
  if (!diagnostics) return;
  // Continuous decoders run in a worker (M21 P3, shared/lib/webcodecs): trace its Opus traffic like the main-thread decoder.
  const NativeWorker = Worker;
  globalThis.Worker = class extends NativeWorker {
    private traceCodec = "";
    constructor(url: string | URL, options?: WorkerOptions) {
      super(url, options);
      if (!String(url).includes("audio-decoder.worker")) return;
      this.addEventListener("message", ({ data }: MessageEvent<{ type: string; timestamp?: number; numberOfFrames?: number; message?: string }>) => {
        if (data.type === "output" && this.traceCodec === "opus") { decodedTimestamp = data.timestamp; trace("decoded", { timestamp: data.timestamp, frames: data.numberOfFrames }); }
        else if (data.type === "error") trace("decoder-error", { codec: this.traceCodec, error: data.message });
      });
    }
    override postMessage(message: unknown, options?: Transferable[] | StructuredSerializeOptions) {
      const data = message as { type?: string; timestamp?: number; config?: { codec: string } };
      if (data.type === "configure") this.traceCodec = data.config?.codec ?? "";
      if (data.type === "decode" && this.traceCodec === "opus") trace("decode-input", { timestamp: data.timestamp });
      super.postMessage(message, options as StructuredSerializeOptions);
    }
  };
  type Data = { timestamp: number; numberOfFrames: number };
  type Init = { output(data: Data): void; error(error: unknown): void };
  type Config = { codec: string };
  type Chunk = { timestamp: number };
  type Decoder = { configure(config: Config): void; decode(chunk: Chunk): void };
  const api = globalThis as unknown as { AudioDecoder: new (init: Init) => Decoder };
  const Decoder = api.AudioDecoder;
  api.AudioDecoder = class extends Decoder {
    private readonly traceState: Config;
    constructor(init: Init) {
      const state = { codec: "" };
      super({ ...init, output: (data) => {
        if (state.codec === "opus") { decodedTimestamp = data.timestamp; trace("decoded", { timestamp: data.timestamp, frames: data.numberOfFrames }); }
        init.output(data);
      }, error: (error) => { trace("decoder-error", { codec: state.codec, error: String(error) }); init.error(error); } });
      this.traceState = state;
    }
    override configure(config: Config) { this.traceState.codec = config.codec; super.configure(config); }
    override decode(chunk: Chunk) { if (this.traceState.codec === "opus") trace("decode-input", { timestamp: chunk.timestamp }); super.decode(chunk); }
  };
}
