import { NotificationKind } from "@loft/protocol";
import { expect, onFailure, test } from "./support/diagnostics";
import { fetchViewer } from "./dev-login";
import { ApiSession, revokeAllNamed } from "./live-client";
import { allocate, bell, captureSocket, dropSocket, inbox, ko, notificationPrefix, notifications, openFriends, receivedText, resultCard, sendRequest, t } from "./notifications-page";
import { closeOpened, runId, track } from "./playback-page";
import { mapView, newPage, onboardThroughScreens, pageApi, recordWire } from "./world-page";

test.use({ actionTimeout: 15_000 });
test.beforeEach(() => { test.setTimeout(120_000); });
test.afterEach(async () => {
  await closeOpened();
  await revokeAllNamed(await ApiSession.admin(), notificationPrefix);
});

test("closed inbox receives a live request; accepting updates both friends and the requester's inbox", async ({ browser, baseURL }) => {
  const run = runId(), aName = `받음${run}`, bName = `보냄${run}`;
  const a = track(await newPage(browser, baseURL)), b = track(await newPage(browser, baseURL));
  const aWire = recordWire(a), bWire = recordWire(b);
  await onboardThroughScreens(a, aName, "notification-a");
  await onboardThroughScreens(b, bName, "notification-b");
  const panel = await openFriends(a);
  await expect(bell(a, 0)).toBeVisible();
  await expect(inbox(a)).toHaveCount(0);
  await sendRequest(b, a);
  // Well below either 20s legacy polling or 30s presence polling; no reload/focus/refetch.
  await expect(bell(a, 1)).toBeVisible({ timeout: 4_000 });
  expect(aWire.some(f => f.body.case === "notificationsChanged" && f.seq === 0n && !f.scope)).toBe(true);
  await bell(a, 1).click();
  const row = inbox(a).getByRole("listitem").filter({ hasText: receivedText(bName) });
  await expect(row).toHaveCount(1);
  await expect(row.getByRole("button", { name: ko.notification.decline, exact: true })).toBeVisible();
  await row.getByRole("button", { name: ko.notification.accept, exact: true }).click();
  await expect(row).toContainText(ko.notification.state.ACCEPTED);
  await expect(row.getByRole("button", { name: ko.notification.accept, exact: true })).toHaveCount(0);
  await a.keyboard.press("Escape");
  await expect(panel.getByRole("button", { name: t(ko.world.people.menu.open, { name: bName }), exact: true })).toBeVisible({ timeout: 4_000 });
  await expect(bell(b, 1)).toBeVisible({ timeout: 4_000 });
  expect(bWire.some(f => f.body.case === "notificationsChanged" && f.body.value.upserted.some(i => i.kind === NotificationKind.FRIEND_REQUEST_ACCEPTED))).toBe(true);
  await bell(b, 1).click();
  await inbox(b).getByRole("button", { name: t(ko.notification.kind.FRIEND_REQUEST_ACCEPTED, { name: aName }), exact: true }).click();
  await expect(b.getByRole("tab", { name: ko.friends.tab, exact: false })).toHaveAttribute("aria-selected", "true");
  await expect(b.getByRole("tabpanel").getByRole("button", { name: t(ko.world.people.menu.open, { name: aName }), exact: true })).toBeVisible();
});

for (const action of ["ack", "visit", "inbox"] as const) {
  test(`approved card and inbox share read state via ${action}`, async ({ browser, baseURL }) => {
    const run = runId(), page = track(await newPage(browser, baseURL));
    await onboardThroughScreens(page, `승인${run}`, `notification-${action}`);
    const room = await allocate(page, await ApiSession.admin(), `${notificationPrefix}${run}`);
    await expect(resultCard(page)).toContainText(ko.studio.notice.approved.title);
    await expect(bell(page, 1)).toBeVisible();
    if (action === "inbox") await bell(page, 1).click();
    else await resultCard(page).getByRole("button", { name: action === "visit" ? ko.notification.visit : ko.studio.notice.ack, exact: true }).click();
    await expect(resultCard(page)).toHaveCount(0);
    await expect(bell(page, 0)).toBeVisible();
    if (action === "visit") {
      await expect.poll(async () => (await mapView(page))?.mapId, { timeout: 15_000 }).toBe("studio");
      await expect(page.getByRole("button", { name: ko.notification.visit, exact: true })).toHaveCount(0);
    }
    await expect.poll(async () => (await notifications(page)).items.map(i => ({ kind: i.kind, read: i.read }))).toEqual([{ kind: "STUDIO_APPROVED", read: true }]);
    if (action === "inbox") await page.keyboard.press("Escape");
    await bell(page, 0).click();
    const row = inbox(page).getByRole("listitem");
    await expect(row).toHaveCount(1);
    await expect(row).toContainText(t(ko.notification.kind.STUDIO_APPROVED, { location: t(ko.notification.location, { floor: room.floor, slot: room.slot }) }));
    await expect(row).not.toHaveAttribute("data-unread");
  });
}

test("rejected application exposes the admin reason only when expanded", async ({ browser, baseURL }) => {
  const run = runId(), page = track(await newPage(browser, baseURL)), admin = await ApiSession.admin();
  await onboardThroughScreens(page, `거절${run}`, "notification-reject");
  const name = `${notificationPrefix}${run}`, reason = "첫째 줄\n둘째 줄 <script>plain text</script>";
  await pageApi(page, "POST", "/api/studio-applications", { name, intro: "" });
  const pending = await admin.ok<{ id: string; name: string }[]>("GET", "/api/admin/studio-applications");
  const application = pending.find(item => item.name === name)!;
  await admin.ok("POST", `/api/admin/studio-applications/${application.id}/reject`, { reason });
  await expect(resultCard(page)).toContainText(ko.studio.notice.rejected.title);
  await bell(page, 1).click();
  await expect(resultCard(page)).toHaveCount(0);
  const row = inbox(page).getByRole("listitem");
  await expect(row).toContainText(ko.notification.kind.STUDIO_REJECTED);
  await expect(row.getByText(reason, { exact: true })).toHaveCount(0);
  await row.getByRole("button", { name: ko.notification.reason, exact: true }).click();
  await expect(row.getByText(reason, { exact: true })).toBeVisible();
  await expect(row.getByRole("button", { name: ko.notification.reason, exact: true })).toHaveAttribute("aria-expanded", "true");
});

test("opening reads visible items, while a request arriving in the empty open inbox stays unread", async ({ browser, baseURL }) => {
  const run = runId(), a = track(await newPage(browser, baseURL)), b = track(await newPage(browser, baseURL));
  await onboardThroughScreens(a, `열림${run}`, "notification-open");
  await onboardThroughScreens(b, `도착${run}`, "notification-arrival");
  await bell(a, 0).click();
  await expect(inbox(a)).toContainText(ko.notification.empty);
  await sendRequest(b, a);
  const row = inbox(a).getByRole("listitem").filter({ hasText: receivedText(`도착${run}`) });
  await expect(row).toBeVisible({ timeout: 4_000 });
  await expect(bell(a, 1)).toBeVisible();
  await expect(row).toHaveAttribute("data-unread", "true");
  // Server state is authoritative: arriving while open must not trigger a read POST.
  expect((await notifications(a)).items[0]?.read).toBe(false);
  await a.keyboard.press("Escape");
  expect((await notifications(a)).unreadCount).toBe(1);
  await bell(a, 1).click();
  await expect(bell(a, 0)).toBeVisible();
  await expect(row).toHaveAttribute("data-unread", "true"); // R23: emphasis survives this opening.
  await expect.poll(async () => (await notifications(a)).items[0]?.read).toBe(true);
  await a.keyboard.press("Escape");
  await bell(a, 0).click();
  await expect(row).not.toHaveAttribute("data-unread");
  // Also cover a nonempty opening: cancelling and sending again creates a new event.
  await pageApi(b, "DELETE", `/api/friends/requests/${(await fetchViewer(a)).id}`);
  await sendRequest(b, a);
  await expect(inbox(a).getByRole("listitem")).toHaveCount(2);
  await expect(bell(a, 1)).toBeVisible();
  expect((await notifications(a)).items.map(item => item.read)).toEqual([false, true]);
});

test("resume refetches without duplicate events or resurrecting a read studio card", async ({ browser, baseURL }) => {
  const run = runId(), a = track(await newPage(browser, baseURL)), b = track(await newPage(browser, baseURL));
  await captureSocket(a);
  const frames = recordWire(a);
  await onboardThroughScreens(a, `재개${run}`, "notification-resume");
  await onboardThroughScreens(b, `요청${run}`, "notification-resume-sender");
  await allocate(a, await ApiSession.admin(), `${notificationPrefix}${run}`);
  await resultCard(a).getByRole("button", { name: ko.studio.notice.ack, exact: true }).click();
  await expect(resultCard(a)).toHaveCount(0);
  await sendRequest(b, a);
  await expect(bell(a, 1)).toBeVisible();
  const before = await notifications(a);
  expect(before.items).toHaveLength(2);
  await a.context().setOffline(true);
  await dropSocket(a);
  const from = frames.length;
  const refetched = a.waitForResponse(r => new URL(r.url()).pathname === "/api/me/notifications" && !new URL(r.url()).searchParams.has("filter") && r.request().method() === "GET" && r.ok());
  const cardsRefetched = a.waitForResponse(r => new URL(r.url()).searchParams.get("filter") === "unread-studio" && r.ok());
  await a.context().setOffline(false);
  await expect.poll(() => frames.slice(from).some(f => f.body.case === "snapshot" || f.body.case === "studioEntered"), { timeout: 20_000 }).toBe(true);
  await refetched;
  expect((await (await cardsRefetched).json() as { items: unknown[] }).items).toEqual([]);
  // Observe beyond the transient reconnect banner, which temporarily masks cards.
  const cardSamples: number[] = [];
  await expect.poll(async () => {
    cardSamples.push(await resultCard(a).count());
    return cardSamples.length;
  }, { intervals: [200], timeout: 5_000 }).toBe(12);
  expect(cardSamples).toEqual(Array<number>(12).fill(0));
  await expect(bell(a, 1)).toBeVisible();
  await expect(resultCard(a)).toHaveCount(0);
  expect((await notifications(a)).items).toEqual(before.items);
  await bell(a, 1).click();
  await expect(inbox(a).getByRole("listitem")).toHaveCount(2);
  await expect(inbox(a).getByRole("listitem").filter({ hasText: receivedText(`요청${run}`) })).toHaveCount(1);
  await expect(inbox(a).getByRole("listitem").filter({ hasText: ko.notification.kind.STUDIO_APPROVED.split(" · ")[0] })).toHaveCount(1);
});

test("412px phone inbox is a bottom sheet with touch targets and no horizontal overflow", async ({ browser, baseURL }) => {
  const run = runId(), a = track(await newPage(browser, baseURL)), b = track(await newPage(browser, baseURL));
  await a.setViewportSize({ width: 412, height: 915 });
  const frames = recordWire(a);
  onFailure("phone inbox notification state", "node", async () => ({ rest: await notifications(a), pushes: frames.filter(f => f.body.case === "notificationsChanged") }));
  await onboardThroughScreens(a, `휴대${run}`, "notification-phone");
  await onboardThroughScreens(b, `터치${run}`, "notification-phone-sender");
  await sendRequest(b, a);
  await bell(a, 1).click();
  const dialog = inbox(a);
  await expect(dialog).toBeVisible();
  await expect(bell(a, 0)).toBeVisible();
  for (const button of [bell(a, 0), dialog.getByRole("button", { name: ko.common.close, exact: true }), dialog.getByRole("button", { name: ko.notification.accept, exact: true }), dialog.getByRole("button", { name: ko.notification.decline, exact: true })]) {
    const box = await button.boundingBox();
    expect(box).not.toBeNull();
    expect(box!.width).toBeGreaterThanOrEqual(44);
    expect(box!.height).toBeGreaterThanOrEqual(44);
  }
  const box = await dialog.boundingBox();
  expect(box!.y).toBeGreaterThan(0);
  expect(box!.y + box!.height).toBeCloseTo(915, 0);
  expect(await a.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true);
  await dialog.getByRole("button", { name: ko.common.close, exact: true }).click();
  await expect(dialog).toHaveCount(0);
});
