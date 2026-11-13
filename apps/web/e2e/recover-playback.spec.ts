/// <reference lib="dom" />
import { devices, expect, test } from "./hermetic-fixtures";
import { freezeClock } from "./support";

const pixel = { ...devices["Pixel 7"] };
Reflect.deleteProperty(pixel, "defaultBrowserType");
test.use(pixel);

for (const mode of ["hidden-loading", "timeout", "blocked"] as const) {
  const blocked = mode === "blocked";
  test(`Android recovers ${blocked ? "blocked on first tap" : mode === "timeout" ? "transient READY timeout on return" : "frozen SoundCloud READY on return"} at the timeline position`, async ({ page }) => {
    await page.route("**/api/me", route => route.fulfill({ status: 401, contentType: "application/json", body: "{}" }));
    await page.route("https://w.soundcloud.com/**", route => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
    // Installed before navigation and paused a lead ahead of the page's own fake now: the old install-after-goto +
    // `pauseAt(Node now + 1 s)` threw "Cannot fast-forward to the past" whenever the two calls were > 1 s apart.
    const clock = await freezeClock(page);
    await page.goto("/");
    await clock.pause();
    await page.evaluate(async (blocked) => {
      const playerPath = "/src/features/playback-player/lib/soundcloud-player.ts";
      const sessionPath = "/src/entities/playback/model/playback-session.ts";
      const { createSoundCloudPlayer } = await import(playerPath);
      const { createPlaybackSession } = await import(sessionPath);
      const callbacks = new Map<string, () => void>();
      let playing = false, at = Date.now(), position = 0, loads = 0, allow = !blocked;
      const widget = {
        bind(event: string, callback: () => void) { callbacks.set(event, callback); if (blocked && event === "READY") setTimeout(callback, 0); },
        unbind(event: string) { callbacks.delete(event); },
        load(_url: string, options: { callback(): void }) { loads++; setTimeout(options.callback, 0); },
        play() { if (allow) { playing = true; at = Date.now(); callbacks.get("PLAY")?.(); } },
        pause() { playing = false; }, seekTo(ms: number) { position = ms; at = Date.now(); }, setVolume() {},
        getPosition(callback: (ms: number) => void) { callback(position + (playing ? Date.now() - at : 0)); },
        getCurrentSound(callback: (sound: object) => void) { callback({ duration: 180000, full_duration: 180000 }); },
      };
      const Widget = Object.assign(() => widget, { Events: Object.fromEntries(["READY", "PLAY", "PAUSE", "SEEK", "FINISH", "ERROR", "PLAY_PROGRESS"].map(e => [e, e])) });
      const soundcloud = createSoundCloudPlayer({ loadApi: async () => ({ Widget }) });
      const audio = { load() {}, play() {}, seek() {}, stop() {}, setVolume() {}, positionMs: () => null, analyser: () => null, onEvent: () => () => {}, dispose() {} };
      const session = createPlaybackSession({ now: () => Date.now(), clockOffset: () => 0, soundcloud, audio,
        fetchMedia: async () => { throw new Error("unused"); }, requestPlayback() {}, unlock: { report() {}, clear() {} }, storage: null });
      const mount = document.createElement("div"); document.body.append(mount); session.mountSoundCloud(mount);
      const started = Date.now() - 10000;
      session.setChannel("hall"); session.receive({ channelId: "hall", version: 1n, listenerDelayMs: 0, upcoming: [], nowPlaying: {
        startedAtServerMs: started, delayMs: 0, item: { itemId: "sc", source: "SOUNDCLOUD", sourceRef: "123", title: "Recover",
          durationMs: 180000, thumbnailUrl: null, addedBy: { userId: "u", name: "u" }, perform: false, hasCover: false },
      } });
      const frame = mount.querySelector("iframe");
      document.addEventListener("visibilitychange", () => session.visibilityChanged(document.visibilityState === "visible"));
      window.addEventListener("focus", () => session.recover("focus"));
      Object.assign(window, { recoverProbe: () => ({ state: session.store.getState().player, loads, sameFrame: frame === mount.querySelector("iframe"),
        position: session.debugView().positionMs(), expected: Date.now() - started }), allowPlayback: () => { allow = true; } });
    }, blocked);
    const probe = () => page.evaluate(() => (window as unknown as { recoverProbe(): { state: string; loads: number; sameFrame: boolean; position: number | null; expected: number } }).recoverProbe());
    if (blocked) {
      await page.clock.runFor(1501);
      expect((await probe()).state).toBe("blocked");
      await page.evaluate(() => (window as unknown as { allowPlayback(): void }).allowPlayback());
      await page.locator("body").click({ position: { x: 4, y: 4 } });
    } else {
      if (mode === "timeout") {
        await page.clock.runFor(15001);
        expect((await probe()).state).toBe("unplayable");
      }
      await page.evaluate(() => {
        Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
        document.dispatchEvent(new Event("visibilitychange"));
      });
      await page.clock.fastForward(60000);
      expect((await probe()).state).toBe(mode === "timeout" ? "unplayable" : "loading"); // Hidden time consumed no READY budget.
      await page.evaluate(() => {
        Object.defineProperty(document, "visibilityState", { configurable: true, value: "visible" });
        document.dispatchEvent(new Event("visibilitychange"));
      });
      await page.clock.runFor(1);
      expect((await probe()).loads).toBe(1);
    }
    await expect.poll(async () => (await probe()).state).toBe("playing");
    await page.clock.runFor(4000);
    const result = await probe();
    expect(result.sameFrame).toBe(true);
    expect(Math.abs((result.position ?? Infinity) - result.expected)).toBeLessThanOrEqual(200);
  });
}
