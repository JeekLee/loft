import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, test } from "@playwright/test";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { answerPing } from "./pong";

test("away name tag and people text follow visibility; return requests a fresh snapshot and playback", async ({ page }, testInfo) => {
  await page.setViewportSize({ width: 1366, height: 900 });
  await page.route("**/api/me", route => route.fulfill({ json: {
    id: "me", email: "away@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" },
    avatar: avatar.default, onboarding: "COMPLETE",
  } }));
  const received: string[] = [];
  let away = false;
  let seq = 1n;
  await page.routeWebSocket(/\/ws$/, ws => ws.onMessage(data => {
    if (typeof data === "string" || answerPing(ws, data)) return;
    const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
    const send = (body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, body))));
    received.push(message.body.case ?? "unknown");
    if (message.body.case === "joinWorld" || message.body.case === "requestSnapshot") send({ scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: {
      seq, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" },
      presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, x: 176, y: 144, facing: Facing.DOWN, away }],
    } } });
    if (message.body.case === "setAway" && away !== message.body.value.away) {
      away = message.body.value.away;
      send({ seq: ++seq, scope: { worldId: "loft", floorId: "1" }, body: { case: "presenceUpdated", value: {
        userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, away,
      } } });
    }
  }));
  await page.goto("/");
  const drawn = () => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?(): { avatars: { awayLabel: string | null; alpha: number }[] } } }).__LOFT_E2E__?.mapView?.().avatars[0]);
  await expect.poll(drawn).toMatchObject({ alpha: 1, awayLabel: null });
  const visibility = (value: string) => page.evaluate(state => {
    Object.defineProperty(document, "visibilityState", { configurable: true, value: state });
    document.dispatchEvent(new Event("visibilitychange"));
  }, value);
  await visibility("hidden");
  await expect.poll(drawn).toMatchObject({ alpha: 0.5, awayLabel: ko.world.people.away });
  await expect(page.getByText(ko.world.people.away, { exact: true })).toBeVisible();
  await page.screenshot({ path: testInfo.outputPath("away-avatar-people.png") });
  const requestsBefore = received.filter(c => c === "requestPlayback").length;
  const snapshotsBefore = received.filter(c => c === "requestSnapshot").length;
  await visibility("visible");
  await expect.poll(drawn).toMatchObject({ alpha: 1, awayLabel: null });
  await expect(page.getByText(ko.world.people.away, { exact: true })).toHaveCount(0);
  await expect.poll(() => received.filter(c => c === "requestSnapshot").length).toBeGreaterThan(snapshotsBefore);
  await expect.poll(() => received.filter(c => c === "requestPlayback").length).toBeGreaterThan(requestsBefore);
});
