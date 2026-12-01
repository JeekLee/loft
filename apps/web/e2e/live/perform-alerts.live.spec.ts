import { NotificationKind, type ServerMessage } from "@loft/protocol";
import { type Page } from "@playwright/test";

import { expect, onFailure, test } from "./support/diagnostics";
import { ApiSession, revokeAllNamed } from "./live-client";
import { bell, befriend, holdSocket, inbox, inboxRow, ko, notifications, performToast, person, type Person, releaseSocket, shot, sizes, t } from "./messages-page";
import { allocate, resultCard } from "./notifications-page";
import { participant, queuePerform, stage, uploadPerform } from "./perform-page";
import { closeOpened, runId } from "./playback-page";
import { mapView, pageApi } from "./world-page";

// M22 L (#528): the friend perform alert against the real server (scenarios 1, 2 and the perform half of 7 of the L
// spec): playback's PerformStarted/PerformEnded → notification consumer → NotificationsChanged push → toast, inbox row,
// friends row. Each test makes its own people; the performer sings in their own allocated studio.

const PREFIX = "E2E M22 L ";
test.use({ actionTimeout: 15_000 });
test.afterEach(async () => {
  await closeOpened();
  await revokeAllNamed(await ApiSession.admin(), PREFIX);
});

/** Every pushed FRIEND_PERFORM_STARTED item on a page's wire, in arrival order (index = position in the wire). */
const performPushes = (wire: readonly ServerMessage[]) => wire.flatMap((f, at) => f.body.case === "notificationsChanged"
  ? f.body.value.upserted.filter(i => i.kind === NotificationKind.FRIEND_PERFORM_STARTED).map(i => ({ at, id: i.id, live: i.perform?.live ?? false }))
  : []);

async function friendsPanel(page: Page, phone: boolean) {
  if (phone) await page.getByRole("button", { name: ko.shell.panelOpen, exact: true }).click();
  await page.getByRole("tab", { name: new RegExp(`^${ko.friends.tab}`, "u") }).click();
  return page.getByRole("tabpanel");
}
async function closeFriendsPanel(page: Page, phone: boolean) {
  if (phone) await page.getByRole("button", { name: ko.shell.panelClose, exact: true }).click();
}

/**
 * Budget (FWW m8, measured 2026-11-17) of the polls on the world and the wire (studio entered, avatar drawn, stage
 * started/ended/re-pointed, the re-point push): max 0.2 s on all cores (n=6 per site, the gate's condition) and 0.84 s
 * pinned to the slow cores 10-13 (n=2 per site). 15 s is the shared live budget for a world step, kept well above both.
 */
const WORLD_MS = 15_000;

for (const { phone, size, tag } of sizes) {
  test(`${tag}: a friend's perform in their own studio toasts, lists, ends, and a restart within 30 min re-points silently`, async ({ browser, baseURL }) => {
    // Two performs, a studio allocation, a friend's visit and a reconnect: about 45 s on all cores (n=1).
    test.setTimeout(180_000);
    const run = runId(), admin = await ApiSession.admin();
    const singer = await participant(browser, baseURL, `노래${run}`, `alert-a-${phone}`);
    const a: Person = { page: singer.page, id: singer.id, name: `노래${run}`, tag: "", handle: "", wire: singer.wire, navigations: () => 0 };
    const room = await allocate(a.page, admin, `${PREFIX}${run}`);
    await resultCard(a.page).getByRole("button", { name: ko.notification.visit, exact: true }).click();
    await expect.poll(async () => (await mapView(a.page))?.mapId, { timeout: WORLD_MS }).toBe("studio");

    // B listens in the hall; E (also a friend) goes into A's studio. Each asks and A accepts, so each gets the
    // accepted push and its friends list (with A's studio) refreshes without a reload.
    const b = await person(browser, baseURL, `친구${run}`, "alert-b", size, { socket: true });
    const e = await person(browser, baseURL, `안에${run}`, "alert-e");
    onFailure("perform alert notification state", "node", async () => ({ rest: await notifications(b.page), pushes: b.wire.filter(f => f.body.case === "notificationsChanged") }));
    await befriend(b, a);
    await befriend(e, a);
    const ePanel = await friendsPanel(e.page, false);
    await ePanel.getByRole("button", { name: ko.friends.visit, exact: true }).click();
    await expect.poll(async () => (await mapView(e.page))?.mapId, { timeout: WORLD_MS }).toBe("studio");
    // The performer's page draws E in the studio: the world actor has E in that room.
    await expect.poll(async () => (await mapView(a.page))?.avatars.some(p => p.userId === e.id), { timeout: WORLD_MS }).toBe(true);
    const before = (await notifications(b.page)).unreadCount;
    await expect(bell(b.page, before)).toBeVisible();

    // Scenario 1: A starts a perform → B's toast, bell +1, friends row, inbox row.
    const upload = await uploadPerform(a.page, 90);
    const firstItem = await queuePerform(a.page, upload.id, true, room.studioId);
    await expect.poll(() => stage(a.wire)?.performerUserId, { timeout: WORLD_MS }).toBe(a.id);
    const toast = performToast(b.page);
    await expect(toast).toBeVisible();
    await expect(toast).toContainText(t(ko.notification.performToast, { name: a.name }));
    await expect(toast.getByRole("button", { name: ko.notification.performVisit, exact: true })).toBeVisible();
    await shot(b.page, `perform-toast-${phone ? 412 : 1920}`);
    await toast.getByRole("button", { name: ko.notification.performToastClose, exact: true }).click();
    await expect(toast).toHaveCount(0);
    await expect(bell(b.page, before + 1)).toBeVisible();

    const performing = t(ko.friends.status.performing, { floor: room.floor, slot: room.slot });
    const panel = await friendsPanel(b.page, phone);
    await expect(panel.locator("[data-friend-performing]")).toHaveText(performing);
    await shot(b.page, `friends-row-performing-${phone ? 412 : 1920}`);
    await closeFriendsPanel(b.page, phone);

    // E is inside A's studio: no item (one transaction made every friend's item, and B's is committed), no toast.
    expect((await notifications(e.page)).items.filter(i => i.kind === "FRIEND_PERFORM_STARTED")).toEqual([]);
    expect(performPushes(e.wire)).toEqual([]);
    await expect(performToast(e.page)).toHaveCount(0);

    // Scenario 7 (perform half): a dropped socket refetches the inbox and never toasts the old start again.
    await holdSocket(b.page);
    const from = b.wire.length;
    const refetched = b.page.waitForResponse(r => new URL(r.url()).pathname === "/api/me/notifications" && !new URL(r.url()).searchParams.has("filter") && r.request().method() === "GET" && r.ok());
    await releaseSocket(b.page);
    // Budget (FWW m8): the snapshot of the new socket came max 1.86 s after the release (all cores n=6, slow cores
    // 10-13 n=2: the client's reconnect backoff); 20 s also covers a second backoff step.
    await expect.poll(() => b.wire.slice(from).some(f => f.body.case === "snapshot"), { timeout: 20_000 }).toBe(true);
    await refetched;
    // Nothing about the perform came on the new socket before the inbox opens (opening it pushes the read rows).
    const reconnected = b.wire.length;
    const sentence = t(ko.notification.kind.FRIEND_PERFORM_STARTED, { name: a.name, location: t(ko.notification.location, { floor: room.floor, slot: room.slot }) });
    await bell(b.page, before + 1).click();
    const row = inboxRow(b.page, sentence);
    await expect(row).toHaveCount(1);
    await expect(row.getByRole("button", { name: ko.notification.performVisit, exact: true })).toBeVisible();
    await expect(performToast(b.page)).toHaveCount(0);
    expect(performPushes(b.wire.slice(from, reconnected))).toEqual([]);

    // A stops: B's open inbox row turns "· 끝났어요" with no button through the push.
    const beforeEnd = b.wire.length;
    await pageApi(a.page, "POST", `/api/studios/${room.studioId}/playback/skip`, { itemId: firstItem.id });
    await expect.poll(() => stage(a.wire)?.itemId ?? "", { timeout: WORLD_MS }).toBe("");
    await expect(row).toContainText(ko.notification.performEnded);
    await expect(row.getByRole("button")).toHaveCount(0);
    const started = performPushes(b.wire)[0]!;
    // The end came as a push. The read push of the inbox opening may land on either side of `beforeEnd`, and when it is
    // built after the end commits it carries live:false too: compare the ended ids, each once (FWW m8).
    expect([...new Set(performPushes(b.wire.slice(beforeEnd)).filter(p => !p.live).map(p => p.id))]).toEqual([started.id]);
    // The gallery shot shows one settled moment: on desktop the friends tab stays open behind the inbox, so wait for its
    // row to drop "공연 중" (the end push's friends refetch) as well; on the phone the panel is closed and this holds at once.
    await expect(b.page.locator("[data-friend-performing]")).toHaveCount(0);
    await shot(b.page, `inbox-perform-ended-${phone ? 412 : 1920}`);
    await b.page.keyboard.press("Escape");
    await expect(inbox(b.page)).toHaveCount(0);
    // Opening the inbox read every loaded row (M20 R14).
    await expect(bell(b.page, 0)).toBeVisible();
    const after = await friendsPanel(b.page, phone);
    await expect(after.locator("[data-friend-performing]")).toHaveCount(0);
    await closeFriendsPanel(b.page, phone);

    // Scenario 2 (R18), the immediate restart: the same item is re-pointed (live again), with no toast and no new item.
    // The e2e profile has no injectable clock, so the 30-minute boundary itself is FriendPerformAlertsTest's.
    const beforeRestart = b.wire.length;
    const secondItem = await queuePerform(a.page, upload.id, true, room.studioId);
    await expect.poll(() => stage(a.wire)?.itemId, { timeout: WORLD_MS }).toBe(secondItem.id);
    await expect.poll(() => performPushes(b.wire.slice(beforeRestart)).map(p => ({ id: p.id, live: p.live })), { timeout: WORLD_MS })
      .toEqual([{ id: started.id, live: true }]);
    // The re-point keeps the item's read state: the bell stays at 0.
    await bell(b.page, 0).click();
    await expect(row.getByRole("button", { name: ko.notification.performVisit, exact: true })).toBeVisible();
    await expect(row).not.toContainText(ko.notification.performEnded);
    await expect(performToast(b.page)).toHaveCount(0);
    expect((await notifications(b.page)).items.filter(i => i.kind === "FRIEND_PERFORM_STARTED")).toHaveLength(1);
    await pageApi(a.page, "POST", `/api/studios/${room.studioId}/playback/skip`, { itemId: secondItem.id });
    await expect(row).toContainText(ko.notification.performEnded);
    expect([b.navigations(), e.navigations()]).toEqual([0, 0]);
  });
}
