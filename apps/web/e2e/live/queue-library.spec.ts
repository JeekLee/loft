import { expect, test } from "@playwright/test";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { ApiSession } from "./live-client";
import { clearPublic, closeOpened, enterPublic, listener, playbackOf, PUBLIC, queueUpload, runId, uploadFrom } from "./playback-page";
import { pageApi } from "./world-page";

const TRACK_URL = process.env.LOFT_E2E_SOUNDCLOUD_FAKE === "true" ? "https://soundcloud.com/loft-e2e/library-track" : "https://soundcloud.com/forss/flickermood";

test.afterEach(closeOpened);
test("bag SoundCloud and mp3 enqueue persist in the real queue; queue-full stays inline", async ({ browser, baseURL }) => {
  test.setTimeout(180000);
  const admin = await ApiSession.admin();
  await clearPublic(admin, PUBLIC);
  const run = runId();
  const { page } = await listener(browser, baseURL, `가방${run}`, "bag-queue");
  try {
    const upload = await uploadFrom(page, `가방 mp3 ${run}`, 120);
    const probe = await uploadFrom(page, `한도 확인 ${run}`, 120);
    const saved = await pageApi(page, "POST", "/api/library/items/soundcloud", { url: TRACK_URL, durationMs: 252000, folderIds: [] });
    expect([200, 201]).toContain(saved.status());
    const track = await saved.json() as { id: string; title: string; trackId: string };
    await enterPublic(page);
    await page.getByRole("button", { name: ko.playback.queue.add }).click();
    const dialog = page.getByRole("dialog", { name: ko.playback.add.title });
    const row = (title: string) => dialog.locator("li").filter({ has: page.getByText(title, { exact: true }) });
    const add = async (title: string) => {
      if (!await dialog.isVisible()) await page.getByRole("button", { name: ko.playback.queue.add }).click();
      await row(title).getByRole("checkbox", { name: title, exact: true }).check();
      const response = page.waitForResponse(response => response.url().endsWith("/api/library/items/enqueue-batch") && response.request().method() === "POST");
      await dialog.getByRole("button", { name: ko.playback.multiAdd.submit.replace("{{count}}", "1"), exact: true }).click();
      const result = await response;
      expect(result.status()).toBe(200);
      expect(result.request().postDataJSON()).toMatchObject({ studioId: PUBLIC, target: "QUEUE" });
      return result.json();
    };
    const first = await add(track.title);
    expect(first.added).toMatchObject([{ itemId: track.id, queued: { source: "SOUNDCLOUD", sourceRef: track.trackId, perform: false } }]);
    await expect(dialog).not.toBeVisible();
    await expect.poll(async () => {
      const response = await page.request.get(`/api/studios/${PUBLIC}/playback`);
      return (await response.json() as { nowPlaying: { item: { source: string; sourceRef: string } } | null }).nowPlaying?.item;
    }).toMatchObject({ source: "SOUNDCLOUD", sourceRef: track.trackId });
    const second = await add(upload.title);
    expect(second.added).toMatchObject([{ queued: { source: "UPLOAD", sourceRef: upload.id, perform: false } }]);
    await expect(dialog).not.toBeVisible();
    await expect.poll(async () => (await playbackOf(admin, PUBLIC)).upcoming.map(item => item.title)).toContain(upload.title);
    for (let i = 0; i < 4; i++) await queueUpload(page, PUBLIC, upload.id);
    const full = await add(probe.title);
    expect(full.added).toEqual([]);
    expect(full.skipped).toMatchObject([{ reason: "QUEUE_FULL", code: "PLY-004" }]);
    await expect(dialog.getByText(ko.playback.multiAdd.partialCap.replace("{{count}}", "0"))).toBeVisible();
    await expect(dialog).toBeVisible();
    expect((await playbackOf(admin, PUBLIC)).upcoming).toHaveLength(5);
  } finally { await clearPublic(admin, PUBLIC); }
});
