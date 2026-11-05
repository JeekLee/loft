import { expect, test } from "@playwright/test";

import { ApiSession, BotSocket } from "./live-client";
import { clickDoor, mapView, newPage, onboardThroughScreens, recordWire } from "./world-page";

// R34: a real pagehide frees the eighth studio seat before the 20 s unexpected-drop grace.
test("navigation leaves immediately and frees a full studio", async ({ browser, baseURL }) => {
  test.setTimeout(120_000);
  const run = Math.random().toString(36).slice(2, 7);
  const a = await newPage(browser, baseURL);
  const b = await newPage(browser, baseURL);
  const bots: BotSocket[] = [];
  const frames = recordWire(a);
  const inside = new Set<BotSocket>();
  try {
    await onboardThroughScreens(a, `관찰${run}`);
    const bId = await onboardThroughScreens(b, `퇴장${run}`);
    await clickDoor(a, { target: "public-studio:1" });
    await expect.poll(async () => (await mapView(a))?.mapId).toBe("studio");
    await clickDoor(b, { target: "public-studio:1" });
    await expect.poll(async () => (await mapView(a))?.avatars.some(p => p.userId === bId)).toBe(true);
    for (let i = 0; i < 7; i++) {
      const bot = await BotSocket.join(await ApiSession.onboarded(`자리${run}${i}`));
      bots.push(bot);
      await bot.walkTo(112, 144);
      const reply = await bot.enter("public-1");
      if (i < 6) {
        expect(reply.body.case).toBe("studioEntered");
        inside.add(bot);
      }
      else expect(reply.body.case === "error" && reply.body.value.code).toBe("STU-001");
    }
    const start = frames.length;
    // A top-level navigation fires Chromium's real pagehide with persisted=false.
    await b.goto("about:blank");
    await expect.poll(() => frames.slice(start).some(f =>
      f.body.case === "presenceLeft" && f.body.value.userId === bId), { timeout: 5_000 }).toBe(true);
    expect(frames.slice(start).filter(f => f.body.case === "presenceUpdated" && f.body.value.userId === bId && f.body.value.away)).toEqual([]);
    await expect.poll(async () => (await mapView(a))?.avatars.some(p => p.userId === bId)).toBe(false);
    const ninth = bots[6]!;
    expect((await ninth.enter("public-1")).body.case).toBe("studioEntered");
    inside.add(ninth);
  } finally {
    for (const bot of bots) {
      if (!bot.closed && inside.has(bot)) await bot.leave();
      bot.close();
    }
    if (!a.isClosed()) await a.goto("about:blank");
    await a.context().close();
    await b.context().close();
  }
});
