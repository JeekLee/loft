import { expect, test } from "./support/diagnostics";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { E2E_ADMIN_EMAIL } from "./admin-email";
import { devLogin, fetchViewer, uniqueEmail } from "./dev-login";
import { ApiSession } from "./live-client";
import { silentMp3 } from "./mp3";
import {
  closeOpened,
  enterPublic,
  leaveStudio,
  listener,
  outOfScope,
  type PlaybackDto,
  playing,
  PUBLIC,
  runId,
  sample,
  SYNC_MS,
  t,
  track,
  worstGap,
} from "./playback-page";
import { newPage, pageApi, rideTo } from "./world-page";

// Live (M5 P10): the 1F hall playlist (ruling R11) through the real server, and 소리 켜기 under Chromium's default
// autoplay policy. Playwright's trace snapshots evaluate in the page as a user gesture (CDP userGesture), which would
// unlock autoplay before the pill is pressed, so this file runs without tracing.
test.use({ trace: "off" });
test.afterEach(closeOpened);

test("1F hall playlist: heard on floor 1 outside rooms only; 소리 켜기 under the default autoplay policy", async ({
  browser,
  baseURL,
}) => {
  test.setTimeout(240_000);
  const run = runId();
  const admin = await ApiSession.admin();
  // Own the playlist for this scenario: interrupted runs must not make us follow an unrelated current item.
  const before = await admin.ok<PlaybackDto>("GET", "/api/admin/hall-playlist");
  for (const entry of new Map([...(before.nowPlaying ? [before.nowPlaying.item] : []), ...before.upcoming]
    .map((entry) => [entry.id, entry])).values()) {
    expect((await admin.call("DELETE", `/api/admin/hall-playlist/${entry.id}`)).status).toBe(204);
  }
  const title = `홀 곡 ${run}`;
  const upload = await admin.uploadMp3(silentMp3(90), "hall.mp3", title);

  // The admin adds it on /admin's "1층 플레이리스트" tab.
  const adminPage = track(await newPage(browser, baseURL));
  await devLogin(adminPage, E2E_ADMIN_EMAIL);
  await adminPage.goto("/admin");
  await adminPage.getByRole("tab", { name: ko.admin.tabs.hall }).click();
  await adminPage.getByRole("button", { name: t(ko.admin.hall.addLabel, { title }) }).click();
  await expect(adminPage.getByText(t(ko.admin.hall.added, { title }))).toBeVisible();
  const hall = await admin.ok<PlaybackDto>("GET", "/api/admin/hall-playlist");
  const ownItems = [...new Map([...(hall.nowPlaying ? [hall.nowPlaying.item] : []), ...hall.upcoming]
    .map((entry) => [entry.id, entry])).values()];
  expect(ownItems.map((entry) => entry.title)).toEqual([title]);
  const hallItem = ownItems.find((entry) => entry.title === title)?.id ?? "";
  expect(hallItem).not.toBe("");

  try {
    // H on floor 1 (outside every room) hears it, with the slim hall strip on the right panel.
    const { page: h } = await listener(browser, baseURL, `홀${run}`, "hall-h");
    await playing(h, hallItem);
    expect((await sample(h)).channel).toBe("hall");
    await expect(h.getByText(t(ko.playback.hall.label, { title }))).toBeVisible();

    // Q runs under Chromium's default autoplay policy (no --autoplay-policy flag), signed in and onboarded with no
    // gesture at all: the hall song is blocked, the one 소리 켜기 pill shows, one click plays it in sync.
    const strict = await browser.browserType().launch({
      args: ["--use-fake-ui-for-media-stream", "--use-fake-device-for-media-stream"],
    });
    try {
      const q = await (await strict.newContext({ baseURL })).newPage();
      await devLogin(q, uniqueEmail("hall-q"));
      await pageApi(q, "PUT", "/api/me/nickname", { name: `조용${run}` });
      await pageApi(q, "PUT", "/api/me/avatar", avatarManifest.default);
      expect((await fetchViewer(q)).onboarding).toBe("COMPLETE");
      // Playwright's own page calls (evaluate, locator checks) run as user gestures (CDP userGesture), so nothing
      // touches the page until the hall song had its chance to start; tracing is off for this file's scenario for the
      // same reason (its snapshotter evaluates in the page).
      // The engine reports the blocked start itself (dev console `[loft] playback_autoplay_blocked`, read from the
      // Node side: it is no user gesture), so the pill is checked only after the song had its chance to start.
      // Local budget: the report comes once the page booted, joined the hall and tried to start the song; measured
      // 0.53–0.58 s after goto (n=3 live runs on the host, M21 FINAL). 30 s = 2× the hermetic first-boot budget
      // (FIRST_BOOT_MS 15 s), since a live boot also waits on the real server's join and playback state.
      const blocked = q.waitForEvent("console", { predicate: (m) => m.text().includes("playback_autoplay_blocked"), timeout: 30_000 });
      await q.goto("/");
      await blocked;
      const pill = q.getByRole("button", { name: ko.voice.startAudio });
      await expect(pill).toBeVisible({ timeout: 15_000 });
      expect((await sample(q)).pos, "nothing plays before the click").toBeNull();
      await pill.click();
      await playing(q, hallItem);
      await expect(pill).toHaveCount(0);
      expect(await worstGap(h, q, 4), "the unlocked page joins the hall's position").toBeLessThanOrEqual(SYNC_MS);
    } finally {
      await strict.close();
    }

    // Inside public studio 1 the studio's own channel replaces the hall; back out on 1F the hall plays again.
    await enterPublic(h);
    await expect.poll(async () => (await sample(h)).channel).toBe(`studio:${PUBLIC}`);
    await expect.poll(async () => (await sample(h)).item).not.toBe(hallItem);
    await expect(h.getByText(t(ko.playback.hall.label, { title }))).toHaveCount(0);
    expect(await outOfScope(h), "no hall state inside the studio").toBe(0);
    await leaveStudio(h);
    await playing(h, hallItem);
    await expect(h.getByText(t(ko.playback.hall.label, { title }))).toBeVisible();

    // Floor 2 is quiet: no channel, nothing plays, no hall strip.
    await rideTo(h, 2);
    await expect.poll(async () => (await sample(h)).channel).toBeNull();
    await expect.poll(async () => (await sample(h)).pos).toBeNull();
    await expect(h.getByText(t(ko.playback.hall.label, { title }))).toHaveCount(0);
    expect(await outOfScope(h), "no hall state on floor 2").toBe(0);
  } finally {
    // Deleting the upload takes it off the playlist (UploadDeleted), so later scenarios find a quiet hall.
    expect((await admin.call("DELETE", `/api/uploads/${upload.id}`)).status).toBe(204);
  }
});
