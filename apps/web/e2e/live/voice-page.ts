import { type Browser, type BrowserContext, type Page } from "@playwright/test";
import { expect } from "./support/diagnostics";
import { panelText } from "../shell";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { devLogin, fetchViewer, uniqueEmail } from "./dev-login";
import { avatarOf, clickMap, pageApi, TILE, TOLERANCE_PX } from "./world-page";

// Shared helpers of the live voice scenarios (voice.spec.ts, voice-world-drop.spec.ts). What a page hears is judged
// on the audio it actually receives, never on what it asked for (`subscribedIds()` reports desire, not delivery —
// V6 review):
//   - `window.__loftVoice.rms(id)`: RMS of the received track before the distance gain (null = no track);
//   - every RTCPeerConnection's inbound audio `bytesReceived`, sampled in the page every 100 ms and summed as growth
//     per (connection, stat id), so bytes of a receiver that went away still count (V1 spike E5r) and a counter
//     that restarts is never hidden behind its old maximum. The same sampler sums outbound audio `bytesSent` and
//     keeps each connection's `connectionState` and the time inbound audio last grew (what a speaker still sends to LiveKit while nobody may hear it).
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
  __loftAudioReceivedAt?: () => number;
  __loftAudioBytesSent?: () => number;
  __loftPeerStates?: () => string[];
};

/** Received RMS (0..1, before the gain) of the steady tone: well above this means "hears". */
export const HEARS = 0.05;
/** Below this means silence (no track, or a track carrying nothing). */
export const SILENT = 0.005;
export const cell = (x: number, y: number) => ({ x: x * TILE + TILE / 2, y: y * TILE + TILE / 2 });

// The few browser types the byte counter touches (the e2e tsconfig has no DOM lib).
type RtpStat = { id: string; type: string; kind?: string; bytesReceived?: number; bytesSent?: number };
type PeerConnection = { connectionState: string; getStats(): Promise<{ forEach(fn: (stat: RtpStat) => void): void }> };
type PeerConnectionClass = new (...args: unknown[]) => PeerConnection;

/** Counts every inbound (and outbound) audio RTP byte of the page, over all its RTCPeerConnections (before load). */
function installByteCounter() {
  const g = globalThis as unknown as {
    RTCPeerConnection: PeerConnectionClass;
    __loftAudioBytes?: () => number;
    __loftAudioReceivedAt?: () => number;
    __loftAudioBytesSent?: () => number;
    __loftPeerStates?: () => string[];
  };
  const Native = g.RTCPeerConnection;
  const connections: PeerConnection[] = [];
  const last = new Map<string, number>();
  let received = 0;
  let receivedAt = 0;
  let sent = 0;
  g.RTCPeerConnection = class extends Native {
    constructor(...args: unknown[]) {
      super(...args);
      connections.push(this);
    }
  };
  // Growth since the last read; a smaller value is a restarted counter, all of it new.
  const growth = (key: string, bytes: number) => {
    const before = last.get(key) ?? 0;
    last.set(key, bytes);
    return bytes >= before ? bytes - before : bytes;
  };
  setInterval(() => {
    connections.forEach((pc, index) => {
      if (pc.connectionState === "closed") return;
      pc.getStats()
        .then((report) => {
          report.forEach((stat) => {
            if (stat.kind !== "audio") return;
            if (stat.type === "inbound-rtp") {
              const grew = growth(`${index}:in:${stat.id}`, stat.bytesReceived ?? 0);
              received += grew;
              if (grew > 0) receivedAt = Date.now();
            }
            if (stat.type === "outbound-rtp") sent += growth(`${index}:out:${stat.id}`, stat.bytesSent ?? 0);
          });
        })
        .catch(() => {});
    });
  }, 100);
  g.__loftAudioBytes = () => received;
  g.__loftAudioReceivedAt = () => receivedAt;
  g.__loftAudioBytesSent = () => sent;
  g.__loftPeerStates = () => connections.map((pc) => pc.connectionState);
}

export type VoiceUser = { page: Page; id: string };

/**
 * A new browser context with the fake-tone mic, logged in, named, in the world with voice connected. `prepare` runs
 * on the context before the page loads (e.g. a `/ws` route).
 */
export async function joinWithVoice(
  browser: Browser,
  baseURL: string | undefined,
  name: string,
  prepare?: (context: BrowserContext) => Promise<void>,
): Promise<VoiceUser> {
  const context = await browser.newContext({ baseURL, permissions: ["microphone"] });
  await context.addInitScript(installByteCounter);
  if (prepare) await prepare(context);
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
export const voice = <M extends HookMethod>(page: Page, method: M) =>
  page.evaluate(
    (m) => (globalThis as unknown as VoiceHook).__loftVoice?.[m]() ?? null,
    method,
  ) as Promise<ReturnType<NonNullable<VoiceHook["__loftVoice"]>[M]> | null>;

export const rmsOf = async (listener: Page, speakerId: string) =>
  (await listener.evaluate((id) => (globalThis as unknown as VoiceHook).__loftVoice?.rms(id) ?? 0, speakerId)) ?? 0;
export const allowedOf = async (page: Page) => (await voice(page, "allowedIds")) ?? [];
export const audioBytes = (page: Page) => page.evaluate(() => (globalThis as unknown as VoiceHook).__loftAudioBytes?.() ?? 0);
/** Wall-clock time (`Date.now()`, the same host clock as Node) of the last sample in which inbound audio grew. */
export const audioReceivedAt = (page: Page) =>
  page.evaluate(() => (globalThis as unknown as VoiceHook).__loftAudioReceivedAt?.() ?? 0);
export const audioBytesSent = (page: Page) =>
  page.evaluate(() => (globalThis as unknown as VoiceHook).__loftAudioBytesSent?.() ?? 0);
export const peerStates = (page: Page) => page.evaluate(() => (globalThis as unknown as VoiceHook).__loftPeerStates?.() ?? []);

export const hears = (listener: Page, speakerId: string, message: string) =>
  expect.poll(() => rmsOf(listener, speakerId), { message, timeout: 15_000 }).toBeGreaterThan(HEARS);
export const silent = (listener: Page, speakerId: string, message: string) =>
  expect.poll(() => rmsOf(listener, speakerId), { message, timeout: 15_000 }).toBeLessThan(SILENT);

/**
 * The page's inbound audio bytes stop growing: the same total on reads ≥ 1.5 s apart (polled, no fixed sleep).
 * Resolves to the wall-clock time (Node `Date.now()`) at which the total last changed.
 */
export async function bytesStopped(page: Page, message: string, timeout = 20_000): Promise<number> {
  let since = { bytes: -1, at: 0 };
  await expect
    .poll(
      async () => {
        const bytes = await audioBytes(page);
        if (bytes !== since.bytes) since = { bytes, at: Date.now() };
        return Date.now() - since.at;
      },
      { message, timeout, intervals: [250] },
    )
    .toBeGreaterThanOrEqual(1500);
  return since.at;
}

/** The page's inbound audio bytes grow by more than `by` (a few seconds of the tone are ~4 kB/s). */
export async function bytesGrow(page: Page, by: number, message: string) {
  const before = await audioBytes(page);
  await expect.poll(() => audioBytes(page), { message, timeout: 15_000 }).toBeGreaterThan(before + by);
}

/** Walks `who` to a map cell (a click) and waits until its own avatar stands there. */
export async function walkTo(page: Page, id: string, target: { x: number; y: number }) {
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
export const forceSubscribe = (listener: Page, speakerId: string) =>
  listener.evaluate((id) => (globalThis as unknown as VoiceHook).__loftVoice?.forceSubscribe(id), speakerId);
export const publicationStatus = (listener: Page, speakerId: string) =>
  listener.evaluate((id) => (globalThis as unknown as VoiceHook).__loftVoice?.publicationStatus(id) ?? null, speakerId);
/** The SFU refuses `listener` the speaker's track: the publisher-side permission, not the listener, decides. */
export const notAllowed = (listener: Page, speakerId: string, message: string) =>
  expect.poll(async () => (await publicationStatus(listener, speakerId))?.permission ?? null, { message, timeout: 15_000 }).toBe("not_allowed");

export const micButton = (page: Page) => page.getByRole("button", { name: ko.voice.mic.label, exact: true });

export async function setMic(page: Page, on: boolean) {
  await micButton(page).click();
  await expect.poll(() => voice(page, "mic")).toBe(on ? "on" : "off");
}
