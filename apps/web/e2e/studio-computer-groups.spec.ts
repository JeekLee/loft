import { selectComputerTab } from "./computer-navigation";
import { StudioKind } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { fakeWorld, gotoWorld, waitForPrompt } from "./support";
async function start(page: Page, owner: boolean, publicStudio = false, deleted = false) {
  const studio = { id: publicStudio ? "public-1" : "studio-1", name: publicStudio ? "공개 작업실 1" : "달빛 믹스룸", floor: publicStudio ? 1 : 2, slot: publicStudio ? 1 : 3, locked: !publicStudio, intro: "", design: "default", plateColor: null, doorIntro: "", doorPhotoVersion: 0 };
  let push = () => {};
  await page.route("**/api/studios/*/playlist", (route) => route.fulfill({ json: { studioId: studio.id, items: [], max: 50, nowPlayingItemId: null } }));
  await page.route("**/api/me/studio/announcements", (route) => route.fulfill({ json: { items: [], ended: [] } }));
  await page.route("**/api/me/studio/regulars", (route) => route.fulfill({ json: { regulars: [], max: 50 } }));
  await page.route("**/api/me", (route) => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default } }));
  await page.route("**/api/voice/token", (route) => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: owner ? studio : null, application: null } }));
  await page.route("**/api/studios/*/playback", (route) => route.fulfill({ json: { channelId: `studio:${studio.id}`, version: 1, nowPlaying: null, upcoming: [], listenerDelayMs: 800 } }));
  await page.route("**/api/studios/*", (route) => route.fulfill({ json: { ...studio, kind: publicStudio ? "PUBLIC" : "ALLOCATED", floorNumber: studio.floor, owner: publicStudio ? null : { name: deleted ? null : "루나", tag: deleted ? null : "1234" } } }));
  await page.route("**/api/me/studio/name", async (route) => { studio.name = (route.request().postDataJSON() as { name: string }).name; await route.fulfill({ json: studio }); push(); });
  await page.route("**/api/me/studio/lock", async (route) => { studio.locked = route.request().method() !== "DELETE"; await route.fulfill({ status: 204 }); push(); });
  let seq = 1n;
  const room = () => ({ studioId: studio.id, name: studio.name, ownerUserId: owner ? "me" : "other", kind: publicStudio ? StudioKind.PUBLIC : StudioKind.ALLOCATED, locked: studio.locked, floorId: String(studio.floor), slot: studio.slot });
  const scope = { worldId: "loft", studioId: studio.id };
  // Snapshots (join and resync) carry the current seq and room, so a reconnect never rolls a rename/lock back.
  const world = await fakeWorld(page, {
    scope: () => scope,
    snapshot: () => ({ seq, selfUserId: "me", floor: { floorId: String(studio.floor), number: studio.floor, mapId: "studio" }, studio: room(), presences: ["루나", "솔", "가람"].map((name, i) => ({ userId: i === 0 ? "me" : `guest${i}`, displayName: name, tag: "1234", appearance: avatar.default, x: 126 + i * 32, y: 80, facing: 1 })) }),
  });
  push = () => world.send({ seq: ++seq, scope, body: { case: "studioUpdated", value: { studio: room() } } });
  await gotoWorld(page, { mapId: "studio" });
  await waitForPrompt(page, ko.world.map.computerPrompt);
  await page.keyboard.press("e");
}
for (const width of [1920, 412, 360]) {
  test(`grouped computer mock ${width}`, async ({ page }, testInfo) => {
    await page.setViewportSize({ width, height: width === 1920 ? 1080 : 915 });
    await start(page, true);
    const dialog = page.getByRole("dialog", { name: ko.computer.manageTitle });
    await expect(dialog.getByRole("slider")).toBeVisible();
    await page.evaluate(() => document.fonts.ready);
    const capture = async (name: string) => {
      await page.screenshot({ path: `${process.env.LOFT_T1_MOCK_DIR ?? testInfo.outputDir}/${name}-${width}.png` });
      expect(await dialog.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true);
      if (width < 768) {
        for (const row of await dialog.locator(".game-window-categories, .game-window-tabs").all()) {
          expect(await row.evaluate(el => el.scrollWidth <= el.clientWidth)).toBe(true);
          for (const button of await row.locator("button").all()) expect((await button.boundingBox())!.height).toBeGreaterThanOrEqual(44);
        }
      }
    };
    await capture("studio-basic");
    if (width < 768) await dialog.getByRole("button", { name: ko.management.groups.music, exact: true }).click();
    else await dialog.getByRole("tab", { name: ko.management.tabs.playlist, exact: true }).click();
    await expect(dialog.getByText(ko.studioPlaylist.lead)).toBeVisible();
    await capture("music-playlist");
    if (width < 768) await dialog.getByRole("button", { name: ko.management.groups.people, exact: true }).click();
    else await dialog.getByRole("tab", { name: ko.management.tabs.regulars, exact: true }).click();
    await expect(dialog.getByLabel(ko.management.regulars.label)).toBeVisible();
    await capture("people-regulars");
    await selectComputerTab(dialog, "announcements");
    await expect(dialog.getByRole("tab", { name: ko.management.tabs.announcements, exact: true })).toHaveAttribute("aria-selected", "true");
    await expect(dialog.getByRole("tab", { name: ko.management.tabs.gatherings, exact: true })).toBeVisible();
    if (width < 768) await expect(dialog.getByRole("button", { name: ko.management.groups.inform, exact: true })).toHaveAttribute("aria-pressed", "true");
    else await expect(dialog.getByText(ko.management.groups.inform, { exact: true })).toBeVisible();
    await expect(dialog.getByText(ko.studioAnnouncement.empty, { exact: true })).toBeVisible();
    await expect(dialog.getByRole("button", { name: ko.studioAnnouncement.create, exact: true })).toBeVisible();
    await capture("announcements");
    if (width < 768) {
      await dialog.getByRole("button", { name: ko.management.groups.studio, exact: true }).click();
      await dialog.getByRole("tab", { name: ko.management.tabs.door, exact: true }).click();
      await dialog.getByRole("button", { name: ko.management.groups.people, exact: true }).click();
      await page.keyboard.press("Escape");
      await expect(dialog).toHaveCount(0);
      await page.keyboard.press("e");
      await expect(dialog.getByRole("tab", { name: ko.management.tabs.regulars, exact: true })).toHaveAttribute("aria-selected", "true");
      await dialog.getByRole("button", { name: ko.management.groups.studio, exact: true }).click();
      await expect(dialog.getByRole("tab", { name: ko.management.tabs.door, exact: true })).toHaveAttribute("aria-selected", "true");
      const door = dialog.getByRole("tab", { name: ko.management.tabs.door, exact: true });
      await door.focus();
      await page.keyboard.press("ArrowRight");
      await expect(dialog.getByRole("tab", { name: ko.management.tabs.basic, exact: true })).toBeFocused();
    }
  });
}
