import { expect, test } from "./support/diagnostics";

import { ApiSession, BotSocket } from "./live-client";
import { clickDoor, mapView, newPage, onboardThroughScreens, recordWire } from "./world-page";

// R36: production 10 s leave grace; unexpected drops retain the harness's separate 20 s away grace.
test("reload silently resumes the studio and closing frees its seat after ten seconds", async ({ browser, baseURL }) => {
  test.setTimeout(120_000);
  const run = Math.random().toString(36).slice(2, 7);
  const a = await newPage(browser, baseURL);
  const b = await newPage(browser, baseURL);
  const bots: BotSocket[] = [];
  const frames = recordWire(a);
  const bFrames = recordWire(b);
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
    const before = (await mapView(b))!.avatars.find(p => p.userId === bId)!;
    const reloadStart = frames.length;
    const bReloadStart = bFrames.length;
    await b.reload();
    await expect.poll(async () => (await mapView(b))?.mapId, { timeout: 9_000 }).toBe("studio");
    const after = (await mapView(b))!.avatars.find(p => p.userId === bId)!;
    expect({ x: after.x, y: after.y }).toEqual({ x: before.x, y: before.y });
    expect(bFrames.slice(bReloadStart).some(f => f.body.case === "studioEntered" && f.body.value.snapshot?.selfUserId === bId)).toBe(true);
    // The resumed studio baseline is a barrier after JoinWorld: no leave/join/away was broadcast to A.
    expect(frames.slice(reloadStart).filter(f =>
      ((f.body.case === "presenceLeft" || f.body.case === "presenceUpdated") && f.body.value.userId === bId)
      || (f.body.case === "presenceJoined" && f.body.value.presence?.userId === bId))).toEqual([]);
    const start = frames.length;
    const closedAt = Date.now();
    // runBeforeUnload lets Chromium fire the real pagehide before closing the tab.
    await b.close({ runBeforeUnload: true });
    // Prove the seat is still occupied near the end of the 10 s grace.
    await expect.poll(() => Date.now() - closedAt, { timeout: 9_000 }).toBeGreaterThanOrEqual(8_000);
    expect(frames.slice(start).some(f => f.body.case === "presenceLeft" && f.body.value.userId === bId)).toBe(false);
    expect((await bots[6]!.enter("public-1")).body.case).toBe("error");
    await expect.poll(() => frames.slice(start).some(f =>
      f.body.case === "presenceLeft" && f.body.value.userId === bId), { timeout: 7_000 }).toBe(true);
    expect(Date.now() - closedAt).toBeGreaterThanOrEqual(9_800);
    expect(Date.now() - closedAt).toBeLessThan(19_000);
    expect(frames.slice(start).filter(f => f.body.case === "presenceUpdated" && f.body.value.userId === bId && f.body.value.away)).toEqual([]);
    await expect.poll(async () => (await mapView(a))?.avatars.some(p => p.userId === bId)).toBe(false);
    expect(frames.slice(start).filter(f => f.body.case === "presenceLeft" && f.body.value.userId === bId)).toHaveLength(1);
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
