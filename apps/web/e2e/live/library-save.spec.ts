import { expect, test } from "@playwright/test";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { mockSoundCloud } from "../soundcloud";
import { ApiSession } from "./live-client";
import { clearPublic, closeOpened, enterPublic, listener, playing, PUBLIC, runId } from "./playback-page";
import { pageApi } from "./world-page";

const TRACK_URL = process.env.LOFT_E2E_SOUNDCLOUD_FAKE === "true" ? "https://soundcloud.com/loft-e2e/library-track" : "https://soundcloud.com/forss/flickermood";

test.afterEach(closeOpened);
test("saves a playing SoundCloud song into a newly created folder through the real library server", async ({ browser, baseURL }) => {
  test.setTimeout(120000);
  const admin = await ApiSession.admin();
  await clearPublic(admin, PUBLIC);
  try {
    const { page } = await listener(browser, baseURL, `담기${runId()}`, "library-save");
    // Reuse the playback Widget API fake; library and queue writes/reads remain real HTTP.
    await mockSoundCloud(page);
    await enterPublic(page);
    const response = await pageApi(page, "POST", `/api/studios/${PUBLIC}/queue`, { source: "SOUNDCLOUD", url: TRACK_URL, durationMs: 213000 });
    const queued = await response.json() as { id: string };
    await playing(page, queued.id);
    const displayedTitle = await page.locator("[data-now-playing] [data-soundcloud-card] p").first().innerText();
    await page.locator("[data-now-playing]").getByRole("button", { name: ko.librarySave.label }).click();
    const picker = page.getByRole("dialog", { name: ko.librarySave.pickTitle });
    await picker.getByRole("button", { name: ko.library.newFolder }).click();
    const folderName = `라이브 담기 ${runId()}`;
    await picker.getByLabel(ko.library.folderName).fill(folderName);
    await picker.getByRole("button", { name: ko.library.create, exact: true }).click();
    await expect(picker.getByRole("checkbox", { name: folderName, exact: true })).toBeChecked();
    await picker.getByRole("button", { name: ko.librarySave.save, exact: true }).click();
    await expect(picker).toHaveCount(0);
    await expect(page.getByText(`'${displayedTitle}'를 ${folderName}에 담았어요`, { exact: true })).toBeVisible();
    const libraryResponse = await page.request.get("/api/library");
    expect(libraryResponse.status()).toBe(200);
    const library = await libraryResponse.json() as { folders: { id: string; name: string }[]; items: { source: string; durationMs: number; folderIds: string[]; url: string }[] };
    const folder = library.folders.find(f => f.name === folderName);
    expect(folder).toBeDefined();
    expect(library.items).toHaveLength(1);
    expect(library.items[0]).toMatchObject({ source: "SOUNDCLOUD", durationMs: 213000, url: TRACK_URL, folderIds: [folder!.id] });
  } finally {
    await clearPublic(admin, PUBLIC);
  }
});
