import { expect, test } from "./support/diagnostics";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { ApiSession, approveByName, revokeAllNamed } from "./live-client";
import { silentMp3 } from "./mp3";
import {
  clearPublic,
  closeOpened,
  DRIFT_MS,
  enterPublic,
  gap,
  type Media,
  leaveStudio,
  listener,
  onFailureServerPlayback,
  clientEvents,
  outOfScope,
  playbackOf,
  type PlaybackDto,
  playing,
  PREFIX,
  PUBLIC,
  queueUpload,
  runId,
  sample,
  SYNC_MS,
  t,
  type Upload,
  uploadFrom,
  worstGap,
} from "./playback-page";
import { openUploads } from "./support/settings";
import { clickDoor, mapView, pageApi, rideTo } from "./world-page";

// Live (M5 P10): queue and synced playback through the real server — the playback BC's timeline, the world's audience
// copy, the realtime pushes — and real Chromium `<audio>` elements playing generated (silent) mp3s from the local
// object store (helpers and the sampling method in playback-page.ts). The 1F hall is playback-hall.spec.ts.

test.afterEach(closeOpened);

test.afterAll(async () => {
  const admin = await ApiSession.admin();
  await clearPublic(admin, PUBLIC);
  await revokeAllNamed(admin, PREFIX);
});

test("public studio: same position, a late comer, drift correction, skip, and the next song after everyone left", async ({
  browser,
  baseURL,
}) => {
  test.setTimeout(300_000);
  const run = runId();
  const admin = await ApiSession.admin();
  await clearPublic(admin, PUBLIC);
  onFailureServerPlayback(admin, PUBLIC);

  const { page: a } = await listener(browser, baseURL, `첫곡${run}`, "play-a");
  const { page: b } = await listener(browser, baseURL, `둘곡${run}`, "play-b");

  // A uploads the first song in the settings' "내 업로드" with the real browser (a real multipart body).
  const first = `첫 곡 ${run}`;
  await openUploads(a);
  await a.getByRole("button", { name: ko.library.add, exact: true }).click();
  await a.getByRole("button", { name: /^mp3 올리기/u }).click();
  const form = a.getByRole("form", { name: ko.upload.form.title });
  await form.getByLabel(ko.upload.form.file).setInputFiles({ name: "first.mp3", mimeType: "audio/mpeg", buffer: silentMp3(60) });
  await form.getByLabel(ko.upload.form.songTitle).fill(first);
  await form.getByRole("button", { name: ko.upload.form.submit }).click();
  await expect(a.getByText(t(ko.upload.form.done, { title: first }))).toBeVisible({ timeout: 15_000 });
  await expect(a.getByRole("region", { name: ko.library.songs }).getByText(first, { exact: true })).toBeVisible();
  const second = await uploadFrom(a, `둘째 곡 ${run}`, 60);
  const third = await uploadFrom(a, `셋째 곡 ${run}`, 40);
  await a.goto("/");
  await expect(a.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open", { timeout: 15_000 });

  // A and B go into public studio 1. A adds the first song from the panel's add dialog ("내 업로드" tab).
  await enterPublic(a);
  await enterPublic(b);
  await expect(a.getByText(ko.playback.nowPlaying.empty).first()).toBeVisible();
  await a.getByRole("button", { name: ko.playback.queue.add }).click();
  const dialog = a.getByRole("dialog", { name: ko.playback.add.title });
  await dialog.getByRole("tab", { name: ko.playback.add.bagTab }).click();
  await dialog.getByRole("checkbox", { name: first, exact: true }).check();
  const added = a.waitForResponse(response => response.url().endsWith("/api/library/items/enqueue-batch") && response.request().method() === "POST");
  await dialog.getByRole("button", { name: t(ko.playback.multiAdd.submit, { count: 1 }), exact: true }).click();
  expect((await added).status()).toBe(200);
  await expect(dialog).toHaveCount(0);
  const item1 = (await playbackOf(admin, PUBLIC)).nowPlaying?.item;
  expect(item1?.title).toBe(first);
  const item2 = await queueUpload(a, PUBLIC, second.id);
  const item3 = await queueUpload(a, PUBLIC, third.id);

  // Both play the first song at the same position (≤ 150 ms), sampled several times.
  await playing(a, item1?.id ?? "");
  await playing(b, item1?.id ?? "");
  expect(await worstGap(a, b), "A and B hear the same position").toBeLessThanOrEqual(SYNC_MS);

  // C comes in a few seconds into the song: it starts mid-song at the same position.
  const { page: c } = await listener(browser, baseURL, `셋곡${run}`, "play-c");
  await enterPublic(c);
  await playing(c, item1?.id ?? "");
  const lateComerGap = await worstGap(a, c);
  console.log(`late-comer worst gap: ${lateComerGap.toFixed(6)} ms`);
  expect(lateComerGap, "the late comer hears the same position").toBeLessThanOrEqual(SYNC_MS);

  // Drift: B's <audio> jumps 2 s ahead; the drift check (1 s, threshold 200 ms) brings it back within 3 s. The
  // correction can come before any sample of the jump, so the page reports it: the shift happened (currentTime
  // before/after) and the engine logged a +2 s correction, at the latest 3 s after the push.
  const push = await b.evaluate(() => {
    const moved: number[] = [];
    for (const el of (globalThis as unknown as { __e2eMedia: Set<Media> }).__e2eMedia) {
      if (el.paused) continue;
      const before = el.currentTime;
      el.currentTime = before + 2;
      moved.push(el.currentTime - before);
    }
    return { moved, at: Date.now() };
  });
  expect(push.moved, "B's playing <audio> moved 2 s").toEqual([2]);
  const correction = async () =>
    (await clientEvents(b, "playback_drift_corrected")).find((e) => e.at >= push.at && Number(e.data?.errorMs) > 1500) ?? null;
  await expect.poll(correction, { message: "the engine corrected +2 s", timeout: 3000, intervals: [100] }).not.toBeNull();
  const recoveredMs = ((await correction())?.at ?? Infinity) - push.at;
  expect(recoveredMs).toBeLessThanOrEqual(3000);
  console.log(`drift: +2000 ms corrected after ${recoveredMs} ms`);
  expect(await gap(a, b), "B is back within 200 ms").toBeLessThanOrEqual(DRIFT_MS);
  expect(await worstGap(a, b, 3), "B stays in sync after the correction").toBeLessThanOrEqual(SYNC_MS);

  // A (the adder) skips: all three move to the second song, in sync.
  await a.getByRole("button", { name: t(ko.playback.nowPlaying.skipLabel, { title: first }) }).click();
  for (const page of [a, b, c]) await playing(page, item2.id);
  expect(await worstGap(a, b), "after the skip").toBeLessThanOrEqual(SYNC_MS);
  expect(await worstGap(a, c, 3), "after the skip (C)").toBeLessThanOrEqual(SYNC_MS);

  // Everyone leaves: the second song counts as played. The next one in starts the third song from its beginning.
  for (const page of [a, b, c]) await leaveStudio(page);
  for (const page of [a, b, c]) await expect.poll(async () => (await sample(page)).item).not.toBe(item2.id);
  await expect.poll(async () => (await playbackOf(admin, PUBLIC)).nowPlaying, { timeout: 10_000 }).toBeNull();
  expect((await playbackOf(admin, PUBLIC)).upcoming.map((i) => i.id)).toEqual([item3.id]);
  await enterPublic(b);
  await playing(b, item3.id);
  const restarted = await sample(b);
  expect(restarted.pos ?? Infinity, "from the beginning").toBeLessThan(5000);
  await enterPublic(a);
  await playing(a, item3.id);
  expect(await worstGap(a, b), "re-entered, in sync").toBeLessThanOrEqual(SYNC_MS);

  for (const page of [a, b, c]) expect(await outOfScope(page), "no PlaybackState outside the page's channel").toBe(0);
  await leaveStudio(a);
  await leaveStudio(b);
  await clearPublic(admin, PUBLIC);
});

test("allocated studio: revoking it empties its queue", async ({ browser, baseURL }) => {
  test.setTimeout(180_000);
  const run = runId();
  const admin = await ApiSession.admin();
  const { page: o } = await listener(browser, baseURL, `분양${run}`, "owner-p");
  const name = `${PREFIX}${run} 음악방`;
  await pageApi(o, "POST", "/api/studio-applications", { name, intro: "" });
  const studio = await approveByName(admin, name);
  const song = await uploadFrom(o, `분양 곡 ${run}`, 60);
  const later = await uploadFrom(o, `분양 다음 곡 ${run}`, 60);

  await rideTo(o, studio.floor);
  await clickDoor(o, { slot: studio.slot });
  await expect.poll(async () => (await mapView(o))?.mapId, { timeout: 15_000 }).toBe("studio");
  const item = await queueUpload(o, studio.studioId, song.id);
  await queueUpload(o, studio.studioId, later.id);
  await playing(o, item.id);
  expect((await sample(o)).channel).toBe(`studio:${studio.studioId}`);
  const before = await o.request.get(`/api/studios/${studio.studioId}/playback`);
  expect(((await before.json()) as PlaybackDto).upcoming).toHaveLength(1);

  // The admin revokes it: the owner is put out at the door, the music stops, the studio's queue is gone.
  await admin.ok("POST", `/api/admin/studios/${studio.studioId}/revoke`, { reason: "e2e 재생 회수" });
  await expect.poll(async () => (await mapView(o))?.mapId, { timeout: 15_000 }).toBe("floor-template");
  await expect.poll(async () => (await sample(o)).channel).toBeNull();
  await expect.poll(async () => (await sample(o)).pos).toBeNull();
  const after = await admin.call("GET", `/api/studios/${studio.studioId}/playback`);
  expect(after.status, "the revoked studio has no channel").toBe(404);
  expect(((await after.json()) as { code: string }).code).toBe("PLY-010");
  // Only the queue went: the owner's uploads stay in the library.
  const mine = await o.request.get("/api/me/uploads");
  expect(((await mine.json()) as { items: Upload[] }).items.map((u) => u.id)).toEqual(expect.arrayContaining([song.id, later.id]));
});
