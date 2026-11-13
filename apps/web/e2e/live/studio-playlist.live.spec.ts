import { selectComputerTab } from "../computer-navigation";
import { fromBinary, ServerMessageSchema, type PlaybackState } from "@loft/protocol";
import { type Browser, type Page } from "@playwright/test";
import { expect, test } from "./support/diagnostics";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { devLogin } from "./dev-login";
import { E2E_ADMIN_EMAIL } from "./admin-email";
import { ApiSession, approveByName, revokeAllNamed } from "./live-client";
import { clearPublic, closeOpened, enterPublic, leaveStudio, listener, playbackOf, playing, PUBLIC, queueUpload, runId, sample, type PlaybackDto, SYNC_MS, t, track, uploadFrom, worstGap } from "./playback-page";
import { clickDoor, clickMap, mapView, newPage, onboardThroughScreens, pageApi, rideTo } from "./world-page";

const prefix = "E2E M17 L ";
const playlist = ko.studioPlaylist;
test.use({ actionTimeout: 15000 });
test.afterEach(closeOpened);
test.afterAll(async () => { await revokeAllNamed(await ApiSession.admin(), prefix); });

async function mobileListener(browser: Browser, baseURL: string | undefined, name: string, label: string) {
  const context = await browser.newContext({ baseURL, viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true });
  const page = track(await context.newPage());
  return { page, id: await onboardThroughScreens(page, name, label) };
}
async function ownerPlayback(page: Page, studioId: string): Promise<PlaybackDto> {
  const response = await page.request.get(`/api/studios/${studioId}/playback`);
  expect(response.ok()).toBe(true);
  return response.json();
}
async function computer(page: Page, owner: boolean) {
  await clickMap(page, 126, 65);
  const dialog = page.getByRole("dialog", { name: owner ? ko.computer.manageTitle : ko.computer.infoTitle });
  await expect(dialog).toBeVisible({ timeout: 15000 });
  return dialog;
}
async function expand(page: Page) {
  const button = page.getByRole("button", { name: ko.shell.panelOpen });
  if (await button.isVisible()) await button.click();
}
async function batch(page: Page, titles: string[], target: "PLAYLIST" | "QUEUE", phone = false) {
  const dialog = page.getByRole("dialog", { name: target === "PLAYLIST" ? ko.playback.multiAdd.playlistTitle : ko.playback.add.title });
  await expect(dialog).toBeVisible();
  for (const title of titles) await dialog.getByRole("checkbox", { name: title, exact: true }).check();
  const submit = dialog.getByRole("button", { name: t(ko.playback.multiAdd.submit, { count: titles.length }), exact: true });
  if (phone) {
    const box = await submit.boundingBox();
    expect(box).not.toBeNull();
    expect(box!.height).toBeGreaterThanOrEqual(44);
    expect(box!.y + box!.height).toBeLessThanOrEqual(page.viewportSize()!.height);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  }
  const response = page.waitForResponse(r => r.url().endsWith("/api/library/items/enqueue-batch") && r.request().method() === "POST");
  await submit.click();
  const result = await response;
  expect(result.status()).toBe(200);
  expect(result.request().postDataJSON()).toMatchObject({ target });
  return result.json() as Promise<{ added: { queued: { id: string; title: string } }[]; skipped: { reason: string }[] }>;
}

for (const phone of [false, true]) test.describe(phone ? "phone @playlist-phone" : "desktop", () => {
  test("owner batch playlist, shared playback, queue handoff, guest permissions and empty-room cursor", async ({ browser, baseURL }) => {
    test.setTimeout(240000);
    const run = runId(), admin = await ApiSession.admin();
    const { page: owner } = await (phone ? mobileListener : listener)(browser, baseURL, `주인${run}`, "m17-owner");
    const { page: guest } = await listener(browser, baseURL, `손님${run}`, "m17-guest");
    const name = `${prefix}${run}`;
    expect((await pageApi(owner, "POST", "/api/studio-applications", { name, intro: "" })).ok()).toBe(true);
    const studio = await approveByName(admin, name);
    // Enough time for real dialog/sync assertions, but natural boundaries keep the run short.
    const songs = [];
    for (let i = 1; i <= 3; i++) songs.push(await uploadFrom(owner, `목록 ${i} ${run}`, i <= 2 ? 24 : 12));
    const queued = await uploadFrom(guest, `끼어든 곡 ${run}`, 8);
    const wire: { state: PlaybackState; received: number }[] = [];
    guest.on("websocket", socket => {
      if (new URL(socket.url()).pathname !== "/ws") return;
      socket.on("framereceived", ({ payload }) => {
        if (typeof payload === "string") return;
        const message = fromBinary(ServerMessageSchema, new Uint8Array(payload));
        if (message.body.case === "playbackState" && message.scope?.studioId === studio.studioId)
          wire.push({ state: message.body.value, received: Date.now() });
      });
    });
    // Reconnect after installing the wire recorder; each page keeps one world socket.
    await guest.reload();
    for (const page of [owner, guest]) {
      await rideTo(page, studio.floor);
      await clickDoor(page, { slot: studio.slot });
      await expect.poll(async () => (await mapView(page))?.mapId, { timeout: 15000 }).toBe("studio");
    }
    const management = await computer(owner, true);
    await selectComputerTab(management, "playlist");
    await management.getByRole("button", { name: playlist.add, exact: true }).click();
    const result = await batch(owner, songs.map(s => s.title), "PLAYLIST", phone);
    expect(result.skipped).toEqual([]);
    expect(result.added.map(a => a.queued.title)).toEqual(songs.map(s => s.title));
    const ids = result.added.map(a => a.queued.id);
    const rows = management.locator("[data-studio-playlist-editor] ol > li");
    await expect(rows).toHaveCount(3);
    for (let i = 0; i < 3; i++) { await expect(rows.nth(i)).toContainText(songs[i]!.title); await expect(rows.nth(i).locator("span").first()).toHaveText(String(i + 1)); }
    await management.getByRole("button", { name: ko.common.close, exact: true }).click();
    await playing(owner, ids[0]!); await playing(guest, ids[0]!);
    expect(await worstGap(owner, guest, 3)).toBeLessThanOrEqual(SYNC_MS);
    await expand(owner);
    const lane = owner.locator("[data-now-playing] [data-playlist-lane]");
    await expect(lane).toContainText(playlist.title);
    await expect(lane).toContainText("1 / 3");
    await expect(owner.getByText(playlist.A, { exact: true })).toBeVisible();
    await expect(owner.getByText(playlist.nextHeading, { exact: true })).toBeVisible();
    const nextRows = owner.locator("[data-play-queue] section").filter({ has: owner.getByRole("heading", { name: playlist.nextHeading }) }).locator("li");
    await expect(nextRows).toHaveCount(2);
    await expect(nextRows.nth(0)).toContainText(songs[1]!.title);
    await expect(nextRows.nth(1)).toContainText(songs[2]!.title);
    const info = await computer(guest, false);
    const preview = info.locator("[data-studio-playlist-preview]");
    await expect(preview.locator("li")).toHaveCount(3);
    for (let i = 0; i < 3; i++) await expect(preview.locator("li").nth(i)).toContainText(songs[i]!.title);
    await expect(preview.getByText(playlist.playing, { exact: true })).toBeVisible();
    await expect(preview.getByRole("button")).toHaveCount(0);
    await expect(info.getByRole("tab", { name: playlist.title })).toHaveCount(0);
    await info.getByRole("button", { name: ko.common.close, exact: true }).click();
    await expect(guest.getByRole("button", { name: t(ko.playback.nowPlaying.skipLabel, { title: songs[0]!.title }) })).toHaveCount(0);
    const xsrf = (await guest.context().cookies()).find(c => c.name === "XSRF-TOKEN")!.value;
    const denied = await guest.request.delete(`/api/studios/${studio.studioId}/playlist/${ids[1]}`, { headers: { "X-XSRF-TOKEN": xsrf } });
    expect(denied.status()).toBe(403); expect(await denied.json()).toMatchObject({ code: "PLY-006" });
    const first = (await ownerPlayback(owner, studio.studioId)).nowPlaying!;
    expect(first.item.id).toBe(ids[0]);
    const mark = wire.length;
    const queue = await queueUpload(guest, studio.studioId, queued.id);
    await expect(owner.getByText(playlist.B, { exact: true })).toBeVisible();
    await expect(lane).toContainText(t(playlist.nextQueue, { title: queued.title }));
    await playing(guest, queue.id, 40000);
    // Decode every push: no replacement is received before the scheduled song end, and its anchor never overlaps.
    const changed = wire.slice(mark).filter(f => f.state.nowPlaying && f.state.nowPlaying.item?.itemId !== ids[0]);
    expect(changed.length).toBeGreaterThan(0);
    expect(changed[0]!.state.nowPlaying!.item!.itemId).toBe(queue.id);
    const end = first.startedAtServerMs + first.item.durationMs;
    for (const frame of changed) {
      expect(Number(frame.received)).toBeGreaterThanOrEqual(end);
      expect(Number(frame.state.nowPlaying!.startedAtServerMs)).toBeGreaterThanOrEqual(end);
    }
    await playing(owner, queue.id);
    await expect(owner.getByText(playlist.C, { exact: true })).toBeVisible();
    await expect(lane).toContainText(t(playlist.nextPlaylist, { title: songs[1]!.title }));
    await playing(owner, ids[1]!, 25000); await playing(guest, ids[1]!);
    expect((await ownerPlayback(owner, studio.studioId)).upcoming).toEqual([]);
    expect(await worstGap(owner, guest, 3)).toBeLessThanOrEqual(SYNC_MS);
    // Close the phone sheet before using the map exit.
    const collapse = owner.getByRole("button", { name: ko.shell.panelClose });
    if (await collapse.isVisible()) await collapse.click();
    for (const page of [owner, guest]) await leaveStudio(page, "floor-template");
    await expect.poll(async () => (await ownerPlayback(owner, studio.studioId)).nowPlaying).toBeNull();
    await expect.poll(async () => (await sample(guest)).channel).toBeNull();
    await clickDoor(guest, { slot: studio.slot });
    await playing(guest, ids[2]!);
    expect((await sample(guest)).pos).toBeLessThan(5000);
    await revokeAllNamed(admin, name);
  });

  test("queue batch keeps selection order and reports the two remaining member slots", async ({ browser, baseURL }) => {
    test.setTimeout(120000);
    const admin = await ApiSession.admin();
    const { page } = await (phone ? mobileListener : listener)(browser, baseURL, `한도${runId()}`, "m17-cap");
    const holding = await uploadFrom(page, "긴 큐 곡", 120);
    const songs = [];
    for (let i = 0; i < 4; i++) songs.push(await uploadFrom(page, `선택 ${i}`, 5));
    await enterPublic(page);
    try {
      await queueUpload(page, PUBLIC, holding.id);
      for (let i = 0; i < 3; i++) await queueUpload(page, PUBLIC, holding.id);
      expect((await playbackOf(admin, PUBLIC)).upcoming).toHaveLength(3);
      await expand(page);
      await page.getByRole("button", { name: ko.playback.queue.add }).click();
      const order = [songs[2]!, songs[0]!, songs[3]!, songs[1]!];
      const result = await batch(page, order.map(s => s.title), "QUEUE", phone);
      expect(result.added.map(a => a.queued.title)).toEqual(order.slice(0, 2).map(s => s.title));
      expect(result.skipped).toHaveLength(2);
      expect(result.skipped).toEqual(expect.arrayContaining([{ itemId: expect.any(String), reason: "QUEUE_FULL", code: "PLY-004" }]));
      await expect(page.getByText(t(ko.playback.multiAdd.partialCap, { count: 2 }), { exact: true })).toBeVisible();
      const state = await playbackOf(admin, PUBLIC);
      expect(state.upcoming).toHaveLength(5);
      expect(state.upcoming.slice(3).map(i => i.id)).toEqual(result.added.map(a => a.queued.id));
    } finally { await clearPublic(admin, PUBLIC); }
  });
});

test("admin fills an empty public studio through the public music tab; a member hears it", async ({ browser, baseURL }) => {
  test.setTimeout(120000);
  const admin = await ApiSession.admin();
  const page = track(await newPage(browser, baseURL));
  await devLogin(page, E2E_ADMIN_EMAIL);
  const song = await uploadFrom(page, `공개 목록 ${runId()}`, 12);
  await page.goto("/admin");
  await page.getByRole("tab", { name: ko.admin.tabs.studioPlaylists }).click();
  const summaries = await admin.ok<{ studioId: string; name: string; count: number }[]>("GET", "/api/admin/studio-playlists");
  const studio = summaries.find(s => s.studioId === "public-2")!;
  await page.getByRole("button", { name: `${studio.name} ${playlist.emptyCount}` }).click();
  await page.getByRole("button", { name: playlist.add, exact: true }).click();
  const result = await batch(page, [song.title], "PLAYLIST");
  expect((await playbackOf(admin, studio.studioId)).nowPlaying).toBeNull();
  const { page: member } = await listener(browser, baseURL, `공개${runId()}`, "m17-public");
  await clickDoor(member, { target: "public-studio:2" });
  await playing(member, result.added[0]!.queued.id);
  await expect(member.locator("[data-now-playing] [data-playlist-lane]")).toContainText(playlist.title);
  await leaveStudio(member);
  await admin.ok("DELETE", `/api/studios/${studio.studioId}/playlist/${result.added[0]!.queued.id}`);
});
