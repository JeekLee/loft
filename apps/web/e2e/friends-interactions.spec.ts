import { Facing, StudioKind } from "@loft/protocol";
import { expect, type Page, test } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { clickVisibleMap } from "./shell";
import { fakeWorld, gotoWorld, waitForCameraSettled } from "./support";

const mint = { userId: "00000000-0000-4000-8000-000000000100", nickname: "민트", tag: "0415", avatar: avatar.default };
const star = { userId: "00000000-0000-4000-8000-000000000101", nickname: "별빛", tag: "1204", avatar: avatar.default };
async function start(page: Page, overlap = false) {
  let pending = false;
  const snapshot = () => ({ friends: [{ user: mint, presence: { status: "ONLINE", floor: { id: "1", number: 1 }, studio: { id: "public-1", name: "공개 작업실 1", locked: false } }, studio: { id: "private", name: "루프탑 작업실", floorNumber: 3, locked: true } }], sent: pending ? [{ user: star, createdAt: "2026-11-09T00:00:00Z" }] : [], received: [], acceptsRequests: true });
  await page.route("**/api/me", route => route.fulfill({ json: { id: "me", email: "me@loft.test", role: "USER", onboarding: "COMPLETE", nickname: { name: "루나", tag: "1234", display: "루나#1234" }, avatar: avatar.default } }));
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/friends", route => route.fulfill({ json: snapshot() }));
  await page.route("**/api/friends/requests", route => { pending = true; return route.fulfill({ status: 201, json: { result: "SENT" } }); });
  await page.route("**/api/friends/requests/*", route => { pending = false; return route.fulfill({ status: 204 }); });
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404, json: { code: "VOC-001" } }));
  await page.route("**/api/studios/*", route => route.fulfill({ json: { id: "public-1", name: "공개 작업실 1", kind: "PUBLIC", floorNumber: 1, slot: 1, locked: false, owner: null } }));
  // Answers joinWorld/requestSnapshot from the current state (seq, positions), so a resync never rolls a move back.
  let seq = 1n;
  const positions = new Map<string, { x: number; y: number }>();
  const baseline = (studioId = "public-1") => ({ seq, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "studio" }, studio: { studioId, name: "공개 작업실 1", floorId: "1", kind: StudioKind.PUBLIC }, presences: [{ userId: "me", displayName: "루나", tag: "1234", appearance: avatar.default, x: overlap ? 160 : 208, y: 144, facing: Facing.DOWN }, ...[mint, star].map((user, i) => ({ userId: user.userId, displayName: user.nickname, tag: user.tag, appearance: avatar.default, x: overlap ? 240 : 240 + i * 32, y: 144, ...positions.get(user.userId), facing: Facing.DOWN }))] });
  const world = await fakeWorld(page, {
    snapshot: () => baseline(),
    scope: () => ({ worldId: "loft", studioId: "public-1" }),
    onClient: (message, socket) => {
      if (message.body.case === "visitFriendStudio") {
        const password = message.body.value.password;
        if (password !== "right") socket.send({ body: { case: "error", value: { code: password ? "STU-003" : "STU-002" } } });
        else socket.send({ scope: { worldId: "loft", studioId: "private" }, body: { case: "studioEntered", value: { studio: { studioId: "private", name: "루프탑 작업실", ownerUserId: mint.userId, floorId: "3", kind: StudioKind.ALLOCATED }, snapshot: baseline("private") } } });
      }
    },
  });
  const movePerson = (userId: string, x: number, y: number) => {
    positions.set(userId, { x, y });
    world.send({ seq: ++seq, scope: { worldId: "loft", studioId: "public-1" }, body: { case: "positionsBatch", value: { positions: [{ userId, x, y, facing: Facing.DOWN, moving: false }] } } });
  };
  await gotoWorld(page, { mapId: "studio" });
  await expect.poll(() => page.evaluate(() => (window as unknown as { __LOFT_E2E__?: { mapView(): { avatars: unknown[] } } }).__LOFT_E2E__?.mapView?.().avatars.length)).toBe(3);
  const sent = world.sent;
  return Object.assign(sent, { movePerson });
}
/** An avatar click opens its card and never walks (asserted below): read its page position from a settled camera. */
const clickAvatar = (page: Page, x: number, y: number) => clickVisibleMap(page, x, y, { beforeRead: () => waitForCameraSettled(page) });
for (const phone of [false, true]) {
  test(`avatar ${phone ? "phone sheet" : "desktop popover"}, request and people chips`, async ({ page }) => {
    await page.setViewportSize({ width: phone ? 390 : 1280, height: phone ? 844 : 900 });
    const sent = await start(page);
    await clickAvatar(page, 272, 134);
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
    await clickAvatar(page, 272, 134);
    await popover.getByRole("button", { name: "친구 신청", exact: true }).click();
    await expect(popover).toHaveCount(0);
    // Re-open the avatar after REST refresh: same actions and chips as the people list.
    await clickAvatar(page, 272, 134);
    await expect(popover.getByText("신청 보냄")).toBeVisible();
    await expect(popover.getByRole("button", { name: "신청 취소" })).toBeVisible();
    await page.keyboard.press("Escape");
    if (phone) await page.getByRole("button", { name: "패널 펼치기" }).click();
    await page.getByRole("tab", { name: /^사람/u }).click();
    const panel = page.getByRole("tabpanel");
    await expect(panel.getByText("친구", { exact: true })).toBeVisible();
    await expect(panel.getByText("신청 보냄")).toBeVisible();
    await panel.getByRole("button", { name: "별빛 메뉴" }).click();
    // M22 R22: "✉ 쪽지 보내기" comes first; the relationship action follows.
    await expect(page.getByRole("menuitem").first()).toHaveText("✉ 쪽지 보내기");
    await expect(page.getByRole("menuitem").nth(1)).toHaveText("신청 취소");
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


test("scrolled zoomed engine hits display-list ties and retains a previous depth reorder", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  const sent = await start(page, true);
  const read = () => page.evaluate(() => {
    const hook = (window as unknown as { __LOFT_E2E__?: {
      mapView(): { camera: { zoom: number; scrollX: number; scrollY: number } | null; avatars: { userId: string; x: number; y: number }[] };
      mapToClient(x: number, y: number): { x: number; y: number } | null;
    } }).__LOFT_E2E__;
    return { view: hook?.mapView(), point: hook?.mapToClient(240, 134) };
  });
  await expect.poll(async () => (await read()).view?.camera?.zoom).toBe(2);
  await expect.poll(async () => Math.abs((await read()).view?.camera?.scrollX ?? 0)).toBeGreaterThan(0);
  await waitForCameraSettled(page);
  const point = (await read()).point!;
  expect(point.x).not.toBe(240); // viewport/scroll/zoom conversion must precede the world-bounds hit.
  await page.mouse.click(point.x, point.y);
  // Creation order mint, star; the later sprite is on top at the same depth.
  await expect(page.getByRole("dialog", { name: "별빛#1204" })).toBeVisible();
  await page.keyboard.press("Escape");
  sent.movePerson(mint.userId, 240, 152);
  await expect.poll(async () => (await read()).view?.avatars.find(person => person.userId === mint.userId)?.y).toBe(152);
  sent.movePerson(mint.userId, 240, 144);
  await expect.poll(async () => (await read()).view?.avatars.find(person => person.userId === mint.userId)?.y).toBe(144);
  await waitForCameraSettled(page);
  const after = (await read()).point!;
  await page.mouse.click(after.x, after.y);
  // Returning to equal depth retains Phaser's previous order, rather than Map creation order.
  await expect(page.getByRole("dialog", { name: "민트#0415" })).toBeVisible();
  expect(sent.filter(message => message.body.case === "move")).toHaveLength(0);
});
