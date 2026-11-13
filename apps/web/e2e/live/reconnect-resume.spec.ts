import { expect, test } from "./support/diagnostics";
import { ApiSession, revokeAllNamed } from "./live-client";
import { clearPublic, closeOpened, DRIFT_MS, enterPublic, gap, listener, playing, PREFIX, PUBLIC, queueUpload, runId, sample, uploadFrom } from "./playback-page";
import { recordWire } from "./world-page";

test.afterEach(closeOpened);
test.afterAll(async () => {
  const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC); await revokeAllNamed(admin, PREFIX);
});

test("hidden socket drop rejoins a studio and recovers interrupted mp3 on return", async ({ browser, baseURL }) => {
  test.setTimeout(120000);
  const admin = await ApiSession.admin(); await clearPublic(admin, PUBLIC);
  const run = runId();
  const { page: a } = await listener(browser, baseURL, `계속${run}`, "resume-a");
  const { page: b } = await listener(browser, baseURL, `복구${run}`, "resume-b");
  await b.addInitScript(() => {
    const Native = WebSocket;
    globalThis.WebSocket = class extends Native {
      constructor(url: string | URL, protocols?: string | string[]) {
        super(url, protocols);
        if (String(url).endsWith("/ws")) Object.assign(window, { __resumeSocket: this });
      }
    };
  });
  await b.reload();
  const song = await uploadFrom(a, `재접속 곡 ${run}`, 120);
  await enterPublic(a); await enterPublic(b);
  const item = await queueUpload(a, PUBLIC, song.id);
  await playing(a, item.id); await playing(b, item.id);
  const frames = recordWire(b);
  await b.evaluate(() => {
    Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
    document.dispatchEvent(new Event("visibilitychange"));
    (window as unknown as { __resumeSocket: WebSocket }).__resumeSocket.close(4001, "test interruption");
    // Simulate lost OS audio focus as well; the native pause event must be recoverable.
    for (const el of (window as unknown as { __e2eMedia: Set<HTMLMediaElement> }).__e2eMedia) if (!el.paused && !el.loop) el.pause();
  });
  await expect.poll(() => frames.some(f => f.body.case === "studioEntered"), { timeout: 20000 }).toBe(true);
  await b.evaluate(() => {
    Object.defineProperty(document, "visibilityState", { configurable: true, value: "visible" });
    document.dispatchEvent(new Event("visibilitychange")); window.dispatchEvent(new Event("pageshow")); window.dispatchEvent(new Event("focus"));
  });
  await playing(b, item.id);
  expect((await sample(b)).channel).toBe(`studio:${PUBLIC}`);
  const difference = await gap(a, b);
  console.log(`reconnect timeline gap: ${difference.toFixed(3)} ms`);
  expect(difference).toBeLessThanOrEqual(DRIFT_MS);
});
