import { selectComputerTab } from "./computer-navigation";
import { create, toBinary, fromBinary, ServerMessageSchema, ClientMessageSchema, StudioKind, StudioSlotState } from "@loft/protocol";
import { expect, test, type Page } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };
import { answerPing } from "./pong";
const avatarManifest = avatar;
async function startStudio(page: Page, owner: boolean, publicStudio = false, deleted = false) {
  const studio = { id: publicStudio ? "public-1" : "studio-1", name: publicStudio ? "공개 작업실 1" : "달빛 믹스룸", floor: publicStudio ? 1 : 2, slot: publicStudio ? 1 : 3, locked: !publicStudio, intro: "", doorIntro: "", plateColor: null, doorPhotoVersion: 0 };
  let push = () => {};
  await page.route("**/api/me", (route) => route.fulfill({ json: { id: "me", email: "luna@example.com", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default } }));
  await page.route("**/api/voice/token", (route) => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: owner ? studio : null, application: null, notices: [] } }));
  await page.route("**/api/studios/*/playback", (route) => route.fulfill({ json: { channelId: `studio:${studio.id}`, version: 1, nowPlaying: null, upcoming: [], listenerDelayMs: 800 } }));
  await page.route("**/api/studios/*", (route) => route.fulfill({ json: { ...studio, kind: publicStudio ? "PUBLIC" : "ALLOCATED", floorNumber: studio.floor, owner: publicStudio ? null : { name: deleted ? null : "루나", tag: deleted ? null : "1234" } } }));
  await page.route("**/api/me/studio/name", async (route) => { studio.name = (route.request().postDataJSON() as { name: string }).name; await route.fulfill({ json: studio }); push(); });
  await page.route("**/api/me/studio/lock", async (route) => { studio.locked = route.request().method() !== "DELETE"; await route.fulfill({ status: 204 }); push(); });
  await page.routeWebSocket(/\/ws$/, (ws) => {
    let seq = 1n;
    const room = () => ({ studioId: studio.id, name: studio.name, ownerUserId: owner ? "me" : "other", kind: publicStudio ? StudioKind.PUBLIC : StudioKind.ALLOCATED, locked: studio.locked, floorId: String(studio.floor), slot: studio.slot });
    const scope = { worldId: "loft", studioId: studio.id };
    const send = (message: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, message))));
    push = () => send({ seq: ++seq, scope, body: { case: "studioUpdated", value: { studio: room() } } });
    ws.onMessage((data) => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      if (fromBinary(ClientMessageSchema, new Uint8Array(data)).body.case === "joinWorld") send({ scope, body: { case: "snapshot", value: { seq, selfUserId: "me", floor: { floorId: String(studio.floor), number: studio.floor, mapId: "studio" }, studio: room(), presences: ["루나", "솔", "가람"].map((name, i) => ({ userId: i === 0 ? "me" : `guest${i}`, displayName: name, tag: "1234", appearance: avatar.default, x: 126 + i * 32, y: 80, facing: 1 })) } } });
    });
  });
  await page.goto("/");
  await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapView?(): { prompt?: { text: string } } } }).__LOFT_E2E__?.mapView?.().prompt?.text)).toBe(ko.world.map.computerPrompt);
  await page.keyboard.press("e");
}
async function startBoard(page: Page, state = "form") {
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
  await expect.poll(() => page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView?: () => { prompt?: { text: string } } } }).__LOFT_E2E__?.mapView?.()?.prompt?.text)).toBe(ko.world.map.boardPrompt);
}

const phase = process.env.G1_PHASE ?? "after";
// G1_PHASE=before reproduces screenshots on the unmodified base; default runs assert the final UI.
const evidence = process.env.G1_EVIDENCE_DIR;
for (const width of [1920, 412]) {
 const device = width === 412 ? "phone" : "desktop";
 const shot = async (page: Page, name: string) => { if (!evidence) return; await page.evaluate(() => document.fonts.ready); await page.screenshot({path: `${evidence}/${name}-${phase}-${device}.png`, animations: "disabled"}); };
 test(`G1 studio ${width}`, async ({page}) => {
  await page.setViewportSize({width, height: width === 412 ? 915 : 1080});
  await page.route("**/api/me/studio/regulars", r=>r.fulfill({json:{regulars:[],max:20}}));
  await startStudio(page, true);
  const dialog = page.getByRole("dialog", {name: ko.computer.manageTitle});
  await expect(dialog.getByLabel(ko.computer.renameLabel)).toHaveValue("달빛 믹스룸");
  await expect(dialog.getByRole("button", {name: ko.computer.unlock})).toBeVisible();
  await shot(page, "01-owner-basic");
  if (phase === "after") await expect(dialog.getByRole("heading", {name: "달빛 믹스룸"})).toHaveCount(0);
  await selectComputerTab(dialog, "door");
  await expect(dialog.getByText(ko.management.photo.doorHint)).toBeVisible();
  await shot(page, "02-owner-door");
  for (const [id, name] of [["regulars", "14-owner-regulars"], ["kick", "15-owner-kick"], ["queue", "16-owner-queue"]] as const) {
   await selectComputerTab(dialog, id);
   await expect(dialog.getByRole("tabpanel")).toBeVisible();
   await shot(page, name);
   if(id === "queue" && phase === "after") {
    await expect(dialog.getByRole("heading", {name:ko.management.queue.title,exact:true})).toHaveCount(0);
    await expect(dialog.getByRole("group", {name:ko.management.queue.title})).toBeVisible();
   }
   if(phase === "after") await expect(dialog.getByRole("heading", {name: "달빛 믹스룸",exact:true})).toHaveCount(0);
  }
 });
 test(`G1 board and settings ${width}`, async ({page}) => {
  await page.setViewportSize({width, height: width === 412 ? 915 : 1080});
  await startBoard(page); await page.keyboard.press("e");
  const dialog = page.getByRole("dialog", {name: ko.board.title});
  for (const [id, name] of [["notices", "03-board-notices"], ["studios", "04-board-studios"], ["apply", "05-board-apply"]] as const) {
   await dialog.getByRole("tab", {name: ko.board[id], exact: true}).click();
   await expect(dialog.getByRole("tabpanel")).toBeVisible();
   if(id === "studios") await expect(dialog.getByText("새벽까지 천천히, 같이 곡을 만들어요.")).toBeVisible();
   if(id === "notices") await expect(dialog.getByRole("button", {name: /처음 오셨나요/})).toBeVisible();
   await shot(page, name);
   if(phase === "after") await expect(dialog.getByRole("heading", {name: id === "apply" ? ko.board.applicationTitle : ko.board[id], exact: true})).toHaveCount(0);
  }
  await page.route("**/api/me/blocks", r => r.fulfill({json: []}));
  await page.goto("/settings");
  const settings = page.getByRole("dialog", {name: ko.settingsWindow.title});
  for(const [index, id] of (["profile", "friends", "blocks", "perform", "account"] as const).entries()) {
   await settings.getByRole("tab", {name: width === 412 ? ko.settingsWindow.phone[id] : ko.settingsWindow[id], exact: true}).click();
   await shot(page, `${String(6+index).padStart(2, "0")}-settings-${id}`);
   if(phase === "after") await expect(settings.locator("h3")).toHaveCount(0);
   if(id === "profile") await expect(settings.getByLabel(ko.settings.nickname.newName)).toBeVisible();
   if(id === "friends") await expect(settings.getByRole("switch", {name: ko.friends.settings.label})).toBeVisible();
   if(id === "blocks") {
    if(phase === "after") await expect(settings.getByRole("heading", {name: ko.settings.blocks.heading})).toHaveCount(0);
    await expect(settings.getByText(ko.settings.blocks.description)).toBeVisible();
    await expect(settings.getByText(ko.settings.blocks.empty)).toBeVisible();
   }
   if(id === "account") await expect(settings.getByText(/luna@example.com/)).toBeVisible();
  }
 });
 test(`G1 bag ${width}`, async ({page}) => {
  await page.setViewportSize({width, height: width === 412 ? 915 : 1080});
  await page.goto("/e2e/fixtures/library.html");
  await expect(page.getByText("Flickermood", {exact: true}).first()).toBeVisible();
  await expect(page.locator(".bag-header")).toContainText("MB");
  if(width > 767) await expect(page.getByText(ko.library.subtitle)).toBeVisible();
  await shot(page, "11-bag");
  if(phase === "after") await expect(page.getByRole("heading", {name: ko.inventory.songs, exact:true})).toHaveCount(0);
 });
 test(`G1 legacy inventory ${width}`, async ({page}) => {
  test.skip(process.env.G1_LEGACY !== "1");
  await page.setViewportSize({width, height: width === 412 ? 915 : 1080});
  await page.route("**/api/me/uploads", r=>r.fulfill({json:{items:[],usedBytes:0,limitBytes:209715200}}));
  await startBoard(page);
  await page.getByRole("button", {name:ko.inventory.title,exact:true}).click();
  await expect(page.getByText(ko.inventory.hint)).toBeVisible();
  await shot(page, "13-legacy-inventory");
  if(phase === "after") await expect(page.getByRole("heading", {name:ko.inventory.songs,exact:true})).toHaveCount(0);
 });
 test(`G1 admin ${width}`, async ({page}) => {
  await page.setViewportSize({width, height: width === 412 ? 915 : 1080});
  await page.route("**/api/me", r=>r.fulfill({json:{id:"admin",role:"ADMIN",email:"admin@example.com",nickname:{name:"지크",tag:"0001",display:"지크#0001"},avatar:avatar.default,onboarding:"COMPLETE"}}));
  await page.route("**/api/admin/studio-applications",r=>r.fulfill({json:[]}));
  await page.route("**/api/admin/notices**",r=>r.fulfill({json:[{id:"welcome",title:"처음 오셨나요? Loft 이용 안내",body:"환영해요.",pinned:true,createdAt:"2026-11-06T00:00:00Z",updatedAt:"2026-11-06T00:00:00Z",author:{name:"지크",tag:"0001"}}]}));
  await page.routeWebSocket(/\/ws$/, () => {});
  await page.goto("/admin"); await page.getByRole("tab", {name:ko.admin.tabs.notices,exact:true}).click();
  await expect(page.getByText("처음 오셨나요? Loft 이용 안내")).toBeVisible();
  await expect(page.getByRole("button", {name:ko.admin.notices.create,exact:true})).toBeVisible();
  await shot(page,"12-admin-notices");
  if(phase === "after") await expect(page.getByRole("heading",{name:ko.admin.notices.title,exact:true})).toHaveCount(0);
 });
}
