import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, StudioKind, toBinary } from "@loft/protocol";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { answerPing } from "./pong";
import { clickVisibleMap } from "./shell";
import { devices, expect, test, type Page } from "@playwright/test";
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

async function evidence(page: Page, name: string) {
  if (!process.env.LOFT_S5_EVIDENCE) return;
  const state = await page.locator(".game-shell").getAttribute("data-sheet-state");
  if (state === "half" && await page.locator("[data-shell-panel]").isVisible()) await expect.poll(() => page.evaluate(() => {
    const hook = (window as unknown as { __LOFT_E2E__?: { mapToClient(x: number, y: number): { x: number; y: number }; mapView(): { camera: { zoom: number; viewport: { y: number; height: number } }; avatars: { x: number; y: number }[] } } }).__LOFT_E2E__;
    const view = hook?.mapView(), avatar = view?.avatars[0];
    if (!view || !avatar || !hook) return false;
    const foot = hook.mapToClient(avatar.x, avatar.y), r = view.camera.viewport;
    return foot.y <= r.y + r.height && foot.y - 38 * view.camera.zoom >= r.y;
  }), { timeout: 15000 }).toBe(true);
  await page.evaluate(() => new Promise<void>(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))));
  await page.screenshot({ path: `${process.env.LOFT_S5_EVIDENCE}/${name}.png` });
}

async function shell(page: Page, scene = "hall") {
  await page.route("**/api/me", r => r.fulfill({ status: 401 }));
  await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
  await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/me/uploads", r => r.fulfill({ json: { items: [], usedBytes: 0, limitBytes: 209715200 } }));
  await page.goto(`/e2e/fixtures/perform.html?shell=${scene}`);
  await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?: () => { avatars: unknown[] } } }).__LOFT_E2E__?.mapView?.()?.avatars.length ?? 0), { timeout: 15000 }).toBeGreaterThan(0);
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
    await page.goto("/e2e/fixtures/perform.html");
    const dialog = page.getByRole("dialog");
    await expect(dialog).toBeVisible();
    const controls = dialog.locator("button, input:not([type=checkbox]):not([type=radio]), select");
    expect(await controls.count()).toBeGreaterThanOrEqual(5);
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
  test("peek, nonmodal half, modal full, back, keyboard and inventory", async ({ page }) => {
    await shell(page);
    const root = page.locator(".game-shell");
    await expect(root).toHaveAttribute("data-sheet-state", "peek");
    await evidence(page, "portrait-hall-sheet-peek");
    await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    await expect(root).toHaveAttribute("data-sheet-state", "half");
    await expect(page.locator("main")).not.toHaveAttribute("inert");
    await expect(page.locator(".quick-bar")).toBeVisible();
    await evidence(page, "portrait-hall-sheet-half");
    await page.getByRole("button", { name: ko.shell.panelExpand }).click();
    await expect(page.getByRole("dialog")).toHaveAttribute("aria-modal", "true");
    await expect(page.locator("main")).toHaveAttribute("inert");
    await evidence(page, "portrait-hall-sheet-full");
    await page.goBack();
    await expect(root).toHaveAttribute("data-sheet-state", "half");
    await page.getByRole("button", { name: ko.shell.panelClose }).click();
    await expect(root).toHaveAttribute("data-sheet-state", "peek");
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
    const columns = () => page.locator(".inventory-grid").evaluate(element => getComputedStyle(element).gridTemplateColumns.split(" ").length);
    await expect.poll(columns).toBe(4);
    await page.setViewportSize({ width: 375, height: 915 });
    await expect.poll(columns).toBe(3);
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
  test("perform checkbox explains PC-only while normal upload queueing works", async ({ page }) => {
    await page.route("**/api/me", r => r.fulfill({ status: 401 }));
    await page.route("**/api/me/uploads", r => r.fulfill({ json: { items: [{ id: "lrc", title: "밤의 연습", durationMs: 8000, sizeBytes: 1000, lyricsKind: "LRC", hasCover: false }], usedBytes: 1000, limitBytes: 209715200 } }));
    let posted: unknown;
    await page.route("**/api/studios/room/queue", r => { posted = r.request().postDataJSON(); return r.fulfill({ status: 201, json: { id: "song" } }); });
    await page.goto("/e2e/fixtures/perform.html");
    await page.getByRole("tab", { name: ko.playback.add.uploadsTab }).click();
    await expect(page.getByRole("checkbox")).toBeDisabled();
    await expect(page.getByText(ko.perform.phoneOnly)).toBeVisible();
    const row = page.getByRole("list", { name: ko.playback.add.uploadsLabel }).locator("li").first();
    const title = row.getByText("밤의 연습", { exact: true });
    expect((await title.boundingBox())!.width / (await row.boundingBox())!.width).toBeGreaterThanOrEqual(0.6);
    const notice = row.getByText(ko.perform.phoneOnly);
    expect((await notice.boundingBox())!.y).toBeGreaterThan((await row.getByRole("checkbox").boundingBox())!.y);
    await evidence(page, "portrait-perform-pc-only");
    await page.getByRole("button", { name: ko.playback.add.addUpload.replace("{{title}}", "밤의 연습") }).click();
    await expect.poll(() => posted).toEqual({ source: "UPLOAD", uploadId: "lrc" });
  });

});

test.describe("phone landscape", () => {
  test.use({ viewport: { width: 915, height: 412 } });
  for (const scene of ["hall", "studio"]) test(`uses a side drawer with safe camera and touch-sized controls in ${scene}`, async ({ page }) => {
    await shell(page, scene);
    await evidence(page, `landscape-${scene}-drawer-closed`);
    await expect(page.locator(".game-shell")).toHaveAttribute("data-phone", "landscape");
    await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    const drawer = (await page.locator("[data-shell-panel]").boundingBox())!;
    expect(drawer.width).toBe(344);
    expect(drawer.x).toBeGreaterThan(500);
    const quick = (await page.locator(".quick-bar").boundingBox())!;
    expect(quick.x + quick.width).toBeLessThan(drawer.x);
    await evidence(page, `landscape-${scene}-drawer-open`);
    await page.getByRole("button", { name: ko.shell.panelClose }).click();
    await expect(page.locator("[data-shell-panel]")).toBeHidden();
  });
});

test.describe("real phone route and map input", () => {
  test.use({ viewport: { width: 412, height: 915 } });
  test("enters hall, settings fills screen, half permits map taps, HUD does not move, enters studio", async ({ page }) => {
    await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default, onboarding: "COMPLETE" } }));
    await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
    await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null, notices: [] } }));
    let moves = 0;
    await page.routeWebSocket(/\/ws$/, ws => {
      const person = { userId: "me", displayName: "루나", tag: "1234", x: 144, y: 144, facing: Facing.DOWN, appearance: avatarManifest.default };
      ws.onMessage(data => {
        if (typeof data === "string" || answerPing(ws, data)) return;
        const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
        if (body.case === "move") moves++;
        if (body.case === "joinWorld") ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, { scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" }, presences: [person] } } }))));
        if (body.case === "enterStudio") {
          const studio = { studioId: "room", name: "공개 작업실 1", floorId: "1", slot: 1, kind: StudioKind.PUBLIC, ownerUserId: "", locked: false };
          ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, { scope: { worldId: "loft", studioId: "room" }, body: { case: "studioEntered", value: { studio, snapshot: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "studio" }, studio, presences: [{ ...person, x: 208, y: 200 }] } } } }))));
        }
      });
    });
    await page.goto("/");
    await expect(page.locator("canvas")).toBeVisible();
    await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView?: () => { avatars: unknown[] } } }).__LOFT_E2E__?.mapView?.()?.avatars.length ?? 0), { timeout: 15000 }).toBe(1);
    await page.getByRole("link", { name: ko.settingsWindow.title }).click();
    await expect(page.locator(".game-window")).toBeVisible();
    expect(await page.locator(".game-window").boundingBox()).toMatchObject({ x: 0, y: 0, width: 412, height: 915 });
    await evidence(page, "portrait-settings");
    await page.getByRole("button", { name: ko.common.close, exact: true }).click();
    await expect(page.locator(".game-window")).toHaveCount(0);
    await page.getByRole("button", { name: ko.shell.panelOpen }).click();
    await expect.poll(() => page.evaluate(() => {
      const hook = (window as unknown as { __LOFT_E2E__: { mapView(): { camera: { viewport: { y: number; height: number } } } } }).__LOFT_E2E__;
      const view = hook.mapView().camera.viewport;
      return Math.abs(view.y + view.height - document.querySelector("[data-shell-panel]")!.getBoundingClientRect().top) <= 12;
    })).toBe(true);
    await clickVisibleMap(page, 176, 144);
    await expect.poll(() => moves).toBeGreaterThan(0);
    await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapView(): { avatars: { x: number }[] } } }).__LOFT_E2E__.mapView().avatars[0]!.x)).toBe(176);
    await page.locator("[data-shell-hud] [data-display-name]").tap();
    await page.locator("[data-shell-location]").tap();
    await page.getByRole("button", { name: ko.shell.emoteOpen }).tap();
    expect(await page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapView(): { avatars: { x: number }[] } } }).__LOFT_E2E__.mapView().avatars[0]!.x)).toBe(176);
    await page.getByRole("button", { name: ko.shell.panelClose }).click();
    await clickVisibleMap(page, 112, 112);
    await expect(page.getByText("공개 작업실 1", { exact: true }).first()).toBeVisible({ timeout: 15000 });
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
