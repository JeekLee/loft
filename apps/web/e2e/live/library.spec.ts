import { type Page } from "@playwright/test";
import { expect, test } from "./support/diagnostics";
import avatar from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import type { components } from "../../src/shared/api/http/schema";
type Library = components["schemas"]["Library"];
import { devLogin, uniqueEmail } from "./dev-login";
import { SOUNDCLOUD_REAL } from "./support/live-env";
import { pageApi } from "./world-page";
import { silentMp3 } from "./mp3";

// The fake provider's fixture track and short link (soundcloud-provider.ts); the default run uses it (support/live-env.ts).
test.skip(SOUNDCLOUD_REAL, "LOFT_E2E_SOUNDCLOUD_REAL=1: this scenario saves the fake provider's fixture track and short link");
const snapshot = async (page: Page): Promise<Library> => {
  const response = await page.request.get("/api/library"); expect(response.status()).toBe(200); return response.json() as Promise<Library>;
};
for (const width of [1920, 412]) test(`real library folders, link saves, memberships and upload storage at ${width}`, async ({ page }) => {
  test.setTimeout(120000);
  await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
  await page.addInitScript(() => {
    const Widget = Object.assign(() => ({ bind(event: string, cb: () => void) { if (event === "READY") setTimeout(cb, 10); }, unbind() {}, pause() {}, getCurrentSound(cb: (sound: object) => void) { cb({ policy: "ALLOW" }); }, getDuration(cb: (duration: number) => void) { cb(252000); } }), { Events: { READY: "READY", ERROR: "ERROR" } });
    Object.assign(window, { SC: { Widget } });
  });
  await page.route("https://w.soundcloud.com/**", route => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
  await devLogin(page, uniqueEmail(`library-${width}`));
  await pageApi(page, "PUT", "/api/me/nickname", { name: `가방${Math.random().toString(36).slice(2, 7)}` });
  await pageApi(page, "PUT", "/api/me/avatar", avatar.default);
  await page.goto("/#my-uploads");
  await expect(page.getByRole("dialog", { name: ko.inventory.title })).toBeVisible();
  const root = async () => {
    if (width > 767) await page.getByRole("treeitem", { name: /전체 곡/u }).click();
    else { const up = page.getByRole("button", { name: ko.library.up }); while (await up.isEnabled()) await up.click(); }
  };
  const selectFolder = async (name: string) => {
    if (width > 767) await page.getByRole("treeitem", { name: new RegExp(name, "u") }).click();
    else await page.locator(".library-drill .library-tree-label").filter({ hasText: name }).click();
  };
  const createFolder = async (name: string) => {
    await page.getByRole("button", { name: ko.library.newFolder, exact: true }).click();
    const dialog = page.getByRole("dialog", { name: ko.library.newFolder });
    await dialog.getByLabel(ko.library.folderName).fill(name);
    await dialog.getByRole("button", { name: ko.library.apply, exact: true }).click();
    await expect(dialog).toHaveCount(0);
  };
  const folderAction = async (name: string, action: string) => {
    await page.getByRole("button", { name: `${name} 더보기`, exact: true }).click();
    await page.getByRole("button", { name: action, exact: true }).click();
    return page.getByRole("dialog", { name: action, exact: true });
  };
  const songAction = async (title: string, action: string) => {
    if (width > 767) await page.locator(".bag-song-select").filter({ hasText: title }).click();
    else await page.getByRole("button", { name: `${title} 더보기`, exact: true }).click();
    await page.getByRole("button", { name: action, exact: true }).click();
  };
  const saveLink = async (input: string) => {
    await page.getByRole("button", { name: ko.library.add }).click();
    await page.getByRole("button", { name: ko.library.addLink, exact: true }).click();
    const dialog = page.getByRole("dialog", { name: ko.library.linkTitle });
    await dialog.getByRole("textbox").fill(input);
    const save = dialog.getByRole("button", { name: /가방에 담기/u });
    await expect(save).toBeEnabled(); await save.click(); await expect(dialog).toHaveCount(0);
  };
  await createFolder("작업용"); await selectFolder("작업용");
  await createFolder("로파이"); await selectFolder("로파이");
  let data = await snapshot(page);
  const parent = data.folders.find(f => f.name === "작업용")!, child = data.folders.find(f => f.name === "로파이")!;
  expect(child.parentId).toBe(parent.id);
  await saveLink("Listen to the library fixture https://on.soundcloud.com/library123");
  data = await snapshot(page); const saved = data.items[0]!;
  expect(saved.url).toBe("https://soundcloud.com/loft-e2e/library-track");
  expect(saved.title).toBe("Library fixture track"); expect(saved.folderIds).toEqual([child.id]);
  expect(saved.durationMs).toBe(252000); expect(saved.trackId).toBe("579996300");
  const membershipTime = saved.folderAddedAt[child.id];
  await root(); await createFolder("밤 산책"); await selectFolder("밤 산책");
  await saveLink("Listen on SoundCloud https://soundcloud.com/loft-e2e/library-track");
  await expect(page.getByText(ko.library.duplicate)).toBeVisible();
  data = await snapshot(page); const other = data.folders.find(f => f.name === "밤 산책")!;
  expect(data.items).toHaveLength(1); expect(data.items[0]!.id).toBe(saved.id);
  expect(data.items[0]!.folderIds.sort()).toEqual([child.id, other.id].sort());
  expect(data.items[0]!.folderAddedAt[child.id]).toBe(membershipTime);
  await songAction(saved.title, ko.library.organize);
  const organize = page.getByRole("dialog", { name: ko.library.organize });
  await organize.getByRole("checkbox", { name: "작업용", exact: true }).check();
  await organize.getByRole("button", { name: ko.library.apply, exact: true }).click(); await expect(organize).toHaveCount(0);
  expect((await snapshot(page)).items[0]!.folderIds).toContain(parent.id);
  await songAction(saved.title, ko.library.removeFromFolder);
  await expect.poll(async () => (await snapshot(page)).items[0]!.folderIds.includes(other.id)).toBe(false);
  await root(); if (width <= 767) await selectFolder("작업용");
  let dialog = await folderAction("로파이", ko.library.move);
  await dialog.getByLabel(ko.library.parent).selectOption(other.id);
  await dialog.getByRole("button", { name: ko.library.apply, exact: true }).click(); await expect(dialog).toHaveCount(0);
  await root(); if (width <= 767) await selectFolder("밤 산책");
  dialog = await folderAction("로파이", ko.library.rename);
  await dialog.getByLabel(ko.library.folderName).fill("집중"); await dialog.getByRole("button", { name: ko.library.apply, exact: true }).click(); await expect(dialog).toHaveCount(0);
  expect((await snapshot(page)).folders.find(f => f.id === child.id)).toMatchObject({ name: "집중", parentId: other.id });
  await root(); dialog = await folderAction("밤 산책", ko.library.deleteFolder);
  await expect(dialog.getByText(ko.library.folderDeleteConfirm)).toBeVisible();
  await dialog.getByRole("button", { name: ko.library.deleteFolder, exact: true }).click(); await expect(dialog).toHaveCount(0);
  data = await snapshot(page); expect(data.folders.map(f => f.id)).toEqual([parent.id]); expect(data.items[0]!.id).toBe(saved.id); expect(data.items[0]!.folderIds).toEqual([parent.id]);
  const before = await (await page.request.get("/api/me/uploads")).json() as { usedBytes: number };
  await selectFolder("작업용");
  await page.getByRole("button", { name: ko.library.add }).click(); await page.getByRole("button", { name: /mp3 올리기/u }).click();
  const upload = page.getByRole("form", { name: ko.upload.form.title });
  await upload.getByLabel(ko.upload.form.file, { exact: true }).setInputFiles({ name: "library.mp3", mimeType: "audio/mpeg", buffer: silentMp3(2) });
  await upload.getByLabel(ko.upload.form.songTitle, { exact: true }).fill("보관함 mp3");
  await upload.getByRole("button", { name: ko.upload.form.submit, exact: true }).click();
  await expect(page.getByRole("dialog", { name: ko.upload.open })).toHaveCount(0);
  data = await snapshot(page); const mp3 = data.items.find(i => i.source === "UPLOAD")!;
  expect(mp3.title).toBe("보관함 mp3"); expect(mp3.folderIds).toEqual([parent.id]);
  expect((await (await page.request.get("/api/me/uploads")).json() as { usedBytes: number }).usedBytes).toBeGreaterThan(before.usedBytes);
  await root(); await songAction(saved.title, ko.library.deleteItem);
  dialog = page.getByRole("dialog", { name: ko.library.deleteItem, exact: true });
  await dialog.getByRole("button", { name: ko.library.deleteItem, exact: true }).click();
  await expect.poll(async () => (await snapshot(page)).items.some(i => i.id === saved.id)).toBe(false);
  await songAction(mp3.title, ko.library.deleteItem); await page.getByRole("button", { name: ko.upload.delete.confirm, exact: true }).click();
  await expect.poll(async () => (await snapshot(page)).items.length).toBe(0);
  expect((await (await page.request.get("/api/me/uploads")).json() as { usedBytes: number }).usedBytes).toBe(before.usedBytes);
  dialog = await folderAction("작업용", ko.library.deleteFolder); await dialog.getByRole("button", { name: ko.library.deleteFolder, exact: true }).click();
  await expect.poll(async () => (await snapshot(page)).folders.length).toBe(0);
});
