import { create, ServerMessageSchema, toBinary, ClientMessageSchema, fromBinary, StudioSlotState } from "@loft/protocol";
import { expect, waitForFirstMap, type Page, test } from "./hermetic-fixtures";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { answerPing } from "./pong";

async function start(page: Page, state = "form") {
  let unread = true;
  let application: unknown = state === "pending" ? { id: "app", name: "달빛 믹스룸", intro: "", status: "PENDING", submittedAt: "2026-11-06T05:30:00Z" } : null;
  const studio = state === "approved" || state === "owned" ? { id: "studio", name: "달빛 믹스룸", floor: 2, slot: 3, intro: "", locked: false, allocatedAt: "2026-11-06T00:00:00Z" } : null;
  let notices = state === "approved" || state === "rejected" ? [{ id: "result", kind: state === "approved" ? "APPROVED" : "REJECTED", studioName: "달빛 믹스룸", floor: studio?.floor ?? null, slot: studio?.slot ?? null, reason: state === "rejected" ? "작업실에서 어떤 작업을 할지 조금 더 알려 주세요." : null, createdAt: "2026-11-06T00:00:00Z" }] : [];
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatarManifest.default } }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio, application, notices } }));
  await page.route("**/api/me/studio/notices/*/ack", route => { notices = []; return route.fulfill({ status: 204 }); });
  await page.route("**/api/studio-applications", route => { application = { id: "app", ...route.request().postDataJSON(), status: "PENDING", submittedAt: "2026-11-06T05:30:00Z" }; return route.fulfill({ status: 201, json: { id: "app" } }); });
  await page.route("**/api/notices", route => route.fulfill({ json: { unread, notices: state === "empty" ? [] : [
    { id: "welcome", title: "처음 오셨나요? Loft 이용 안내", body: "Loft에 오신 걸 환영해요.\n\n홀에서는 자유롭게 이야기하고 음악을 들어요.\n작업실이 필요하면 신청 탭에서 신청해 주세요.\n\n<img src=x>\nhttps://example.com", pinned: true, createdAt: "2026-11-06T00:00:00Z", updatedAt: "2026-11-06T00:00:00Z" },
    { id: "apply", title: "11월 작업실 신청을 받고 있어요", body: "하고 싶은 작업을 알려 주세요.", pinned: false, createdAt: "2026-11-05T00:00:00Z", updatedAt: "2026-11-05T00:00:00Z" },
  ] } }));
  await page.route("**/api/notices/seen", route => { unread = false; return route.fulfill({ status: 204 }); });
  await page.routeWebSocket(/\/ws$/, ws => {
    const send = (body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, body))));
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const body = fromBinary(ClientMessageSchema, new Uint8Array(data)).body;
      if (body.case === "joinWorld") send({ scope: { worldId: "loft", floorId: "1" }, body: { case: "snapshot", value: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" }, presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatarManifest.default, x: 176, y: 112 }] } } });
      if (body.case === "listFloors") send({ body: { case: "floorList", value: { floors: [
        { floorId: "1", number: 1, online: 5 },
        { floorId: "2", number: 2, online: 3, slots: [{ slot: 1, state: StudioSlotState.OCCUPIED, name: "달빛 믹스룸", online: 2, plateColor: "SKY", intro: "새벽까지 천천히, 같이 곡을 만들어요." }, { slot: 2, state: StudioSlotState.LOCKED, name: "밤의 피아노", online: 1 }, { slot: 3, state: StudioSlotState.EMPTY }, { slot: 4, state: StudioSlotState.EMPTY }] },
      ], publicStudios: [{ slot: 1, state: StudioSlotState.OCCUPIED, name: "공개 작업실 1", online: 3 }, { slot: 2, state: StudioSlotState.OCCUPIED, name: "공개 작업실 2", online: 2 }] } } });
    });
  });
  await page.goto("/");
  await waitForFirstMap(page, "hall-1f");
  await expect.poll(() => page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView?: () => { prompt?: { text: string } } } }).__LOFT_E2E__?.mapView?.()?.prompt?.text)).toBe(ko.world.map.boardPrompt);
}
async function dot(page: Page) {
  return page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView?: () => { boardUnreadDot: boolean } } }).__LOFT_E2E__?.mapView?.()?.boardUnreadDot);
}
for (const width of [1920, 412]) {
  test(`board via E, tabs and unread acknowledgement at ${width}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
    await start(page);
    await expect.poll(() => dot(page)).toBe(true);
    await page.screenshot({ path: info.outputPath(`board-prompt-${width}.png`) });
    await page.keyboard.press("e");
    const board = page.getByRole("dialog", { name: ko.board.title });
    await expect(board.getByRole("button", { name: /처음 오셨나요/ })).toBeVisible();
    await expect.poll(() => dot(page)).toBe(false);
    await page.screenshot({ path: info.outputPath(`board-notices-${width}.png`) });
    await board.getByRole("button", { name: /처음 오셨나요/ }).click();
    await expect(board.getByText(/<img src=x>/)).toBeVisible();
    await expect(board.locator("article a, article img")).toHaveCount(0);
    await page.screenshot({ path: info.outputPath(`board-notice-detail-${width}.png`) });
    if (width === 412) { await board.getByRole("button", { name: ko.board.back }).click(); await expect(board.getByRole("button", { name: /처음 오셨나요/ })).toBeVisible(); await expect(board.getByRole("region", { name: ko.board.notices })).toBeFocused(); }
    await board.getByRole("tab", { name: ko.board.studios, exact: true }).click();
    await expect(board.getByText(/공개 작업실 1/)).toBeVisible();
    await expect(board.getByText(/비어있음/)).toHaveCount(2);
    await expect(board.getByText(ko.board.locked)).toBeVisible();
    await expect(board.getByText("새벽까지 천천히, 같이 곡을 만들어요.")).toBeVisible();
    await expect(board.locator("[data-plate-color=SKY]")).toBeVisible();
    await page.screenshot({ path: info.outputPath(`board-studios-${width}.png`) });
    await board.getByRole("tab", { name: ko.board.apply, exact: true }).click();
    await expect(board.getByRole("textbox", { name: ko.studio.apply.name })).toBeVisible();
    await page.screenshot({ path: info.outputPath(`board-apply-form-${width}.png`) });
    await board.getByRole("textbox", { name: ko.studio.apply.name }).fill("달빛 믹스룸");
    await board.getByRole("button", { name: ko.studio.apply.submit }).click();
    await expect(board.getByText(ko.board.pending)).toBeVisible();
    await page.screenshot({ path: info.outputPath(`board-apply-pending-${width}.png`) });
  });
  for (const state of ["approved", "rejected", "owned", "empty"]) {
    test(`board ${state} at ${width}`, async ({ page }, info) => {
      await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
      await start(page, state); await page.keyboard.press("e");
      const board = page.getByRole("dialog", { name: ko.board.title });
      if (state === "empty") await expect(board.getByText(ko.board.emptyTitle)).toBeVisible();
      else {
        await board.getByRole("tab", { name: ko.board.apply, exact: true }).click();
        await expect(board.getByRole("heading", { name: state === "approved" ? "2층 3번 작업실이 배정됐어요" : state === "owned" ? ko.board.owned : ko.board.rejected })).toBeVisible();
      }
      await page.screenshot({ path: info.outputPath(`board-${state === "empty" ? "notices-empty" : `apply-${state}`}-${width}.png`) });
      if (state === "approved") { await board.getByRole("button", { name: ko.board.ack }).click(); await expect(board.getByText(ko.board.owned)).toBeVisible(); }
      if (state === "rejected") { await board.getByRole("button", { name: ko.board.reapply }).click(); await expect(board.getByLabel(ko.studio.apply.name)).toBeVisible(); }
    });
  }
}

test("board corner badge pulses, respects live reduced motion, and clears on acknowledgement", async ({ page }) => {
  await start(page);
  await expect(page.locator(".quest-prompt-marker")).toHaveCount(0);
  const pulse = () => page.evaluate(() => (window as unknown as { __LOFT_E2E__: { mapView(): { boardMarker: { alpha: number; pulsing: boolean; x: number; y: number } } } }).__LOFT_E2E__.mapView().boardMarker);
  await expect.poll(async () => (await pulse()).pulsing).toBe(true);
  expect(await pulse()).toMatchObject({ x: 160, y: 37 }); // Visible frame, after the texture’s transparent top margin.
  await page.emulateMedia({ reducedMotion: "reduce" });
  await expect.poll(async () => (await pulse()).pulsing).toBe(false);
  expect((await pulse()).alpha).toBe(1);
  await page.emulateMedia({ reducedMotion: "no-preference" });
  await expect.poll(async () => (await pulse()).pulsing).toBe(true);
  await page.keyboard.press("e");
  await expect.poll(() => dot(page)).toBe(false);
  await expect.poll(async () => (await pulse()).pulsing).toBe(false);
  await expect(page.locator(".quest-prompt-marker")).toHaveCount(0);
});
