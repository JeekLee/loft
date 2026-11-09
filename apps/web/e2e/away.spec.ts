import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, stubBulletinFeed, stubFriendData, test } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { answerPing } from "./pong";

test("away name tag and people text follow visibility; return requests a fresh snapshot and playback", async ({ browser, baseURL }, testInfo) => {
  const observerContext = await browser.newContext({ baseURL });
  const subjectContext = await browser.newContext({ baseURL });
  await stubBulletinFeed(observerContext);
  await stubBulletinFeed(subjectContext);
  await stubFriendData(observerContext);
  await stubFriendData(subjectContext);
  const observer = await observerContext.newPage();
  const page = await subjectContext.newPage();
  const wire: string[] = [];
  try {
    await page.setViewportSize({ width: 1366, height: 900 });
    for (const target of [page, observer]) await target.route("**/api/me", route => route.fulfill({ json: {
      id: target === page ? "me" : "observer", email: "away@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" },
      avatar: avatar.default, onboarding: "COMPLETE",
    } }));
    const received: string[] = [];
    let away = false;
    let dropSubject: (() => void) | undefined;
    let subjectJoins = 0;
    let seq = 1n;
    const clients = new Set<(body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => void>();
    for (const target of [page, observer]) await target.routeWebSocket(/\/ws$/, ws => {
      const send = (body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, body))));
      clients.add(send);
      if (target === page) dropSubject = () => { clients.delete(send); ws.close({ code: 4001, reason: "test drop" }); };
      ws.onMessage(data => {
        if (typeof data === "string" || answerPing(ws, data)) return;
        const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
        wire.push(`${target === page ? "subject" : "observer"}:${message.body.case}:${message.body.case === "setAway" ? message.body.value.away : ""}`);
        if (target === page) received.push(message.body.case ?? "unknown");
        if (target === page && message.body.case === "joinWorld") subjectJoins++;
        if (message.body.case === "joinWorld" || message.body.case === "requestSnapshot") send({ scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: {
          seq, selfUserId: target === page ? "me" : "observer", floor: { floorId: "1", number: 1, mapId: "hall-1f" },
          presences: [{ userId: "observer", displayName: "관찰자", tag: "5678", appearance: avatar.default, x: 208, y: 144, facing: Facing.DOWN }, { userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, x: 176, y: 144, facing: Facing.DOWN, away }],
        } } });
        if (target === page && message.body.case === "setAway" && away !== message.body.value.away) {
          away = message.body.value.away;
          const update = { seq: ++seq, scope: { worldId: "loft", floorId: "1" }, body: { case: "presenceUpdated", value: {
            userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, away,
          } } } as const;
          for (const deliver of clients) deliver(update);
        }
      });
    });
    await observer.goto("/");
    await page.goto("/");
    const drawn = () => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?(): { avatars: { userId: string; awayLabel: string | null; alpha: number }[] } } }).__LOFT_E2E__?.mapView?.().avatars.find(a => a.userId === "me"));
    await expect.poll(drawn).toMatchObject({ alpha: 1, awayLabel: null });
    const visibility = (value: string) => page.evaluate(state => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: state });
      document.dispatchEvent(new Event("visibilitychange"));
    }, value);
    await visibility("hidden");
    await expect.poll(drawn).toMatchObject({ name: "루나", alpha: 0.5, awayLabel: ko.world.people.away });
    await expect(observer.getByRole("button", { name: /루나.*자리 비움/ }).locator("[data-person-name]")).toHaveText("루나");
    await expect(observer.getByText(ko.world.people.away, { exact: true })).toBeVisible();
    await page.screenshot({ path: testInfo.outputPath("away-avatar-people.png") });
    // Reconnect while hidden, then deliver focus without visibilitychange (mobile return fallback).
    dropSubject?.();
    await expect.poll(() => subjectJoins).toBe(2);
    await expect.poll(drawn).toMatchObject({ alpha: 0.5, awayLabel: ko.world.people.away });
    const requestsBefore = received.filter(c => c === "requestPlayback").length;
    const snapshotsBefore = received.filter(c => c === "requestSnapshot").length;
    await page.evaluate(() => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: "visible" });
      window.dispatchEvent(new Event("focus"));
    });
    await expect.poll(drawn).toMatchObject({ alpha: 1, awayLabel: null });
    await expect(observer.getByText(ko.world.people.away, { exact: true })).toHaveCount(0);
    await expect.poll(() => received.filter(c => c === "requestSnapshot").length).toBeGreaterThan(snapshotsBefore);
    // Playback's existing visibility return contract is separate from the presence focus fallback.
    await visibility("visible");
    await expect.poll(() => received.filter(c => c === "requestPlayback").length).toBeGreaterThan(requestsBefore);
  } finally {
    await testInfo.attach("away-wire", { body: wire.join("\n"), contentType: "text/plain" });
    await observerContext.close();
    await subjectContext.close();
  }
});
