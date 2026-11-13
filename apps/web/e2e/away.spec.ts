import { Facing } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { fakeWorld, gotoWorld, type FakeWorld } from "./support";

test("away name tag and people text follow visibility; return requests a fresh snapshot and playback", async ({ newContext }, testInfo) => {
  const observer = await (await newContext()).newPage();
  const page = await (await newContext()).newPage();
  const worlds = new Map<Page, FakeWorld>();
  try {
    await page.setViewportSize({ width: 1366, height: 900 });
    for (const target of [page, observer]) await target.route("**/api/me", route => route.fulfill({ json: {
      id: target === page ? "me" : "observer", email: "away@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" },
      avatar: avatar.default, onboarding: "COMPLETE",
    } }));
    let away = false;
    let seq = 1n;
    // Both pages' fake worlds snapshot the CURRENT away state, so the subject's reconnect below cannot roll it back.
    for (const target of [page, observer]) worlds.set(target, await fakeWorld(target, {
      snapshot: () => ({
        seq, selfUserId: target === page ? "me" : "observer", floor: { floorId: "1", number: 1, mapId: "hall-1f" },
        presences: [{ userId: "observer", displayName: "관찰자", tag: "5678", appearance: avatar.default, x: 208, y: 144, facing: Facing.DOWN }, { userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, x: 176, y: 144, facing: Facing.DOWN, away }],
      }),
      onClient: message => {
        if (target !== page || message.body.case !== "setAway" || away === message.body.value.away) return;
        away = message.body.value.away;
        const update = { seq: ++seq, scope: { worldId: "loft", floorId: "1" }, body: { case: "presenceUpdated", value: {
          userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, away,
        } } } as const;
        for (const world of worlds.values()) world.send(update);
      },
    }));
    const subject = worlds.get(page)!;
    const received = () => subject.cases();
    await gotoWorld(observer, { mapId: "hall-1f" });
    await gotoWorld(page, { mapId: "hall-1f" });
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
    subject.drop();
    await expect.poll(() => received().filter(c => c === "joinWorld").length).toBe(2);
    await expect.poll(drawn).toMatchObject({ alpha: 0.5, awayLabel: ko.world.people.away });
    const requestsBefore = received().filter(c => c === "requestPlayback").length;
    const snapshotsBefore = received().filter(c => c === "requestSnapshot").length;
    await page.evaluate(() => {
      Object.defineProperty(document, "visibilityState", { configurable: true, value: "visible" });
      window.dispatchEvent(new Event("focus"));
    });
    await expect.poll(drawn).toMatchObject({ alpha: 1, awayLabel: null });
    await expect(observer.getByText(ko.world.people.away, { exact: true })).toHaveCount(0);
    await expect.poll(() => received().filter(c => c === "requestSnapshot").length).toBeGreaterThan(snapshotsBefore);
    // Playback's existing visibility return contract is separate from the presence focus fallback.
    await visibility("visible");
    await expect.poll(() => received().filter(c => c === "requestPlayback").length).toBeGreaterThan(requestsBefore);
  } finally {
    await testInfo.attach("away-wire", { body: [...worlds].map(([target, world]) => [target === page ? "subject" : "observer", ...world.wire()].join("\n")).join("\n\n"), contentType: "text/plain" });
  }
});
