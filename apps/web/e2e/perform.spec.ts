import { expect, test } from "@playwright/test";

import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// F9 ports use fakes until F5/F7/F8 merge; real production components, CSS, dialogs and binding.
test.skip(process.env.VITE_FEATURE_PERFORM !== "true", "F9 is opt-in until the M6 rollout");
test.use({ viewport: { width: 390, height: 844 } });
test("queue checkbox → calibration → turn notice → performer lyrics → audience talkback at phone width", async ({
  page,
}) => {
  await page.route("**/api/me/uploads", (route) =>
    route.fulfill({
      json: {
        items: [
          {
            id: "lrc",
            title: "Test song",
            durationMs: 60000,
            sizeBytes: 1000,
            lyricsKind: "LRC",
            hasCover: false,
          },
        ],
        usedBytes: 1000,
        limitBytes: 200000000,
      },
    }),
  );
  let posted: unknown;
  await page.route("**/api/studios/room/queue", async (route) => {
    posted = route.request().postDataJSON();
    await route.fulfill({ status: 201, json: { id: "song" } });
  });
  await page.route("**/api/playback/items/song/media", (route) =>
    route.fulfill({
      json: {
        audioUrl: "/test.mp3",
        coverUrl: null,
        lyricsKind: "LRC",
        lyrics: "[00:03]First line\n[00:05]Second line",
        expiresAt: new Date(Date.now() + 3600000).toISOString(),
      },
    }),
  );
  await page.goto("/e2e/fixtures/perform.html");
  await page.getByRole("tab", { name: ko.playback.add.uploadsTab }).click();
  await page.getByRole("checkbox").click();
  const calibration = page.getByRole("dialog", {
    name: ko.playback.add.perform,
  });
  await expect(calibration).toBeVisible();
  await calibration.getByRole("button", { name: ko.playback.add.submit }).click();
  await expect(page.getByRole("checkbox")).toBeChecked();
  await page
    .getByRole("button", {
      name: ko.playback.add.addUpload.replace("{{title}}", "Test song"),
    })
    .click();
  await expect.poll(() => posted).toEqual({ source: "UPLOAD", uploadId: "lrc", perform: true });
  await page.evaluate(() => (globalThis as unknown as { __performFixture: { next(): void } }).__performFixture.next());
  await expect(page.getByText(ko.perform.turn)).toBeVisible();
  await page.evaluate(() =>
    (globalThis as unknown as { __performFixture: { stage(): void } }).__performFixture.stage(),
  );
  await expect(page.getByRole("region", { name: ko.perform.lyrics.region })).toBeVisible();
  await expect(page.getByRole("switch")).toBeVisible();
  expect((await page.getByRole("switch").locator("..").boundingBox())!.height).toBeGreaterThanOrEqual(40);
  await page.evaluate(() =>
    (globalThis as unknown as { __performFixture: { stage(id: string): void } }).__performFixture.stage("other"),
  );
  const talkback = page.getByRole("button", {
    name: ko.perform.talkback.button,
  });
  await expect(talkback).toBeVisible();
  const box = (await talkback.boundingBox())!;
  expect(box.height).toBeGreaterThanOrEqual(40);
  await talkback.dispatchEvent("pointerdown", { button: 0 });
  await talkback.dispatchEvent("pointerup", { button: 0 });
  await expect
    .poll(() =>
      page.evaluate(() => (globalThis as unknown as { __performFixture: { sent: string[] } }).__performFixture.sent),
    )
    .toEqual(["talkbackHold", "talkbackHold"]);
  expect(await page.evaluate("document.documentElement.scrollWidth <= window.innerWidth")).toBe(true);
});
