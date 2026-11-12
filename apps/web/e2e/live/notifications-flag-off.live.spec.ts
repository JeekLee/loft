import { fromBinary, ServerMessageSchema } from "@loft/protocol";
import { expect, test } from "@playwright/test";
import { ApiSession, revokeAllNamed } from "./live-client";
import { allocate, inbox, ko, notificationFlagOff, notificationPrefix, openFriends, resultCard, sendRequest, t } from "./notifications-page";
import { closeOpened, runId, track } from "./playback-page";
import { newPage, onboardThroughScreens, recordWire } from "./world-page";

test.skip(!notificationFlagOff, "run with LOFT_E2E_NOTIFICATIONS=false");
test.afterEach(async () => {
  await closeOpened();
  await revokeAllNamed(await ApiSession.admin(), notificationPrefix);
});

test("flag off retains legacy cards and 20s friends polling without notification API, bell or push", async ({ browser, baseURL }) => {
  test.setTimeout(120_000);
  const run = runId(), a = track(await newPage(browser, baseURL)), b = track(await newPage(browser, baseURL));
  // Suppress only FriendsChanged delivery to A to isolate the retained interval fallback.
  // Everything else is real, including server writes, notification transport and REST responses.
  let suppressed = 0;
  const notificationFrames: unknown[] = [];
  await a.routeWebSocket(/\/ws$/u, socket => {
    const server = socket.connectToServer();
    server.onMessage(message => {
      if (typeof message !== "string") {
        const frame = fromBinary(ServerMessageSchema, new Uint8Array(message));
        if (frame.body.case === "notificationsChanged") notificationFrames.push(frame);
        if (frame.body.case === "friendsChanged") { suppressed++; return; }
      }
      socket.send(message);
    });
  });
  const bFrames = recordWire(b);
  await onboardThroughScreens(a, `구형${run}`, "notification-off-a");
  await onboardThroughScreens(b, `폴링${run}`, "notification-off-b");
  await expect(a.getByRole("button", { name: new RegExp(`^${ko.notification.badge.replace("{{count}}", "\\d+")}$`, "u") })).toHaveCount(0);
  await expect(inbox(a)).toHaveCount(0);
  expect((await a.request.get("/api/me/notifications")).status()).toBe(404);
  const panel = await openFriends(a);
  await expect(panel).toContainText(ko.friends.empty);
  // Keep A mounted and visible; no focus, navigation or manual refresh after this write.
  const polls: number[] = [];
  a.on("request", request => { if (new URL(request.url()).pathname === "/api/friends" && request.method() === "GET") polls.push(Date.now()); });
  const sentAt = Date.now();
  await sendRequest(b, a);
  await expect.poll(() => suppressed).toBeGreaterThan(0);
  await expect(panel.getByRole("button", { name: t(ko.friends.requests.summary, { received: 1, sent: 0 }), exact: false })).toBeVisible({ timeout: 25_000 });
  expect(polls).toHaveLength(1);
  expect(polls[0]! - sentAt).toBeGreaterThan(15_000);
  expect(polls[0]! - sentAt).toBeLessThan(25_000);
  // Observe a second interval: this distinguishes the legacy 20s path from 30s presence polling.
  await expect.poll(() => polls.length, { timeout: 25_000 }).toBe(2);
  expect(polls[1]! - polls[0]!).toBeGreaterThan(18_000);
  expect(polls[1]! - polls[0]!).toBeLessThan(25_000);
  await allocate(a, await ApiSession.admin(), `${notificationPrefix}${run}`);
  await expect(resultCard(a)).toContainText(ko.studio.notice.approved.title);
  const legacy = await (await a.request.get("/api/me/studio")).json() as { notices: { id: string; kind: string }[] };
  expect(legacy.notices).toHaveLength(1);
  expect(legacy.notices[0]?.kind).toBe("APPROVED");
  const acked = a.waitForResponse(r => r.url().includes(`/notices/${legacy.notices[0]!.id}/ack`) && r.request().method() === "POST");
  await resultCard(a).getByRole("button", { name: ko.studio.notice.ack, exact: true }).click();
  expect((await acked).ok()).toBe(true);
  await expect(resultCard(a)).toHaveCount(0);
  expect((await (await a.request.get("/api/me/studio")).json() as { notices: unknown[] }).notices).toEqual([]);
  expect(notificationFrames).toEqual([]);
  expect(bFrames.filter(f => f.body.case === "notificationsChanged")).toEqual([]);
  await expect(a.getByRole("button", { name: new RegExp(`^${ko.notification.badge.replace("{{count}}", "\\d+")}$`, "u") })).toHaveCount(0);
});
