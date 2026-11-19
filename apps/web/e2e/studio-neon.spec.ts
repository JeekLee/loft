import { Facing, NeonSign, StudioSlotState } from "@loft/protocol";
import { expect, test } from "./hermetic-fixtures";
import avatar from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import { fakeWorld, gotoWorld, mapView } from "./support";

for (const width of [1920, 412]) {
  test(`studio signs update in the corridor at ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: width === 412 ? 915 : 1080 });
    await page.emulateMedia({ reducedMotion: "reduce" });
    await page.route("**/api/me", r => r.fulfill({ json: { id: "me", email: "me@example.com", role: "USER", nickname: { name: "하늘", tag: "0001", display: "하늘#0001" }, avatar: avatar.default, onboarding: "COMPLETE" } }));
    await page.route("**/api/me/studio", r => r.fulfill({ json: { studio: null, application: null } }));
    await page.route("**/api/me/blocks", r => r.fulfill({ json: [] }));
    await page.route("**/api/voice/token", r => r.fulfill({ status: 404, json: { code: "COM-404" } }));
    const world = await fakeWorld(page, { snapshot: () => ({ seq: 1n, selfUserId: "me", floor: { floorId: "2", number: 2, mapId: "floor-template" }, presences: [{ userId: "me", displayName: "하늘", tag: "0001", x: 200, y: 144, facing: Facing.UP, appearance: avatar.default }], slots: [1, 2, 3].map(slot => ({ slot, studioId: `room-${slot}`, name: ["새벽작업실", "LOFT 7", "조용한 방"][slot - 1], state: StudioSlotState.OCCUPIED })), neons: [{ studioId: "room-1", sign: NeonSign.LIVE }, { studioId: "room-2", sign: NeonSign.LISTEN }] }) });
    await gotoWorld(page, { mapId: "floor-template" });
    const signs = async () => (await mapView(page))?.neons.map(s => ({ studioId: s.studioId, text: s.text, color: s.color }));
    await expect.poll(signs).toEqual([{ studioId: "room-1", text: "LIVE", color: "#ffb02e" }, { studioId: "room-2", text: "LISTEN", color: "#ffb02e" }]);
    if (process.env.LOFT_WN_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_WN_EVIDENCE}/corridor-${width}.png`, fullPage: true });
    world.send({ seq: 2n, scope: { worldId: "loft", floorId: "2" }, body: { case: "studioNeonChanged", value: { neon: { studioId: "room-2", sign: NeonSign.LIVE } } } });
    await expect.poll(async () => (await mapView(page))?.neons.find(s => s.studioId === "room-2")?.text).toBe("LIVE");
    world.send({ seq: 3n, scope: { worldId: "loft", floorId: "2" }, body: { case: "studioNeonChanged", value: { neon: { studioId: "room-2", sign: NeonSign.OFF } } } });
    await expect.poll(async () => (await mapView(page))?.neons.map(s => s.studioId)).toEqual(["room-1"]);
    expect(world.cases().filter(c => c === "joinWorld")).toHaveLength(1);
    world.send({ body: { case: "floorChanged", value: { snapshot: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" }, presences: [{ userId: "me", displayName: "하늘", tag: "0001", x: 144, y: 144, facing: Facing.UP, appearance: avatar.default }], neons: [{ studioId: "public-1", sign: NeonSign.LISTEN }] } } }, scope: { worldId: "loft", floorId: "1" } });
    await expect.poll(signs).toEqual([{ studioId: "public-1", text: "LISTEN", color: "#ffb02e" }]);
    if (process.env.LOFT_WN_EVIDENCE) await page.screenshot({ path: `${process.env.LOFT_WN_EVIDENCE}/hall-${width}.png`, fullPage: true });
  });
}
