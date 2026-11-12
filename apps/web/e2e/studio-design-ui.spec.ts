import { create, toBinary, fromBinary, ClientMessageSchema, ServerMessageSchema, StudioKind } from "@loft/protocol";
import { expect, test, type Page, type WebSocketRoute, type TestInfo } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { answerPing } from "./pong";
import path from "node:path";
const evidenceDir = process.env.LOFT_U1_EVIDENCE_DIR;
async function capture(page: Page, info: TestInfo, name: string) {
  await page.evaluate(() => document.fonts.ready);
  await page.screenshot({ path: evidenceDir ? path.join(evidenceDir, `${name}.png`) : info.outputPath(`${name}.png`) });
}
function fixture() {
  const studio = { id: "studio-1", name: "달빛", design: "default", floor: 2, slot: 1, locked: false, intro: "", plateColor: null, doorIntro: "", doorPhotoVersion: 0 };
  let socket: WebSocketRoute | undefined;
  const puts: unknown[] = [];
  const snapshot = () => ({
    seq: 1n, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: studio.design === "default" ? "studio" : `studio-${studio.design}` },
    studio: { studioId: studio.id, name: studio.name, ownerUserId: "me", kind: StudioKind.ALLOCATED, floorId: "2", slot: 1, design: studio.design },
    presences: ["me", "guest"].map((userId) => ({ userId, displayName: userId === "me" ? "루나" : "솔", tag: "1234", appearance: avatar.default, x: studio.design === "default" ? 126 : 192, y: studio.design === "default" ? 80 : 96, facing: 1 })),
  });
  const send = (body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => socket?.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, body))));
  async function start(page: Page, admin = false) {
    await page.route("**/api/**", async (route) => {
      const url = new URL(route.request().url());
      const pathname = url.pathname;
      if (new URL(route.request().url()).pathname.startsWith("/api/me/notifications")) return route.fallback();
      if (!pathname.startsWith("/api/")) return route.fallback();
      if (pathname.endsWith("/announcements")) return route.fallback();
      if (pathname === "/api/me") return route.fulfill({ json: { id: "me", email: "me@example.com", role: admin ? "ADMIN" : "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default } });
      if (pathname === "/api/friends" || pathname === "/api/me/friend-settings" || pathname === "/api/library") return route.fallback();
      if (pathname === `/api/studios/${studio.id}`) return route.fulfill({ json: { ...studio, kind: "ALLOCATED", floorNumber: 2, owner: { userId: "me", name: "루나", tag: "1234" }, viewerIsRegular: false } });
      if (pathname === "/api/me/studio") return route.fulfill({ json: { studio, application: null, notices: [] } });
      if (pathname === "/api/admin/studios") return route.fulfill({ json: [{ ...studio, kind: "PUBLIC" }] });
      if (pathname === "/api/admin/studio-applications") return route.fulfill({ json: [] });
      if (pathname.endsWith("/design")) {
        const body = route.request().postDataJSON(); puts.push(body); studio.design = body.design;
        if (!admin) send({ scope: { worldId: "loft", studioId: studio.id }, body: { case: "studioRedesigned", value: { snapshot: snapshot() } } });
        return route.fulfill({ json: { design: studio.design } });
      }
      if (pathname.endsWith("/playlist")) return route.fulfill({ json: { studioId: studio.id, items: [], max: 50, nowPlayingItemId: null } });
      if (pathname.endsWith("/playback")) return route.fulfill({ json: { channelId: `studio:${studio.id}`, version: 1, nowPlaying: null, upcoming: [], listenerDelayMs: 800 } });
      if (pathname === "/api/voice/token") return route.fulfill({ status: 404, json: { code: "VOC-001" } });
      if (pathname === "/api/notices") return route.fulfill({ json: { notices: [], unread: false } });
      return route.fulfill({ status: 204 });
    });
    await page.routeWebSocket(/\/ws$/, (ws) => {
      socket = ws;
      ws.onMessage((data) => {
        if (typeof data === "string" || answerPing(ws, data)) return;
        if (fromBinary(ClientMessageSchema, new Uint8Array(data)).body.case === "joinWorld") send({ scope: { worldId: "loft", studioId: studio.id }, body: { case: "snapshot", value: snapshot() } });
      });
    });
    await page.goto(admin ? "/admin" : "/");
    if (!admin) {
      await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapView?(): { prompt?: { text: string } } } }).__LOFT_E2E__?.mapView?.().prompt?.text)).toBe("E 또는 탭으로 컴퓨터 보기");
      await page.keyboard.press("e");
      await page.getByRole("tab", { name: "디자인", exact: true }).click();
    }
  }
  return { start, puts };
}
for (const width of [1920, 412]) {
  test(`owner design cards confirm and redraw ${width}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
    const f = fixture(); await f.start(page);
    const cards = page.locator(".studio-design-card");
    await expect(cards).toHaveCount(5);
    await expect(cards.first()).toHaveAttribute("aria-pressed", "true");
    for (const card of await cards.all()) expect((await card.boundingBox())!.height).toBeGreaterThanOrEqual(44);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await capture(page, info, `design-tab-${width}`);
    await page.getByRole("button", { name: /리스닝 룸/u }).click();
    const confirm = page.getByRole("dialog", { name: "리스닝 룸으로 바꿀까요?" });
    await expect(confirm).toContainText("안에 있는 2명은 문 앞으로 옮겨져요.");
    await expect(confirm).not.toContainText("공연 중인 사람");
    expect(f.puts).toHaveLength(0);
    if (width === 412) await expect(page.locator("[data-phone-sheet]" )).toBeVisible();
    await capture(page, info, `design-confirm-${width}`);
    await confirm.getByRole("button", { name: "바꾸기", exact: true }).click();
    await expect(confirm).toHaveCount(0);
    await expect.poll(() => page.evaluate(() => (globalThis as unknown as { __LOFT_E2E__?: { mapView?(): { mapId: string } } }).__LOFT_E2E__?.mapView?.().mapId)).toBe("studio-listening");
    await expect(page.getByText("작업실 디자인이 리스닝 룸으로 바뀌었어요", { exact: true })).toHaveCount(0);
    await expect(page.getByRole("button", { name: /리스닝 룸/u })).toHaveAttribute("aria-pressed", "true");
    expect(f.puts).toEqual([{ design: "listening" }]);
  });
  test(`admin compact design picker ${width}`, async ({ page }, info) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
    const f = fixture(); await f.start(page, true);
    await page.getByRole("tab", { name: "공개 작업실", exact: true }).click();
    const select = page.getByRole("combobox", { name: "디자인", exact: true });
    await expect(select).toHaveValue("default");
    await capture(page, info, `admin-picker-${width}`);
    await select.selectOption("vinyl");
    const confirm = page.getByRole("dialog", { name: "바이닐 바로 바꿀까요?" });
    await expect(confirm).toContainText("안에 있는 사람은 모두 문 앞으로 옮겨져요.");
    expect(f.puts).toHaveLength(0);
    await confirm.getByRole("button", { name: "바꾸기", exact: true }).click();
    await expect(select).toHaveValue("vinyl");
    expect(f.puts).toEqual([{ design: "vinyl" }]);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  });
}
