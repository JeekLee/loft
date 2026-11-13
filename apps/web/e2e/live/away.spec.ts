import { expect, test } from "./support/diagnostics";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { newPage, onboardThroughScreens, peopleList, recordWire } from "./world-page";

test("hidden person stays away in the people list and returns without leaving", async ({ browser, baseURL }) => {
  test.setTimeout(90_000);
  const run = Math.random().toString(36).slice(2, 7);
  const a = await newPage(browser, baseURL);
  const b = await newPage(browser, baseURL);
  const frames = recordWire(a);
  try {
    await onboardThroughScreens(a, `관찰${run}`);
    const bName = `복귀${run}`;
    await onboardThroughScreens(b, bName);
    const row = peopleList(a).getByRole("listitem").filter({ hasText: bName });
    await expect(row).toBeVisible();
    const joined = frames.find(f => f.body.case === "presenceJoined" && f.body.value.presence?.displayName === bName);
    expect(joined?.body.case).toBe("presenceJoined");
    const bId = joined?.body.case === "presenceJoined" ? joined.body.value.presence?.userId : undefined;
    expect(bId).toBeTruthy();
    const start = frames.length;
    // Chromium headless does not background pages on focus changes: deliver the browser visibility event.
    const visibility = async (state: "hidden" | "visible") => b.evaluate((value) => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value });
      document.dispatchEvent(new Event("visibilitychange"));
    }, state);
    await visibility("hidden");
    await expect(row.getByText(ko.world.people.away, { exact: true })).toBeVisible();
    await visibility("visible");
    await expect(row.getByText(ko.world.people.away, { exact: true })).toHaveCount(0);
    await expect(row.getByText(bName, { exact: true })).toBeVisible();
    // The returned PresenceUpdated is a FIFO actor/outbound barrier: any earlier Left/Joined
    // for this observer would already be recorded, even if React hid a transient removal.
    await expect.poll(() => frames.slice(start).filter(f => f.body.case === "presenceUpdated" && f.body.value.userId === bId).map(f => f.body.case === "presenceUpdated" && f.body.value.away)).toEqual([true, false]);
    expect(frames.slice(start).filter(f =>
      (f.body.case === "presenceLeft" && f.body.value.userId === bId) ||
      (f.body.case === "presenceJoined" && f.body.value.presence?.userId === bId),
    )).toEqual([]);
  } finally {
    await a.context().close();
    await b.context().close();
  }
});

test("hidden reconnect then focus return clears both self and observer away", async ({ browser, baseURL }) => {
  test.setTimeout(90_000);
  const run = Math.random().toString(36).slice(2, 7);
  const a = await newPage(browser, baseURL);
  const b = await newPage(browser, baseURL);
  await b.addInitScript(() => {
    const NativeSocket = WebSocket;
    globalThis.WebSocket = class extends NativeSocket {
      constructor(url: string | URL, protocols?: string | string[]) {
        super(url, protocols);
        if (String(url).endsWith("/ws")) Object.assign(window, { __awaySocket: this });
      }
    };
  });
  try {
    await onboardThroughScreens(a, `관찰${run}`);
    const name = `복귀${run}`;
    await onboardThroughScreens(b, name);
    const row = peopleList(a).getByRole("listitem").filter({ hasText: name });
    const self = peopleList(b).getByRole("listitem").filter({ hasText: name });
    await b.evaluate(() => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: "hidden" });
      document.dispatchEvent(new Event("visibilitychange"));
    });
    await expect(row.getByText(ko.world.people.away, { exact: true })).toBeVisible();
    const reconnectFrames = recordWire(b);
    const reconnect = b.waitForEvent("websocket");
    await b.evaluate(() => (window as unknown as { __awaySocket: WebSocket }).__awaySocket.close(4001, "test drop"));
    await reconnect;
    await expect.poll(() => reconnectFrames.some(frame => frame.body.case === "snapshot")).toBe(true);
    await expect(self.getByText(ko.world.people.away, { exact: true })).toBeVisible();
    await expect(row.getByText(ko.world.people.away, { exact: true })).toBeVisible();
    await b.evaluate(() => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: "visible" });
      window.dispatchEvent(new Event("focus"));
    });
    await expect(self.getByText(ko.world.people.away, { exact: true })).toHaveCount(0);
    await expect(row.getByText(ko.world.people.away, { exact: true })).toHaveCount(0);
  } finally {
    await a.context().close();
    await b.context().close();
  }
});
