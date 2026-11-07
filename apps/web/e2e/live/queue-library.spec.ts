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
    const track = await saved.json() as { title: string; trackId: string };
    await enterPublic(page);
    await page.getByRole("button", { name: ko.playback.queue.add }).click();
    const dialog = page.getByRole("dialog", { name: ko.playback.add.title });
    const row = (title: string) => dialog.locator("li").filter({ has: page.getByText(title, { exact: true }) });
    const add = (title: string) => row(title).getByRole("button", { name: ko.playback.add.bagAdd.replace("{{title}}", title) });
    await add(track.title).click();
    await expect(row(track.title).getByText(ko.playback.add.bagDone)).toBeVisible();
    await expect.poll(async () => {
      const response = await page.request.get(`/api/studios/${PUBLIC}/playback`);
      return (await response.json() as { nowPlaying: { item: { source: string; sourceRef: string } } | null }).nowPlaying?.item;
    }).toMatchObject({ source: "SOUNDCLOUD", sourceRef: track.trackId });
    await add(upload.title).click();
    await expect(row(upload.title).getByText(ko.playback.add.bagDone)).toBeVisible();
    await expect.poll(async () => (await playbackOf(admin, PUBLIC)).upcoming.map(item => item.title)).toContain(upload.title);
    await expect(dialog).toBeVisible();
    for (let i = 0; i < 4; i++) await queueUpload(page, PUBLIC, upload.id);
    await add(probe.title).click();
    await expect(row(probe.title).getByRole("alert")).toHaveText(ko.playback.error.queueFull);
    await expect(dialog).toBeVisible();
    expect((await playbackOf(admin, PUBLIC)).upcoming).toHaveLength(5);
  } finally { await clearPublic(admin, PUBLIC); }
});
