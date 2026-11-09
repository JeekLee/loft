import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, StudioKind, toBinary, type ClientMessage } from "@loft/protocol";
import { expect, type Page, test } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { answerPing } from "./pong";
import { clickVisibleMap } from "./shell";

const mint = { userId: "00000000-0000-4000-8000-000000000100", nickname: "민트", tag: "0415", avatar: avatar.default };
const star = { userId: "00000000-0000-4000-8000-000000000101", nickname: "별빛", tag: "1204", avatar: avatar.default };
async function start(page: Page) {
  const sent: ClientMessage[] = [];
  let pending = false;
  const snapshot = () => ({ friends: [{ user: mint, presence: { status: "ONLINE", floor: { id: "1", number: 1 }, studio: { id: "public-1", name: "공개 작업실 1", locked: false } }, studio: { id: "private", name: "루프탑 작업실", floorNumber: 3, locked: true } }], sent: pending ? [{ user: star, createdAt: "2026-11-09T00:00:00Z" }] : [], received: [], acceptsRequests: true });
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "me@loft.test", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/friends", route => route.fulfill({ json: snapshot() }));
  await page.route("**/api/friends/requests", route => { pending = true; return route.fulfill({ status: 201, json: { result: "SENT" } }); });
  await page.route("**/api/friends/requests/*", route => { pending = false; return route.fulfill({ status: 204 }); });
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/studios/*", route => route.fulfill({ json: { id: "public-1", name: "공개 작업실 1", kind: "PUBLIC", floorNumber: 1, slot: 1, locked: false, owner: null } }));
  await page.routeWebSocket(/\/ws$/, ws => {
    const send = (body: Parameters<typeof create<typeof ServerMessageSchema>>[1]) => ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, body))));
    const baseline = (studioId = "public-1") => ({ seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "studio" }, studio: { studioId, name: "공개 작업실 1", floorId: "1", kind: StudioKind.PUBLIC }, presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, x: 208, y: 144, facing: Facing.DOWN }, ...[mint, star].map((user, i) => ({ userId: user.userId, displayName: user.nickname, tag: user.tag, appearance: avatar.default, x: 240 + i * 32, y: 144, facing: Facing.DOWN }))] });
    ws.onMessage(data => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const message = fromBinary(ClientMessageSchema, new Uint8Array(data)); sent.push(message);
      if (message.body.case === "joinWorld") send({ scope: { worldId: "loft", studioId: "public-1" }, body: { case: "snapshot", value: baseline() } });
      if (message.body.case === "visitFriendStudio") {
        const password = message.body.value.password;
        if (password !== "right") send({ body: { case: "error", value: { code: password ? "STU-003" : "STU-002" } } });
        else send({ scope: { worldId: "loft", studioId: "private" }, body: { case: "studioEntered", value: { studio: { studioId: "private", name: "루프탑 작업실", ownerUserId: mint.userId, floorId: "3", kind: StudioKind.ALLOCATED }, snapshot: baseline("private") } } });
      }
    });
  });
  await page.goto("/");
  await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView(): { avatars: unknown[] } } }).__LOFT_E2E__?.mapView?.().avatars.length), { timeout: 15_000 }).toBe(3);
  return sent;
}
for (const phone of [false, true]) {
  test(`avatar ${phone ? "phone sheet" : "desktop popover"}, request and people chips`, async ({ page }) => {
    await page.setViewportSize({ width: phone ? 390 : 1280, height: phone ? 844 : 900 });
    const sent = await start(page);
    await clickVisibleMap(page, 272, 134);
    const popover = page.getByRole("dialog", { name: "별빛#1204" });
    await expect(popover.getByText("같은 작업실")).toBeVisible();
    for (const name of ["친구 신청", "차단", "신고"]) await expect(popover.getByRole("button", { name, exact: true })).toBeVisible();
    expect(sent.filter(message => message.body.case === "move")).toHaveLength(0);
    const bounds = (await popover.boundingBox())!;
    if (phone) { expect(bounds.x).toBe(0); expect(bounds.y + bounds.height).toBe(844); }
    expect(bounds.x + bounds.width).toBeLessThanOrEqual(phone ? 390 : 1280);
    if (process.env.LOFT_F2_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_F2_EVIDENCE}/avatar-${phone ? "phone" : "desktop"}.png` });
    await popover.getByRole("button", { name: "신고", exact: true }).click();
    await expect(page.getByRole("dialog", { name: "별빛 신고" })).toBeVisible();
    await page.keyboard.press("Escape");
    await clickVisibleMap(page, 272, 134);
    await popover.getByRole("button", { name: "친구 신청", exact: true }).click();
    await expect(popover).toHaveCount(0);
    // Re-open the avatar after REST refresh: same actions and chips as the people list.
    await clickVisibleMap(page, 272, 134);
    await expect(popover.getByText("신청 보냄")).toBeVisible();
    await expect(popover.getByRole("button", { name: "신청 취소" })).toBeVisible();
    await page.keyboard.press("Escape");
    if (phone) await page.getByRole("button", { name: "패널 펼치기" }).click();
    await page.getByRole("tab", { name: /^사람/u }).click();
    const panel = page.getByRole("tabpanel");
    await expect(panel.getByText("친구", { exact: true })).toBeVisible();
    await expect(panel.getByText("신청 보냄")).toBeVisible();
    await panel.getByRole("button", { name: "별빛 메뉴" }).click();
    await expect(page.getByRole("menuitem").first()).toHaveText("신청 취소");
    if (process.env.LOFT_F2_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_F2_EVIDENCE}/people-${phone ? "phone" : "desktop"}.png` });
  });
  test(`visit password resend closes UI at ${phone ? "phone" : "desktop"}`, async ({ page }) => {
    await page.setViewportSize({ width: phone ? 390 : 1280, height: phone ? 844 : 900 });
    const sent = await start(page);
    if (phone) await page.getByRole("button", { name: "패널 펼치기" }).click();
    await page.getByRole("tab", { name: /친구/u }).click();
    if (phone) {
      await page.getByRole("button", { name: /민트#0415 접속 중/u }).click();
      await page.getByRole("button", { name: "작업실 방문하기" }).click();
    } else await page.getByRole("button", { name: "방문", exact: true }).click();
    const dialog = page.getByRole("dialog", { name: "민트의 루프탑 작업실" });
    await expect(dialog.getByText("3F · 잠겨 있어요")).toBeVisible();
    await dialog.getByLabel("비밀번호").fill("wrong"); await dialog.getByRole("button", { name: "들어가기" }).click();
    await expect(dialog.getByRole("alert")).toContainText("비밀번호");
    if (process.env.LOFT_F2_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_F2_EVIDENCE}/visit-${phone ? "phone" : "desktop"}.png` });
    await dialog.getByLabel("비밀번호").fill("right"); await dialog.getByRole("button", { name: "들어가기" }).click();
    await expect(dialog).toHaveCount(0);
    if (phone) await expect(page.getByRole("button", { name: "패널 펼치기" })).toBeVisible();
    expect(sent.filter(message => message.body.case === "visitFriendStudio").map(message => message.body.value)).toEqual([
      expect.objectContaining({ friendUserId: mint.userId, password: "" }), expect.objectContaining({ friendUserId: mint.userId, password: "wrong" }), expect.objectContaining({ friendUserId: mint.userId, password: "right" }),
    ]);
  });
}
