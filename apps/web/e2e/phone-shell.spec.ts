import { Facing, StudioKind } from "@loft/protocol";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { fakeWorld, gotoFixture, gotoWorld, waitForMap, walkTo } from "./support";
import { devices, expect, test, type Page } from "./hermetic-fixtures";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

async function evidence(page: Page, name: string) {
  if (!process.env.LOFT_S5_EVIDENCE) return;
  await page.evaluate(() => new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))));
  await page.screenshot({ path: `${process.env.LOFT_S5_EVIDENCE}/${name}.png` });
}

async function shell(page: Page, scene = "hall") {
  await page.route("**/api/me", r => r.fulfill({ status: 401 }));
  await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
  await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/me/uploads", r => r.fulfill({ json: { items: [], usedBytes: 0, limitBytes: 209715200 } }));
  // Map, camera and own avatar on the shared first-boot budget (M21 F23) instead of an ad-hoc 15 s avatar poll.
  await gotoWorld(page, { url: `/e2e/fixtures/perform.html?shell=${scene}`, mapId: scene === "hall" ? "hall-1f" : "studio" });
}

test.use({ ...devices["Pixel 7"], deviceScaleFactor: 1 });

test.describe("phone review regressions", () => {
  test.use({ viewport: { width: 412, height: 915 } });
  test("Send tap submits the composer without revealing controls on blur", async ({ page }) => {
    await shell(page);
    await page.getByRole("button", { name: ko.world.bubble.open }).tap();
    const input = page.getByRole("textbox", { name: ko.world.bubble.label });
    await input.fill("테스트");
    await page.getByRole("button", { name: ko.world.bubble.send }).tap();
    await expect.poll(() => page.evaluate(() => (window as unknown as { __performFixture: { chats: string[] } }).__performFixture.chats)).toEqual(["테스트"]);
    await page.getByRole("button", { name: ko.world.bubble.open }).tap();
    await expect(input).toHaveValue("");
  });
  test("keyboard height resize preserves portrait and width rotation changes orientation", async ({ page }) => {
    await page.setViewportSize({ width: 375, height: 667 });
    await shell(page);
    await page.getByRole("button", { name: ko.world.bubble.open }).tap();
    const input = page.getByRole("textbox", { name: ko.world.bubble.label });
    await input.fill("한글 입력");
    await page.setViewportSize({ width: 375, height: 359 });
    await expect.poll(() => page.evaluate(() => innerHeight)).toBe(359);
    await page.evaluate(() => new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))));
    await expect(page.locator(".game-shell")).toHaveAttribute("data-phone", "portrait");
    await expect(input).toBeFocused();
    await expect(page.locator(".quick-bar-row")).toBeHidden();
    await evidence(page, "portrait-keyboard-resized");
    await page.setViewportSize({ width: 412, height: 915 });
    await page.setViewportSize({ width: 915, height: 412 });
    await expect(page.locator(".game-shell")).toHaveAttribute("data-phone", "landscape");
  });
  test("portaled queue Modal controls have phone touch targets", async ({ page }) => {
    await page.route("**/api/me", r => r.fulfill({ status: 401 }));
    await page.route("**/api/library", r => r.fulfill({ json: { folders: [], items: [{ id: "plain", source: "UPLOAD", uploadId: "plain", title: "밤의 연습", artist: null, durationMs: 8000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07" }], limits: { maxItems: 1000 } } }));
    const dialog = page.getByRole("dialog");
    // The queue Modal is this fixture's first screen: its cold boot gets the shared first-boot budget (M21 F23).
    await gotoFixture(page, "/e2e/fixtures/perform.html", { ready: dialog });
    const controls = dialog.locator("button, input:not([type=checkbox]):not([type=radio]), select");
    await expect.poll(() => controls.count()).toBeGreaterThanOrEqual(5);
    for (const control of await controls.all()) {
      const box = (await control.boundingBox())!;
      expect(box.height).toBeGreaterThanOrEqual(44);
      expect(box.width).toBeGreaterThanOrEqual(44);
    }
    await evidence(page, "portrait-queue-add-modal");
  });
  for (const width of [375, 412]) test(`compact HUD and consistent quick icons at ${width}`, async ({ page }) => {
    await page.setViewportSize({ width, height: 915 });
    await shell(page, "studio");
    await page.evaluate(() => (window as unknown as { __performFixture: { studioName(name: string): void } }).__performFixture.studioName("밤의 창가에서 함께 음악을 만드는 아주 긴 작업실"));
    await page.evaluate(() => document.fonts.ready);
    const hud = page.locator("[data-shell-hud]");
    expect((await hud.boundingBox())!.height).toBeLessThanOrEqual(68);
    const location = page.locator("[data-shell-location]");
    const spans = await location.locator("span").all();
    const boxes = await Promise.all(spans.map(span => span.boundingBox()));
    expect(new Set(boxes.map(box => box!.y)).size).toBe(1);
    for (const label of [ko.shell.emoteOpen, ko.world.bubble.open, ko.inventory.title]) {
      const icon = page.getByRole("button", { name: label, exact: true }).locator("svg");
      expect(await icon.boundingBox()).toMatchObject({ width: 24, height: 24 });
    }
    await evidence(page, `portrait-hud-long-${width}`);
  });
});

test.describe("Pixel 7 portrait", () => {
  test.use({ viewport: { width: 412, height: 915 } });
  test("mini bar, full sheet, back, keyboard and inventory", async ({ page }) => {
    await shell(page);
    const root = page.locator(".game-shell");
    await expect(root).toHaveAttribute("data-sheet-state", "collapsed");
    await evidence(page, "portrait-hall-mini-empty");
    await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    await expect(root).toHaveAttribute("data-sheet-state", "full");
    await expect(page.getByRole("dialog")).toHaveAttribute("aria-modal", "true");
    await expect(page.locator("main")).toHaveAttribute("inert");
    await expect(page.locator("[data-person-name]").first()).toBeInViewport();
    await evidence(page, "portrait-hall-sheet-full");
    await page.goBack();
    await expect(root).toHaveAttribute("data-sheet-state", "collapsed");
    await page.getByRole("button", { name: ko.world.bubble.open }).click();
    const input = page.getByRole("textbox", { name: ko.world.bubble.label });
    await expect(input).toBeFocused();
    await expect(page.locator(".quick-bar-row")).toBeHidden();
    await input.fill("한글 입력");
    await evidence(page, "portrait-bubble-keyboard");
    await input.press("Escape");
    await expect(page.locator(".quick-bar-row")).toBeVisible();
    await page.getByRole("button", { name: ko.inventory.title, exact: true }).click();
    const win = page.locator(".game-window");
    await expect(win).toBeVisible();
    const box = await win.boundingBox();
    expect(box).toMatchObject({ x: 0, y: 0, width: 412, height: 915 });
    await evidence(page, "portrait-inventory");
    await expect(page.locator(".bag-list")).toBeVisible();
    await expect(page.locator(".bag-folders")).toHaveCount(0);
    await page.setViewportSize({ width: 375, height: 915 });
    await expect(page.locator(".bag-list")).toBeVisible();
    expect(await page.locator(".bag-library").evaluate(element => element.scrollWidth <= element.clientWidth)).toBe(true);
    await page.goBack();
    await expect(win).toHaveCount(0);
  });
  test("studio queue and defensive perform gate keep listening without publishing", async ({ page }) => {
    await shell(page, "studio");
    await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    await expect(page.getByRole("tab", { name: /큐/ })).toBeVisible();
    await evidence(page, "portrait-studio-queue");
    await page.getByRole("tab", { name: /사람/ }).click();
    await evidence(page, "portrait-studio-people-away");
    await page.evaluate(() => (window as unknown as { __performFixture: { stage(): void } }).__performFixture.stage());
    await expect(page.getByText(ko.perform.phoneOnly)).toBeVisible();
    await evidence(page, "portrait-perform-assigned-on-phone");
    expect(await page.evaluate(() => (window as unknown as { __performFixture: { transport(): { published: number } } }).__performFixture.transport().published)).toBe(0);
  });
  test("perform button explains PC-only while normal upload queueing works", async ({ page }) => {
    await page.route("**/api/me", r => r.fulfill({ status: 401 }));
    await page.route("**/api/me/uploads", r => r.fulfill({ json: { items: [{ id: "plain", title: "밤의 연습", durationMs: 8000, sizeBytes: 1000, hasCover: false }], usedBytes: 1000, limitBytes: 209715200 } }));
    let posted: unknown;
    await page.route("**/api/library/items/enqueue-batch", r => { posted = r.request().postDataJSON(); return r.fulfill({ json: { added: [{ itemId: "plain" }], skipped: [] } }); });
    await page.route("**/api/library", r => r.fulfill({ json: { folders: [], items: [{ id: "plain", source: "UPLOAD", uploadId: "plain", title: "밤의 연습", artist: null, durationMs: 8000, artworkUrl: null, hasCover: false, playable: true, folderIds: [], folderAddedAt: {}, addedAt: "2026-11-07" }], limits: { maxItems: 1000 } } }));
    await gotoFixture(page, "/e2e/fixtures/perform.html");
    await page.getByRole("tab", { name: ko.playback.add.bagTab }).click();
    await expect(page.getByRole("button", { name: ko.playback.multiAdd.perform })).toBeDisabled();
    await expect(page.getByText(ko.perform.phoneOnly)).toBeVisible();
    const row = page.getByRole("list", { name: ko.library.songs }).locator("li").first();
    const title = row.locator("[data-upload-title]");
    expect((await title.boundingBox())!.width / (await row.boundingBox())!.width).toBeGreaterThanOrEqual(0.6);
    const notice = row.getByText(ko.perform.phoneOnly);
    expect((await notice.boundingBox())!.y).toBeGreaterThan((await row.getByRole("checkbox").boundingBox())!.y);
    await evidence(page, "portrait-perform-pc-only");
    await page.getByRole("checkbox", { name: "밤의 연습" }).check();
    await page.getByRole("button", { name: "1곡 넣기" }).click();
    await expect.poll(() => posted).toEqual({ studioId: "room", target: "QUEUE", itemIds: ["plain"] });
  });

});

test.describe("phone landscape", () => {
  test.use({ viewport: { width: 915, height: 412 } });
  for (const scene of ["hall", "studio"]) test(`uses a full sheet with touch-sized controls in ${scene}`, async ({ page }) => {
    await shell(page, scene);
    await evidence(page, `landscape-${scene}-mini`);
    await expect(page.locator(".game-shell")).toHaveAttribute("data-phone", "landscape");
    await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    const drawer = (await page.locator("[data-shell-panel]").boundingBox())!;
    expect(drawer.width).toBe(915);
    expect(drawer.x).toBe(0);
    const quick = (await page.locator(".quick-bar").boundingBox())!;
    expect(quick.y + quick.height).toBeLessThanOrEqual(412);
    await evidence(page, `landscape-${scene}-full`);
    await page.getByRole("button", { name: ko.shell.panelClose }).click();
    await expect(page.locator(".game-shell")).toHaveAttribute("data-sheet-state", "collapsed");
  });
});

test.describe("real phone route and map input", () => {
  test.use({ viewport: { width: 412, height: 915 } });
  test("enters hall, settings fills screen, collapsed bar permits map taps, HUD does not move, enters studio", async ({ page }) => {
    await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default, onboarding: "COMPLETE" } }));
    await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
    await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null } }));
    const studio = { studioId: "room", name: "공개 작업실 1", floorId: "1", slot: 1, kind: StudioKind.PUBLIC, ownerUserId: "", locked: false };
    // Current server state: a resync (`requestSnapshot`) or rejoin answers with where the client last moved, never
    // the initial position (fakeWorld). Entering the studio stays scenario-specific.
    const person = { userId: "me", displayName: "루나", tag: "1234", x: 144, y: 144, facing: Facing.DOWN, appearance: avatarManifest.default };
    let inStudio = false;
    const snapshot = () => ({ seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: inStudio ? "studio" : "hall-1f" }, studio: inStudio ? studio : undefined, presences: [{ ...person }] });
    const world = await fakeWorld(page, {
      snapshot,
      scope: value => value.studio ? { worldId: "loft", studioId: "room" } : { worldId: "loft", floorId: "1" },
      onClient: (message, socket) => {
        if (message.body.case === "move") Object.assign(person, { x: message.body.value.x, y: message.body.value.y });
        if (message.body.case === "enterStudio") {
          inStudio = true;
          Object.assign(person, { x: 208, y: 200 });
          socket.send({ scope: { worldId: "loft", studioId: "room" }, body: { case: "studioEntered", value: { studio, snapshot: snapshot() } } });
        }
      },
    });
    const moves = () => world.cases().filter(c => c === "move").length;
    await gotoWorld(page, { mapId: "hall-1f" });
    await expect(page.locator("canvas")).toBeVisible();
    await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?: () => { avatars: unknown[] } } }).__LOFT_E2E__?.mapView?.()?.avatars.length ?? 0)).toBe(1);
    await page.getByRole("link", { name: ko.settingsWindow.title }).click();
    await expect(page.locator(".game-window")).toBeVisible();
    expect(await page.locator(".game-window").boundingBox()).toMatchObject({ x: 0, y: 0, width: 412, height: 915 });
    await evidence(page, "portrait-settings");
    await page.getByRole("button", { name: ko.common.close, exact: true }).click();
    await expect(page.locator(".game-window")).toHaveCount(0);
    await walkTo(page, { x: 176, y: 144 }, { arrive: { x: 176, y: 144 } });
    await expect.poll(moves).toBeGreaterThan(0);
    await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapView(): { avatars: { x: number }[] } } }).__LOFT_E2E__.mapView().avatars[0]!.x)).toBe(176);
    await page.locator("[data-shell-hud] [data-display-name]").tap();
    await page.locator("[data-shell-location]").tap();
    await page.getByRole("button", { name: ko.shell.emoteOpen }).tap();
    expect(await page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapView(): { avatars: { x: number }[] } } }).__LOFT_E2E__.mapView().avatars[0]!.x)).toBe(176);
    await page.keyboard.press("Escape");
    // Tapping the studio door walks there and opens it; the studio map replaces the hall.
    await walkTo(page, { x: 112, y: 112 });
    await waitForMap(page, "studio");
    await expect(page.getByText("공개 작업실 1", { exact: true }).first()).toBeVisible();
    await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    await expect(page.getByRole("tab", { name: /큐/ })).toBeVisible();
  });
});

test.describe("desktop layout contract", () => {
  test.use({ isMobile: false, hasTouch: false });
  for (const [width, height] of [[1920, 1080], [1366, 768]]) test(`unchanged shell geometry at ${width}`, async ({ page }) => {
    await page.setViewportSize({ width: width!, height: height! });
    await shell(page, "studio");
    await expect(page.locator(".game-shell")).not.toHaveAttribute("data-phone");
    await expect.poll(async () => (await page.locator("[data-shell-panel]").boundingBox())?.width).toBe(384);
    expect(await page.locator("[data-shell-panel]").boundingBox()).toMatchObject({ x: width! - 396, y: 128, width: 384, height: height! - 152 });
    expect(await page.locator("[data-shell-summary]").boundingBox()).toMatchObject({ x: width! - 396, y: 80, width: 384, height: 50 });
    const hud = (await page.locator("[data-shell-hud]").boundingBox())!;
    expect(hud.x).toBe(12); expect(hud.y).toBe(12);
    expect(await page.locator(".quick-bar").getAttribute("data-phone-quick")).toBeNull();
    await evidence(page, `desktop-${width}`);
  });
});
