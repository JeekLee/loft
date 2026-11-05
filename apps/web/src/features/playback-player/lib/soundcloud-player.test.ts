// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
import type { PlayerEvent } from "@/entities/playback";
import { createSoundCloudPlayer } from "./soundcloud-player";
import type { SCNamespace, SCSound } from "./soundcloud-api";

function fake() {
  const callbacks = new Map<string, () => void>();
  const sound: SCSound = { duration: 120000, full_duration: 120000 };
  const widget = { bind: vi.fn((event: string, cb: () => void) => callbacks.set(event, cb)), unbind: vi.fn(),
    load: vi.fn(), play: vi.fn(() => callbacks.get("PLAY")?.()), pause: vi.fn(() => callbacks.get("PAUSE")?.()),
    seekTo: vi.fn(() => callbacks.get("SEEK")?.()), setVolume: vi.fn(),
    getCurrentSound: vi.fn((cb: (s: SCSound) => void) => cb(sound)), getDuration: vi.fn((cb: (n: number) => void) => cb(120000)),
    getPosition: vi.fn((cb: (n: number) => void) => cb(0)) };
  const Widget = Object.assign(vi.fn(() => widget), { Events: Object.fromEntries(["READY", "PLAY", "PAUSE", "SEEK", "FINISH", "ERROR"].map((x) => [x, x])) });
  return { widget, sound, emit: (event: string) => callbacks.get(event)?.(), api: { Widget } as unknown as SCNamespace };
}
async function setup() {
  vi.useFakeTimers();
  const f = fake();
  const player = createSoundCloudPlayer({ loadApi: async () => f.api, now: () => Date.now() });
  const events: PlayerEvent[] = [];
  player.onEvent((e) => events.push(e));
  player.mount(document.createElement("div"));
  player.load("123", 12000);
  player.play();
  await vi.advanceTimersByTimeAsync(0);
  f.emit("READY");
  return { ...f, player, events };
}
afterEach(() => { vi.useRealTimers(); vi.restoreAllMocks(); });
describe("SoundCloud listener player", () => {
  it("surfaces a failed API load as unplayable", async () => {
    const player = createSoundCloudPlayer({ loadApi: async () => { throw new Error("offline"); } });
    const event = vi.fn(); player.onEvent(event);
    player.mount(document.createElement("div")); player.load("123", 0); player.play();
    await Promise.resolve(); await Promise.resolve();
    expect(event).toHaveBeenCalledWith("unplayable");
    player.dispose();
  });
  it("ignores stale async position callbacks after disposal", async () => {
    const f = await setup();
    let reply: ((ms: number) => void) | null = null;
    f.widget.getPosition.mockImplementation(cb => { reply = cb; });
    await vi.advanceTimersByTimeAsync(3000);
    f.widget.seekTo.mockClear(); f.player.dispose();
    (reply as unknown as (ms: number) => void)(0);
    expect(f.widget.seekTo).not.toHaveBeenCalled();
  });
  it("can dispose after React already detached the frame", async () => {
    const f = await setup();
    f.widget.unbind.mockImplementation(() => { throw new Error("detached postMessage"); });
    f.widget.pause.mockImplementation(() => { throw new Error("detached postMessage"); });
    expect(() => f.player.dispose()).not.toThrow();
  });
  it("ignores PAUSE echoed by its own seek without a session feedback loop", async () => {
    const f = await setup();
    f.widget.seekTo.mockClear();
    f.widget.seekTo.mockImplementation(() => { f.emit("SEEK"); f.emit("PAUSE"); });
    f.player.onEvent(event => { if (event === "interrupted") { f.player.seek(15000); f.player.play(); } });
    expect(() => f.player.seek(13000)).not.toThrow();
    expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
    f.player.dispose();
  });
  it("seeks then plays the timeline and scales volume", async () => {
    const f = await setup();
    expect(f.widget.seekTo).toHaveBeenCalledWith(12000);
    expect(f.events).toContain("playing");
    f.player.setVolume(0.3); expect(f.widget.setVolume).toHaveBeenLastCalledWith(30);
    f.player.dispose();
  });
  it.each(["PAUSE", "SEEK", "FINISH"])("locks external %s without looping on echoed commands", async (event) => {
    const f = await setup();
    const at = Date.now();
    f.widget.getPosition.mockImplementation((cb) => cb(12000 + Date.now() - at));
    await vi.advanceTimersByTimeAsync(4000);
    f.widget.seekTo.mockClear();
    f.emit(event);
    expect(f.events).toContain("interrupted");
    f.player.seek(16000); f.player.play();
    expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
    f.player.stop();
    expect(f.events.filter((e) => e === "interrupted")).toHaveLength(1);
    f.player.dispose();
  });
  it("stays silent after errors until another load", async () => {
    const f = await setup(); f.emit("ERROR");
    expect(f.events).toContain("unplayable");
    f.widget.play.mockClear(); f.player.play(); f.emit("PAUSE");
    expect(f.widget.play).not.toHaveBeenCalled(); expect(f.widget.pause).toHaveBeenCalled();
    f.player.dispose();
  });
  it.each([25, 1000])("allows full-track encoding differences of %s ms (R22)", async (difference) => {
    const f = await setup();
    f.sound.full_duration = 120000 + difference;
    f.emit("READY");
    expect(f.events).not.toContain("snippet");
    f.player.dispose();
  });
  it.each(["policy", "length"])("silences snippets detected by %s", async (kind) => {
    const f = await setup();
    if (kind === "policy") f.sound.policy = "SNIP"; else f.sound.full_duration = 240000;
    f.emit("READY");
    expect(f.events).toContain("snippet");
    f.widget.play.mockClear(); f.player.play(); expect(f.widget.play).not.toHaveBeenCalled();
    f.player.dispose();
  });
  it("re-measures immediately on return even during the quiet period", async () => {
    const f = await setup();
    f.widget.getPosition.mockClear(); f.widget.seekTo.mockClear();
    f.player.resync?.(13000);
    expect(f.widget.getPosition).toHaveBeenCalledTimes(1);
    expect(f.widget.seekTo).toHaveBeenCalledWith(13000);
    f.player.dispose();
  });
  it("checks each second, waits three seconds after seeking, and stops seeking hidden tabs", async () => {
    const f = await setup();
    f.widget.seekTo.mockClear();
    await vi.advanceTimersByTimeAsync(2000); expect(f.widget.seekTo).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1000); expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
    vi.spyOn(document, "visibilityState", "get").mockReturnValue("hidden");
    await vi.advanceTimersByTimeAsync(10000); expect(f.widget.seekTo).toHaveBeenCalledTimes(1);
    f.player.dispose();
  });
});
