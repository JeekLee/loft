import { type Browser, type Page } from "@playwright/test";
import { expect, test } from "./support/diagnostics";
import { panelText } from "../shell";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { devLogin, fetchViewer, uniqueEmail } from "./dev-login";
import { avatarOf, clickMap, mapView, pageApi, peopleList, rideTo, TILE, TOLERANCE_PX, troubleOf } from "./world-page";

// Live voice (M3 V9): real browsers, the real server (it computes the symmetric hearing set and sends
// VoiceAudibleSet), and a real LiveKit (e2e-live.sh). Chromium's fake microphone plays a steady 440 Hz tone
// (playwright.live.config.ts). What a page hears is judged on the audio it actually receives, never on what it asked
// for (`subscribedIds()` reports desire, not delivery — V6 review):
//   - `window.__loftVoice.rms(id)`: RMS of the received track before the distance gain (null = no track);
//   - every RTCPeerConnection's inbound audio `bytesReceived`, sampled in the page every 100 ms and summed as growth
//     per (connection, stat id), so bytes of a receiver that went away still count (V1 spike E5r) and a counter
//     that restarts is never hidden behind its old maximum.
// The SFU enforces the speaker's allow list (ADR-0014): a far listener must get 0 bytes, not just silence. To prove
// that the allow list alone does it, every listener here behaves like a modified client: it force-subscribes to the
// speakers it is tested against (`__loftVoice.forceSubscribe`, ignoring its own session's unsubscribes), so only
// the speaker's publisher-side permission (ruling R18) can keep the bytes away. LiveKit then reports the
// publication `not_allowed` to that listener.
// hall-1f is 14 × 8 tiles; its walkable cells (maps/conformance/hall-1f.walk.json): row 3 x 1–5, row 4 x 1–7,
// row 5 x 7–12, row 6 x 2–6; spawns (4,4) and (5,4). Hearing: enter 5 tiles, leave 6 tiles (192 px).

type VoiceHook = {
  __loftVoice?: {
    status(): string;
    mic(): string;
    subscribedIds(): string[];
    allowedIds(): string[];
    version(): string;
    rms(id: string): number | null;
    forceSubscribe(id: string): void;
    publicationStatus(id: string): { subscription: string; permission: string | null } | null;
  };
  __loftAudioBytes?: () => number;
};

/** Received RMS (0..1, before the gain) of the steady tone: well above this means "hears". */
const HEARS = 0.05;
/** Below this means silence (no track, or a track carrying nothing). */
const SILENT = 0.005;
const cell = (x: number, y: number) => ({ x: x * TILE + TILE / 2, y: y * TILE + TILE / 2 });

// The few browser types the byte counter touches (the e2e tsconfig has no DOM lib).
type InboundStat = { id: string; type: string; kind?: string; bytesReceived?: number };
type PeerConnection = { connectionState: string; getStats(): Promise<{ forEach(fn: (stat: InboundStat) => void): void }> };
type PeerConnectionClass = new (...args: unknown[]) => PeerConnection;

/** Counts every inbound audio RTP byte the page receives, over all its RTCPeerConnections (installed before load). */
function installByteCounter() {
  const g = globalThis as unknown as { RTCPeerConnection: PeerConnectionClass; __loftAudioBytes?: () => number };
  const Native = g.RTCPeerConnection;
  const connections: PeerConnection[] = [];
  const last = new Map<string, number>();
  let total = 0;
  g.RTCPeerConnection = class extends Native {
    constructor(...args: unknown[]) {
      super(...args);
      connections.push(this);
    }
  };
  setInterval(() => {
    connections.forEach((pc, index) => {
      if (pc.connectionState === "closed") return;
      pc.getStats()
        .then((report) => {
          report.forEach((stat) => {
            if (stat.type !== "inbound-rtp" || stat.kind !== "audio") return;
            const key = `${index}:${stat.id}`;
            const bytes = stat.bytesReceived ?? 0;
            const before = last.get(key) ?? 0;
            // Growth since the last read; a smaller value is a restarted counter, all of it new.
            total += bytes >= before ? bytes - before : bytes;
            last.set(key, bytes);
          });
        })
        .catch(() => {});
    });
  }, 100);
  g.__loftAudioBytes = () => total;
}

async function joinWithVoice(browser: Browser, baseURL: string | undefined, name: string) {
  const context = await browser.newContext({ baseURL, permissions: ["microphone"] });
  await context.addInitScript(installByteCounter);
  const page = await context.newPage();
  await devLogin(page, uniqueEmail("voice"));
  await pageApi(page, "PUT", "/api/me/nickname", { name });
  await pageApi(page, "PUT", "/api/me/avatar", avatarManifest.default);
  const id = (await fetchViewer(page)).id;
  await page.goto("/");
  await expect(page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open", { timeout: 15_000 });
  await expect.poll(() => voice(page, "status"), { timeout: 15_000 }).toBe("connected");
  await expect.poll(async () => (await avatarOf(page, id)) !== null, { timeout: 15_000 }).toBe(true);
  return { page, id };
}

type HookMethod = "status" | "mic" | "subscribedIds" | "allowedIds" | "version";
/** Calls one reader of `window.__loftVoice` (null while the hook is not installed). */
const voice = <M extends HookMethod>(page: Page, method: M) =>
  page.evaluate(
    (m) => (globalThis as unknown as VoiceHook).__loftVoice?.[m]() ?? null,
    method,
  ) as Promise<ReturnType<NonNullable<VoiceHook["__loftVoice"]>[M]> | null>;

const rmsOf = async (listener: Page, speakerId: string) =>
  (await listener.evaluate((id) => (globalThis as unknown as VoiceHook).__loftVoice?.rms(id) ?? 0, speakerId)) ?? 0;
const allowedOf = async (page: Page) => (await voice(page, "allowedIds")) ?? [];
const audioBytes = (page: Page) => page.evaluate(() => (globalThis as unknown as VoiceHook).__loftAudioBytes?.() ?? 0);

const hears = (listener: Page, speakerId: string, message: string) =>
  expect.poll(() => rmsOf(listener, speakerId), { message, timeout: 15_000 }).toBeGreaterThan(HEARS);
const silent = (listener: Page, speakerId: string, message: string) =>
  expect.poll(() => rmsOf(listener, speakerId), { message, timeout: 15_000 }).toBeLessThan(SILENT);

/** The page's inbound audio bytes stop growing: the same total on reads ≥ 1.5 s apart (polled, no fixed sleep). */
async function bytesStopped(page: Page, message: string) {
  let since = { bytes: -1, at: 0 };
  await expect
    .poll(
      async () => {
        const bytes = await audioBytes(page);
        if (bytes !== since.bytes) since = { bytes, at: Date.now() };
        return Date.now() - since.at;
      },
      { message, timeout: 20_000, intervals: [250] },
    )
    .toBeGreaterThanOrEqual(1500);
}

/** Walks `who` to a map cell (a click) and waits until its own avatar stands there. */
async function walkTo(page: Page, id: string, target: { x: number; y: number }) {
  // Keep long-distance clicks off the overlay: clamping to its edge can hit a wall and stop camera progress.
  // Restore the people panel afterward so the block/menu assertions still use the visible UI.
  const collapse = page.getByRole("button", { name: panelText("close"), exact: true });
  const wasOpen = await collapse.isVisible();
  if (wasOpen) await collapse.click();
  try {
    // Another user can stand on the destination during disconnect grace. With friends on,
    // clicking their sprite correctly opens their profile; click the ground below their feet.
    // Three map pixels stays within this helper's existing four-pixel arrival tolerance.
    await clickMap(page, target.x, target.y + 3);
    await expect
      .poll(
        async () => {
          const self = await avatarOf(page, id);
          return self !== null && Math.abs(self.x - target.x) <= TOLERANCE_PX && Math.abs(self.y - target.y) <= TOLERANCE_PX;
        },
        { timeout: 15_000 },
      )
      .toBe(true);
  } finally {
    if (wasOpen) await page.getByRole("button", { name: panelText("open"), exact: true }).click();
  }
}

/** `listener` behaves like a modified client towards `speakerId`: subscribes and never lets go. */
const forceSubscribe = (listener: Page, speakerId: string) =>
  listener.evaluate((id) => (globalThis as unknown as VoiceHook).__loftVoice?.forceSubscribe(id), speakerId);
const publicationStatus = (listener: Page, speakerId: string) =>
  listener.evaluate((id) => (globalThis as unknown as VoiceHook).__loftVoice?.publicationStatus(id) ?? null, speakerId);
/** The SFU refuses `listener` the speaker's track: the publisher-side permission, not the listener, decides. */
const notAllowed = (listener: Page, speakerId: string, message: string) =>
  expect.poll(async () => (await publicationStatus(listener, speakerId))?.permission ?? null, { message, timeout: 15_000 }).toBe("not_allowed");

const micButton = (page: Page) => page.getByRole("button", { name: ko.voice.mic.label, exact: true });

async function setMic(page: Page, on: boolean) {
  await micButton(page).click();
  await expect.poll(() => voice(page, "mic")).toBe(on ? "on" : "off");
}

test("voice follows distance, blocks, floors and the mic; a far listener never receives a byte", async ({ browser, baseURL }) => {
  test.setTimeout(240_000);
  const run = Math.random().toString(36).slice(2, 6);
  const a = await joinWithVoice(browser, baseURL, `에이${run}`);
  const b = await joinWithVoice(browser, baseURL, `비${run}`);

  // Both stand in the west part of the hall, two tiles apart: they hear each other (the server's set reached both,
  // and each allows the other on the SFU).
  await walkTo(a.page, a.id, cell(3, 4));
  await walkTo(b.page, b.id, cell(5, 4));
  await expect.poll(() => allowedOf(a.page), { message: "A allows B" }).toContain(b.id);
  await expect.poll(() => allowedOf(b.page), { message: "B allows A" }).toContain(a.id);
  // From here on both are hostile listeners towards each other: their own sessions can no longer unsubscribe, so
  // every "no bytes" below is the speaker's allow list at work.
  await forceSubscribe(a.page, b.id);
  await forceSubscribe(b.page, a.id);

  // A turns the mic on: B receives A's tone.
  await setMic(a.page, true);
  await hears(b.page, a.id, "B hears A nearby");

  // B walks east, more than 6 tiles away: A's allow list drops B, B's received RMS for A falls to ~0 and B's inbound
  // audio stops (the SFU stops sending, not just a zero gain).
  await walkTo(b.page, b.id, cell(12, 5));
  expect(Math.hypot(12 - 3, 5 - 4)).toBeGreaterThan(6);
  await expect.poll(() => allowedOf(a.page), { message: "A's allow list excludes far B" }).not.toContain(b.id);
  await notAllowed(b.page, a.id, "LiveKit refuses far B A's track");
  await silent(b.page, a.id, "B no longer hears far A");
  await bytesStopped(b.page, "no audio bytes reach far B");

  // B comes back: hears A again.
  await walkTo(b.page, b.id, cell(5, 4));
  await expect.poll(() => allowedOf(a.page)).toContain(b.id);
  await hears(b.page, a.id, "B hears A again after coming back");

  // Privacy (R18): A and B move to the east end; C arrives at a spawn (4,4)/(5,4), more than 6 tiles from A, and
  // stays there while A talks and B keeps hearing A. C is hostile: it force-subscribes to A's track. LiveKit marks it
  // not_allowed and C receives no audio byte at all — the barrier is B's own received bytes growing by a few
  // seconds of audio meanwhile.
  await walkTo(a.page, a.id, cell(12, 5));
  await walkTo(b.page, b.id, cell(11, 5));
  await hears(b.page, a.id, "B hears A at the east end");
  const c = await joinWithVoice(browser, baseURL, `씨${run}`);
  const cAt = await avatarOf(c.page, c.id);
  expect(Math.hypot((cAt?.x ?? 0) - cell(12, 5).x, (cAt?.y ?? 0) - cell(12, 5).y) / TILE, "C stands > 6 tiles from A").toBeGreaterThan(6);
  await expect.poll(() => voice(c.page, "version"), { message: "C applied its first set" }).not.toBe("0");
  await expect.poll(async () => (await publicationStatus(c.page, a.id)) !== null, { message: "C sees A's track" }).toBe(true);
  await forceSubscribe(c.page, a.id);
  // LiveKit's own view (the session's store is bypassed): C wants the track ("desired") but never gets it.
  await expect.poll(async () => (await publicationStatus(c.page, a.id))?.subscription, { message: "C wants A's track" }).toBe("desired");
  await notAllowed(c.page, a.id, "LiveKit refuses hostile C A's track");
  const bBefore = await audioBytes(b.page);
  await expect.poll(() => audioBytes(b.page), { message: "B keeps receiving A", timeout: 15_000 }).toBeGreaterThan(bBefore + 20_000);
  expect(await audioBytes(c.page), "far C received no audio byte").toBe(0);
  expect(await rmsOf(c.page, a.id)).toBe(0);
  expect(await allowedOf(a.page), "A never allowed C").not.toContain(c.id);
  expect((await publicationStatus(c.page, a.id))?.subscription, "C never got A's track").not.toBe("subscribed");
  await c.page.context().close();

  // Block (mutual, R8): B turns the mic on too, they hear each other; A blocks B from the people tab. Neither hears
  // the other, and both allow lists drop the other.
  await setMic(b.page, true);
  await hears(a.page, b.id, "A hears B before the block");
  await hears(b.page, a.id, "B hears A before the block");
  const bName = `비${run}`;
  await peopleList(a.page).getByRole("button", { name: ko.world.people.menu.open.replace("{{name}}", bName) }).click();
  await a.page.getByRole("menuitem", { name: ko.world.people.menu.block }).click();
  await expect(peopleList(a.page).getByText(ko.world.people.blocked)).toBeVisible();
  await expect.poll(() => allowedOf(a.page), { message: "A's allow list drops blocked B" }).not.toContain(b.id);
  await expect.poll(() => allowedOf(b.page), { message: "B's allow list drops A who blocked B" }).not.toContain(a.id);
  await notAllowed(a.page, b.id, "LiveKit refuses A blocked B's track");
  await notAllowed(b.page, a.id, "LiveKit refuses B the track of A who blocked B");
  await silent(a.page, b.id, "A does not hear blocked B");
  await silent(b.page, a.id, "B does not hear A who blocked B");
  await bytesStopped(a.page, "no audio bytes reach A after the block");
  await bytesStopped(b.page, "no audio bytes reach B after the block");

  // Unblock (API) and they hear each other again.
  await pageApi(a.page, "DELETE", `/api/me/blocks/${b.id}`);
  await hears(a.page, b.id, "A hears B after the unblock");
  await hears(b.page, a.id, "B hears A after the unblock");

  // Mic off: B still has A in its set (still close) but receives silence.
  await setMic(a.page, false);
  await silent(b.page, a.id, "A's mic off: B hears silence");
  expect(await allowedOf(a.page)).toContain(b.id);

  // A floor apart: B takes the elevator to floor 2 — A and B drop each other and no audio reaches A from B.
  await setMic(a.page, true);
  await hears(b.page, a.id, "B hears A before the elevator");
  await rideTo(b.page, 2);
  await expect.poll(() => allowedOf(a.page), { message: "A's allow list drops B upstairs" }).not.toContain(b.id);
  await expect.poll(() => allowedOf(b.page), { message: "B allows nobody upstairs" }).toEqual([]);
  await notAllowed(b.page, a.id, "LiveKit refuses B upstairs A's track");
  await notAllowed(a.page, b.id, "LiveKit refuses A the track of B upstairs");
  await silent(b.page, a.id, "B upstairs does not hear A");
  await silent(a.page, b.id, "A does not hear B upstairs");
  await bytesStopped(a.page, "no audio bytes reach A from B upstairs");
  await bytesStopped(b.page, "no audio bytes reach B upstairs");
  expect((await mapView(b.page))?.avatars.some((v) => v.userId === a.id)).toBe(false);

  expect(await troubleOf(a.page)).toEqual([]);
  expect(await troubleOf(b.page)).toEqual([]);
  await a.page.context().close();
  await b.page.context().close();
});
