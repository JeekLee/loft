import { Facing } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import {
  fakeWorld, freezeClock, gotoFixture, gotoWorld, mapView, ownAvatar, reloadWorld, waitForAudioReady,
  pauseFixedClock, waitForCameraSettled, waitForHud, waitForMap, waitForOwnAvatar, waitForPrompt, walkTo,
} from "./support";

// Self-test of the shared e2e helpers (M21 H): every exported helper runs here once, on the real app.

/** A hall world whose server position follows the client's Moves, so a reload restores where the avatar walked. */
async function hall(page: Page, at: { x: number; y: number }) {
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "me@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default } }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  let position = at;
  const world = await fakeWorld(page, {
    snapshot: () => ({ seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" }, presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, ...position, facing: Facing.DOWN }] }),
    onClient: ({ body }) => { if (body.case === "move") position = { x: body.value.x, y: body.value.y }; },
  });
  return { world, position: () => position };
}

test("world readiness, walking to the board prompt and reload restore the walked position", async ({ page }) => {
  await page.setViewportSize({ width: 1366, height: 900 });
  const { world, position } = await hall(page, { x: 176, y: 192 });
  const view = await gotoWorld(page, { mapId: "hall-1f" });
  expect(view.camera).not.toBeNull();
  await waitForHud(page);
  await waitForOwnAvatar(page, { at: { x: 176, y: 192 } });
  await waitForCameraSettled(page);
  const at = await walkTo(page, { x: 176, y: 112 });
  expect(Math.abs(at.x - 176) + Math.abs(at.y - 112)).toBeLessThanOrEqual(32);
  await waitForPrompt(page, ko.world.map.boardPrompt);
  await expect.poll(() => position()).toEqual(at);
  await reloadWorld(page, { mapId: "hall-1f" });
  await waitForMap(page, "hall-1f");
  await waitForOwnAvatar(page, { at });
  expect(world.cases().filter(c => c === "joinWorld")).toHaveLength(2);
});

test("walkTo walks offscreen waypoint legs on a phone camera", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await hall(page, { x: 64, y: 192 });
  await gotoWorld(page, { mapId: "hall-1f" });
  // Precondition: the destination starts outside the followed camera, so clickVisibleMap walks waypoints.
  const offscreen = await page.evaluate(() => {
    const hooks = (globalThis as unknown as { __LOFT_E2E__: { mapToClient(x: number, y: number): { x: number } | null } }).__LOFT_E2E__;
    return (hooks.mapToClient(400, 192)?.x ?? 0) > innerWidth;
  });
  expect(offscreen).toBe(true);
  const at = await walkTo(page, { x: 400, y: 192 });
  expect(Math.abs(at.x - 400) + Math.abs(at.y - 192)).toBeLessThanOrEqual(32);
  expect((await ownAvatar(page))?.x).toBe(at.x);
  expect((await mapView(page))?.mapId).toBe("hall-1f");
});

test("freezeClock installs before navigation, pauses a running page and moves time explicitly", async ({ page }) => {
  const clock = await freezeClock(page);
  await gotoFixture(page, "/e2e/fixtures/library.html");
  await expect(freezeClock(page)).rejects.toThrow(/before navigation/);
  const pausedAt = await clock.pause();
  const t1 = await page.evaluate(() => Date.now());
  expect(t1).toBe(pausedAt);
  await page.locator("html").evaluate(el => el.dataset.loftFixtureReady); // another round trip of real time
  expect(await page.evaluate(() => Date.now())).toBe(t1);
  await clock.runFor(1_000);
  expect(await page.evaluate(() => Date.now())).toBe(t1 + 1_000);
});

test("freezeClock pauses at a whole millisecond when the round trip is slow", async ({ page }) => {
  // A 70 ms (> 250 ms / 4) round trip makes the lead 4× a fractional measurement, as on a loaded host.
  const slow = new Proxy(page, {
    get(target, key) {
      if (key === "evaluate") return async (...args: Parameters<Page["evaluate"]>) => { await new Promise(r => setTimeout(r, 70)); return target.evaluate(...args); };
      const value = Reflect.get(target, key) as unknown;
      return typeof value === "function" ? (value as (...a: unknown[]) => unknown).bind(target) : value;
    },
  });
  const clock = await freezeClock(slow);
  await gotoFixture(page, "/e2e/fixtures/library.html");
  const pausedAt = await clock.pause();
  expect(Number.isInteger(pausedAt)).toBe(true);
  expect(await page.evaluate(() => Date.now())).toBe(pausedAt);
});

/** `page` whose first `late` `clock.pauseAt` calls land after their target (a heavy frame delaying the call). */
function latePauseAt(page: Page, late: number) {
  let calls = 0;
  // A failed `pauseAt` has already paused time (Playwright pauses, then fast-forwards); resume so it runs past again.
  const passed = async (time: number) => {
    await page.clock.resume();
    while (await page.evaluate(() => Date.now()) <= time) await new Promise(r => setTimeout(r, 50));
  };
  const clock = new Proxy(page.clock, {
    get(target, key) {
      if (key === "pauseAt") return async (time: number) => {
        if (calls++ < late) await passed(time); // the page's own time, which can lag the host clock
        return target.pauseAt(time);
      };
      const value = Reflect.get(target, key) as unknown;
      return typeof value === "function" ? (value as (...a: unknown[]) => unknown).bind(target) : value;
    },
  });
  return new Proxy(page, {
    get(target, key) {
      if (key === "clock") return clock;
      const value = Reflect.get(target, key) as unknown;
      return typeof value === "function" ? (value as (...a: unknown[]) => unknown).bind(target) : value;
    },
  });
}

test("freezeClock retargets a pause that landed in the past and annotates it", async ({ page }) => {
  const clock = await freezeClock(latePauseAt(page, 1));
  await gotoFixture(page, "/e2e/fixtures/library.html");
  const pausedAt = await clock.pause();
  expect(await page.evaluate(() => Date.now())).toBe(pausedAt);
  expect(test.info().annotations.filter(a => a.type === "clock-pause-retarget")).toHaveLength(1);
});

test("freezeClock gives up after four targets in the past", async ({ page }) => {
  const clock = await freezeClock(latePauseAt(page, 4));
  await gotoFixture(page, "/e2e/fixtures/library.html");
  await expect(clock.pause()).rejects.toThrow(/time passed every target: lead \d+ ms \(rtt \d+ ms\)(, lead \d+ ms \(rtt \d+ ms\)){3}$/);
});

/** `page` whose `clock.pauseAt` fails with an error other than "past" (e.g. the old fractional-target RangeError). */
function failingPauseAt(page: Page, calls: { count: number }) {
  const clock = new Proxy(page.clock, {
    get(target, key) {
      if (key === "pauseAt") return async () => { calls.count++; throw new RangeError("boom: not a past target"); };
      const value = Reflect.get(target, key) as unknown;
      return typeof value === "function" ? (value as (...a: unknown[]) => unknown).bind(target) : value;
    },
  });
  return new Proxy(page, {
    get(target, key) {
      if (key === "clock") return clock;
      const value = Reflect.get(target, key) as unknown;
      return typeof value === "function" ? (value as (...a: unknown[]) => unknown).bind(target) : value;
    },
  });
}

test("freezeClock rethrows any other pauseAt error at once, without retargeting", async ({ page }) => {
  const calls = { count: 0 };
  const clock = await freezeClock(failingPauseAt(page, calls));
  await gotoFixture(page, "/e2e/fixtures/library.html");
  await expect(clock.pause()).rejects.toThrow("boom: not a past target");
  expect(calls.count).toBe(1);
  expect(test.info().annotations.filter(a => a.type === "clock-pause-retarget")).toHaveLength(0);
});

test("pauseFixedClock hands a fixed clock over to paused time at the same instant", async ({ page }) => {
  const at = Date.UTC(2026, 10, 14, 12);
  await page.clock.setFixedTime(new Date(at));
  await gotoFixture(page, "/e2e/fixtures/library.html");
  await pauseFixedClock(page, at);
  expect(await page.evaluate(() => Date.now())).toBe(at);
  await page.clock.runFor(1_500);
  expect(await page.evaluate(() => Date.now())).toBe(at + 1_500);
});

test("waitForAudioReady waits for playable media", async ({ page }) => {
  // 0.25 s of 8 kHz 8-bit mono silence as a WAV data URI.
  const samples = 2_000, wav = Buffer.alloc(44 + samples, 0x80);
  wav.write("RIFF", 0); wav.writeUInt32LE(36 + samples, 4); wav.write("WAVEfmt ", 8); wav.writeUInt32LE(16, 16);
  wav.writeUInt16LE(1, 20); wav.writeUInt16LE(1, 22); wav.writeUInt32LE(8_000, 24); wav.writeUInt32LE(8_000, 28);
  wav.writeUInt16LE(1, 32); wav.writeUInt16LE(8, 34); wav.write("data", 36); wav.writeUInt32LE(samples, 40);
  await page.setContent(`<audio preload="auto" src="data:audio/wav;base64,${wav.toString("base64")}"></audio>`);
  await waitForAudioReady(page.locator("audio"));
});
