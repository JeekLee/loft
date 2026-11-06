/** Live I4 fixture: real world authority, browser voice lifecycle, LiveKit and microphone.
 * Only the music timeline/SC provider is hermetic. Native music never enters the voice output bus.
 */
import { ClientMessageSchema, create } from "@loft/protocol";
import { createBrowserVoice } from "@/entities/voice";
import { createPlaybackSession } from "@/entities/playback";
import { createAudioElementPlayer, createSoundCloudPlayer, type SCNamespace, type SCWidget } from "@/features/playback-player";
import { createSocketClient } from "@/shared/api/realtime";
import { http } from "@/shared/api/http";
import { sharedAudio } from "@/shared/lib/audio";
import { clientEnv } from "@/shared/config/client-env";

if (!clientEnv.isDev) throw new Error("Test fixture is dev-only");
let positions = { selfUserId: null as string | null, positions: {} as Record<string, { x: number; y: number }> };
const positionListeners = new Set<(state: typeof positions, before: typeof positions) => void>();
const voice = createBrowserVoice({ debug: true, random: Math.random, onUnauthorized() {}, positions: {
  getState: () => positions,
  subscribe(listener) { positionListeners.add(listener); return () => positionListeners.delete(listener); },
} });
const socket = createSocketClient({ url: `${location.protocol === "https:" ? "wss:" : "ws:"}//${location.host}/ws`, now: Date.now, random: Math.random });
const send = (body: NonNullable<Parameters<typeof create<typeof ClientMessageSchema>>[1]>["body"]) => socket.send(create(ClientMessageSchema, { body }));
socket.onStatus(status => { if (status === "open") send({ case: "joinWorld", value: {} }); });
socket.onMessage(message => {
  if (message.body.case === "snapshot") {
    const value = message.body.value;
    const before = positions;
    positions = { selfUserId: value.selfUserId, positions: Object.fromEntries(value.presences.map(person => [person.userId, { x: person.x, y: person.y }])) };
    positionListeners.forEach(listener => listener(positions, before));
  }
  if (message.body.case === "voiceAudibleSet") voice.receiveAudibleSet(message.body.value);
});

const watched = new Set<HTMLMediaElement>(), expectedPauses = new Map<HTMLMediaElement, number>();
const unexpectedPauses: string[] = [];
let ownedPauseDepth = 0;
const ownedPause = (run: () => void) => { ownedPauseDepth++; try { run(); } finally { ownedPauseDepth--; } };
const originalPause = HTMLMediaElement.prototype.pause;
HTMLMediaElement.prototype.pause = function () {
  if (ownedPauseDepth > 0 && watched.has(this) && !this.paused) expectedPauses.set(this, (expectedPauses.get(this) ?? 0) + 1);
  originalPause.call(this);
};
const musicElement = () => {
  const element = new Audio(); watched.add(element);
  element.addEventListener("pause", () => {
    const expected = expectedPauses.get(element) ?? 0;
    if (expected > 0) expectedPauses.set(element, expected - 1);
    else if (!element.ended) unexpectedPauses.push(element.src);
  });
  return element;
};
const nativeEngine = createAudioElementPlayer({ audio: sharedAudio, createElement: musicElement });
// Only playback-port commands may request music pauses. A voice/SDK script pause is unexpected,
// just like a browser-generated pause; a subsequent automatic recovery cannot hide it.
const native = { ...nativeEngine,
  pause: () => ownedPause(() => nativeEngine.pause?.()),
  stop: () => ownedPause(() => nativeEngine.stop()),
  keepAlive: (enabled: boolean) => ownedPause(() => nativeEngine.keepAlive?.(enabled)),
  dispose: () => ownedPause(() => nativeEngine.dispose()),
};
const scMedia = musicElement(); scMedia.src = "/coexist.mp3?sc=first";
const callbacks = new Map<string, (data?: { currentPosition: number }) => void>();
let scLoads = 0;
const widget: SCWidget = {
  bind: (event, listener) => callbacks.set(event, listener), unbind: event => { callbacks.delete(event); },
  load: (_url, options) => { scMedia.src = `/coexist.mp3?sc=${++scLoads}`; queueMicrotask(() => { if (typeof options.callback === "function") options.callback(); }); },
  play() { void scMedia.play().then(() => callbacks.get("PLAY")?.(), () => callbacks.get("ERROR")?.()); },
  pause: () => ownedPause(() => scMedia.pause()), seekTo: ms => { scMedia.currentTime = ms / 1000; callbacks.get("SEEK")?.({ currentPosition: ms }); },
  setVolume: value => { scMedia.volume = value / 100; },
  getCurrentSound: cb => cb({ duration: 120000, full_duration: 120000 }), getDuration: cb => cb(120000),
  getPosition: cb => cb(scMedia.currentTime * 1000),
};
const Widget = Object.assign(() => { queueMicrotask(() => callbacks.get("READY")?.()); return widget; }, {
  Events: Object.fromEntries(["READY", "PLAY", "PAUSE", "FINISH", "SEEK", "ERROR", "PLAY_PROGRESS"].map(event => [event, event])),
});
const sc = createSoundCloudPlayer({ loadApi: async () => ({ Widget }) as unknown as SCNamespace });
sc.mount(document.body);
const music = createPlaybackSession({ audio: native, soundcloud: sc, now: Date.now, clockOffset: () => 0,
  fetchMedia: async id => ({ audioUrl: `/coexist.mp3?item=${id}`, coverUrl: null, lyrics: null, lyricsKind: "NONE",
    encoderDelaySamples: null, encoderPaddingSamples: null, expiresAt: Date.now() + 600000 }),
  storage: null, requestPlayback() {}, unlock: { clear() {}, report() {} } });
music.setChannel("studio:fixture");
let version = 0n, source: "UPLOAD" | "SOUNDCLOUD" = "UPLOAD";
const replaceMusic = (next: typeof source) => {
  source = next;
  music.receive({ channelId: "studio:fixture", version: ++version, upcoming: [], listenerDelayMs: 0,
    nowPlaying: { startedAtServerMs: Date.now(), delayMs: 0, item: { itemId: String(version), source, sourceRef: String(version),
      title: "Coexistence", durationMs: 120000, perform: false, hasCover: false, thumbnailUrl: null, lyrics: "NONE", addedBy: { userId: "me", name: "me" } } } });
};
const ctx = sharedAudio.context();
const output = ctx.createAnalyser(); output.fftSize = 2048;
// This is the destination bus AFTER per-participant gain, containing voice only. Native mp3/SC bypass it.
sharedAudio.master().connect(output);
const samples = new Float32Array(output.fftSize);
const receivedRms = () => Math.max(0, ...Object.values(voice.debugView().rmsAll()).filter((value): value is number => value !== null));
const outputRms = () => { output.getFloatTimeDomainData(samples); return Math.sqrt(samples.reduce((sum, sample) => sum + sample * sample, 0) / samples.length); };
export type CoexistProbe = { id: string | null; voice: string; mic: string; music: string; source: string; position: number | null;
  outputRms: number; receivedRms: number; context: string; unexpectedPauses: string[]; subscribed: string[] };
const harness = {
  async join() {
    if (!positions.selfUserId) throw new Error("World has not joined");
    voice.worldJoined(positions.selfUserId);
    // Ask the real authority for a fresh hearing set after the voice session's fail-closed reset.
    send({ case: "requestSnapshot", value: {} });
    await voice.startAudio();
  },
  leave: () => voice.leave(), enableMic: () => voice.enableMic(), disableMic: () => voice.disableMic(),
  silenceVoice: (id: string, silent: boolean) => voice.setGainOverride(id, silent ? 0 : null),
  replaceMusic,
  probe: (): CoexistProbe => ({ id: positions.selfUserId, voice: voice.store.getState().status, mic: voice.store.getState().mic,
    source, music: music.store.getState().player, position: source === "SOUNDCLOUD" ? (scMedia.paused ? null : scMedia.currentTime * 1000) : music.debugView().positionMs(),
    outputRms: outputRms(), receivedRms: receivedRms(), context: ctx.state, unexpectedPauses: [...unexpectedPauses], subscribed: voice.debugView().subscribedIds() }),
  dispose() { voice.dispose(); music.dispose(); socket.disconnect(); output.disconnect(); watched.clear(); HTMLMediaElement.prototype.pause = originalPause; },
};
export type CoexistHarness = typeof harness;
Object.assign(window, { __coexist: harness });
await http.get("/api/me");
socket.connect();
