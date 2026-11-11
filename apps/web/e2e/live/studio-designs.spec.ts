import { expect, test, type Page } from "@playwright/test";

import liveMap from "../../public/assets/art/maps/studio-live.json" with { type: "json" };
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { panelText } from "../shell";
import { ApiSession, approveByName, revokeAllNamed } from "./live-client";
import { closeOpened, listener, playbackOf, playing, queueUpload, sample, uploadFrom } from "./playback-page";
import { enableSinger, participant, queuePerform, stage, uploadPerform } from "./perform-page";
import { worldLocation } from "./support/settings";
import { avatarOf, clickDoor, clickMap, mapView, pageApi, rideTo } from "./world-page";

const prefix = "E2E design ";
const flagOff = process.env.LOFT_FEATURES_STUDIO_DESIGNS === "false";
const spawnObject = liveMap.layers.flatMap(layer => "objects" in layer ? layer.objects : []).find(object => object?.type === "spawn")!;
const spawn = { x: spawnObject.x + spawnObject.width / 2, y: spawnObject.y + spawnObject.height / 2 };
const json = async (page: Page, path: string) => {
  const response = await page.request.get(path);
  expect(response.ok(), path).toBe(true);
  return response.json();
};
async function refused(page: Page, path: string, design: string) {
  const xsrf = (await page.context().cookies()).find(cookie => cookie.name === "XSRF-TOKEN")?.value ?? "";
  return page.request.put(path, { data: { design }, headers: { "X-XSRF-TOKEN": xsrf } });
}
async function allocate(page: Page, admin: ApiSession, name: string) {
  await pageApi(page, "POST", "/api/studio-applications", { name, intro: "" });
  return approveByName(admin, name);
}
const enter = async (page: Page, room: { floor: number; slot: number }, map = "studio") => {
  await rideTo(page, room.floor);
  await clickDoor(page, { slot: room.slot });
  await expect.poll(async () => (await mapView(page))?.mapId).toBe(map);
};
const voiceLifecycle = (page: Page) => page.evaluate(() => ((globalThis as { __LOFT_E2E__?: { events?: { name: string }[] } }).__LOFT_E2E__?.events ?? []).filter(event => ["voice_connected", "voice_disconnected", "voice_reconnecting", "voice_reconnected"].includes(event.name)).map(event => event.name));
const voice = (page: Page) => page.evaluate(() => (globalThis as { __loftVoice?: { status(): string } }).__loftVoice?.status());

test.afterEach(async () => {
  await closeOpened();
  await revokeAllNamed(await ApiSession.admin(), prefix);
});

test("occupied allocated studio: live map, standing avatars, uninterrupted playback and carry-over", async ({ browser, baseURL }) => {
  test.skip(flagOff, "flag-off server has its own acceptance case");
  test.setTimeout(180_000);
  const admin = await ApiSession.admin();
  const run = Math.random().toString(36).slice(2, 7);
  const owner = await participant(browser, baseURL, `주인${run}`, "design-owner");
  const guests = [await participant(browser, baseURL, `손님${run}`, "design-guest"), await participant(browser, baseURL, `단골${run}`, "design-regular")];
  const peers = [owner, ...guests];
  const room = await allocate(owner.page, admin, `${prefix}${run}`);
  const wires = peers.map(peer => peer.wire);
  for (const peer of peers) await enter(peer.page, room);
  await pageApi(owner.page, "POST", "/api/me/studio/regulars", { userId: guests[1]!.id });
  await pageApi(owner.page, "PUT", "/api/me/studio/lock", { password: "4321" });
  const regulars = await json(owner.page, "/api/me/studio/regulars");
  const upload = await uploadFrom(owner.page, `design ${run}`, 90);
  const first = await queueUpload(owner.page, room.studioId, upload.id);
  await queueUpload(owner.page, room.studioId, upload.id);
  for (const peer of peers) await playing(peer.page, first.id);
  const playback = await json(owner.page, `/api/studios/${room.studioId}/playback`);
  // Seat through the real map interaction; wire proves the server accepted it.
  await clickMap(guests[0]!.page, 144, 112);
  await expect.poll(() => wires[1]!.some(message => message.body.case === "sitState" && message.body.value.userId === guests[0]!.id && message.body.value.seatId !== "")).toBe(true);
  for (const peer of peers) await expect.poll(() => voice(peer.page), { timeout: 20_000 }).toBe("connected");
  const before = await Promise.all(peers.map(peer => sample(peer.page)));
  const urls = peers.map(peer => peer.page.url());
  const panels = await Promise.all(peers.map(peer => peer.page.getByRole("complementary", { name: panelText("label") }).getByRole("tab", { selected: true }).innerText()));
  const voiceEvents = await Promise.all(peers.map(peer => voiceLifecycle(peer.page)));
  const mediaLoads = peers.map(() => [] as string[]);
  for (const [index, peer] of peers.entries()) peer.page.on("request", request => {
    if (/\/api\/playback\/items\/[^/]+\/media/u.test(request.url())) mediaLoads[index]!.push(request.url());
  });
  const starts = wires.map(wire => wire.length);
  // expectOwnRedesign is a world method, but is not exposed by a page debug hook: guest copy is asserted below.
  await pageApi(owner.page, "PUT", "/api/me/studio/design", { design: "live" });
  for (const guest of guests) await expect(guest.page.getByText(ko.studio.design.changed.live, { exact: true })).toBeVisible();
  const rapid = await refused(owner.page, "/api/me/studio/design", "vinyl");
  expect(rapid.status()).toBe(429);
  expect(await rapid.json()).toMatchObject({ code: "STU-031" });
  for (const [index, peer] of peers.entries()) {
    await expect.poll(async () => (await mapView(peer.page))?.mapId).toBe("studio-live");
    await expect(worldLocation(peer.page).getByText(`${prefix}${run}`, { exact: true })).toBeVisible();
    for (const person of peers) await expect.poll(() => avatarOf(peer.page, person.id)).toMatchObject(spawn);
    const redesign = wires[index]!.slice(starts[index]).find(message => message.body.case === "studioRedesigned");
    expect(redesign?.scope?.studioId).toBe(room.studioId);
    if (redesign?.body.case !== "studioRedesigned") throw new Error("Missing redesign snapshot");
    expect(redesign.body.value.snapshot?.presences.every(person => person.seatId === "")).toBe(true);
    expect(wires[index]!.slice(starts[index]).filter(message => ["studioEntered", "studioExited"].includes(message.body.case ?? ""))).toEqual([]);
    expect(peer.page.url()).toBe(urls[index]);
    expect(await peer.page.getByRole("complementary", { name: panelText("label") }).getByRole("tab", { selected: true }).innerText()).toBe(panels[index]);
    await expect.poll(async () => (await sample(peer.page)).pos).toBeGreaterThan(before[index]!.pos! + 500);
    expect((await sample(peer.page)).item).toBe(first.id);
    expect(await voice(peer.page)).toBe("connected");
    expect(await voiceLifecycle(peer.page)).toEqual(voiceEvents[index]);
    expect(mediaLoads[index]).toEqual([]);
  }
  expect((await json(owner.page, "/api/me/studio")).studio).toMatchObject({ id: room.studioId, locked: true, design: "live" });
  expect(await json(owner.page, "/api/me/studio/regulars")).toEqual(regulars);
  const after = await json(owner.page, `/api/studios/${room.studioId}/playback`);
  expect(after.nowPlaying).toEqual(playback.nowPlaying);
  expect(after.upcoming).toEqual(playback.upcoming);
  const guestRefusal = await refused(guests[0]!.page, "/api/me/studio/design", "live");
  expect(guestRefusal.status()).toBe(403);
  expect(await guestRefusal.json()).toMatchObject({ code: "STU-012" });
  const adminRefusal = await admin.call("PUT", `/api/admin/studios/${room.studioId}/design`, { design: "live" });
  expect(adminRefusal.status).toBe(409);
  expect(await adminRefusal.json()).toMatchObject({ code: "STU-030" });
  // A regular bypasses the preserved lock when entering after the redesign.
  await clickDoor(guests[1]!.page, { target: "exit" });
  await expect.poll(async () => (await mapView(guests[1]!.page))?.mapId).toBe("floor-template");
  await clickDoor(guests[1]!.page, { slot: room.slot });
  await expect.poll(async () => (await mapView(guests[1]!.page))?.mapId).toBe("studio-live");
  const newcomer = await listener(browser, baseURL, `새손님${run}`, "design-newcomer");
  await rideTo(newcomer.page, room.floor);
  await clickDoor(newcomer.page, { slot: room.slot });
  const password = newcomer.page.getByRole("dialog");
  await password.getByLabel(ko.world.studio.password.label).fill("4321");
  await password.getByRole("button", { name: ko.world.studio.password.submit }).click();
  await expect.poll(async () => (await mapView(newcomer.page))?.mapId).toBe("studio-live");
  await pageApi(owner.page, "POST", "/api/me/studio/return");
  await expect.poll(async () => (await mapView(owner.page))?.mapId).toBe("floor-template");
  const next = await allocate(owner.page, admin, `${prefix}${run} 재`);
  expect((await json(owner.page, "/api/me/studio")).studio.design).toBe("default");
  await clickDoor(owner.page, { slot: next.slot });
  await expect.poll(async () => (await mapView(owner.page))?.mapId).toBe("studio");
});

test("admin public redesign preserves active performer and returns them to the new spawn", async ({ browser, baseURL }) => {
  test.skip(flagOff, "flag-off server has its own acceptance case");
  test.setTimeout(120_000);
  const admin = await ApiSession.admin();
  const singer = await participant(browser, baseURL, "공연디자인", "design-perform");
  const original = (await admin.ok<{ id: string; design: string }[]>("GET", "/api/admin/studios")).find(room => room.id === "public-1")!;
  try {
    await clickDoor(singer.page, { target: "public-studio:1" });
    await expect.poll(async () => (await mapView(singer.page))?.mapId).toBe("studio");
    if (process.env.VITE_FEATURE_PERFORM === "true") await enableSinger(singer.page);
    const upload = await uploadPerform(singer.page, 24);
    const item = await queuePerform(singer.page, upload.id);
    await playing(singer.page, item.id);
    await expect.poll(() => stage(singer.wire)?.performerUserId).toBe(singer.id);
    const baselineStage = stage(singer.wire)!;
    expect(baselineStage.itemId).toBe(item.id);
    const baselinePlayback = (await playbackOf(admin, "public-1")).nowPlaying!;
    expect(baselinePlayback.item.id).toBe(item.id);
    const naturalEnd = baselinePlayback.startedAtServerMs + item.durationMs;
    const stageFrom = singer.wire.length;
    await admin.ok("PUT", "/api/admin/studios/public-1/design", { design: "live" });
    await expect.poll(async () => (await mapView(singer.page))?.mapId).toBe("studio-live");
    const redesigned = singer.wire.findLast(message => message.body.case === "studioRedesigned");
    if (redesigned?.body.case !== "studioRedesigned") throw new Error("Missing stage redesign");
    const position = redesigned.body.value.snapshot?.presences.find(person => person.userId === singer.id);
    const booth = liveMap.layers.flatMap(layer => "objects" in layer ? layer.objects : []).find(object => object?.type === "booth")!;
    expect(position!.x).toBeGreaterThanOrEqual(booth.x);
    expect(position!.x).toBeLessThan(booth.x + booth.width);
    expect(position!.y).toBeGreaterThanOrEqual(booth.y);
    expect(position!.y).toBeLessThan(booth.y + booth.height);
    await expect.poll(() => avatarOf(singer.page, singer.id)).toMatchObject({ x: position!.x, y: position!.y });
    await expect.poll(() => stage(singer.wire)?.version).toBeGreaterThan(baselineStage.version);
    const redesignedStage = stage(singer.wire)!;
    expect({ ...redesignedStage, version: baselineStage.version }).toEqual(baselineStage);
    expect((await playbackOf(admin, "public-1")).nowPlaying).toEqual(baselinePlayback);
    await playing(singer.page, item.id);
    const prematureRemoval: { observedAt: number; itemId: string; performer: string }[] = [];
    let checked = stageFrom;
    await expect.poll(async () => {
      // The harness server and test runner share the host clock; server natural end is start + duration
      // (the audience delay does not extend stage lifetime). Keep failures durable across poll retries.
      const observedAt = Date.now();
      for (const message of singer.wire.slice(checked)) {
        if (message.body.case === "performState" && observedAt < naturalEnd &&
          (message.body.value.itemId !== item.id || message.body.value.performerUserId !== singer.id)) {
          prematureRemoval.push({ observedAt, itemId: message.body.value.itemId, performer: message.body.value.performerUserId });
        }
      }
      checked = singer.wire.length;
      return (await playbackOf(admin, "public-1")).nowPlaying === null;
    }, { message: "the same perform item plays to its natural end", timeout: 40_000, intervals: [50] }).toBe(true);
    expect(Date.now(), "playback ended at or after the item's original natural end").toBeGreaterThanOrEqual(naturalEnd);
    expect(prematureRemoval, "no stage removal while the original item was still before its natural end").toEqual([]);
    await expect.poll(() => stage(singer.wire)?.itemId).toBe("");
    await expect.poll(() => stage(singer.wire)?.performerUserId).toBe("");
    await expect.poll(() => avatarOf(singer.page, singer.id)).toMatchObject(spawn);
  } finally {
    await test.step("restore public design even after failure, retrying its cooldown", async () => {
      await expect.poll(async () => {
        const response = await admin.call("PUT", "/api/admin/studios/public-1/design", { design: original.design });
        if (response.status === 429) expect(await response.json()).toMatchObject({ code: "STU-031" });
        else expect(response.status).toBe(200);
        return response.status;
      }, { timeout: 15_000, intervals: [250] }).toBe(200);
      const rooms = await admin.ok<{ id: string; design: string }[]>("GET", "/api/admin/studios");
      expect(rooms.find(room => room.id === "public-1")?.design).toBe(original.design);
    });
  }
});

test("flag off: design API is absent and studio keeps the default map", async ({ browser, baseURL }) => {
  test.skip(!flagOff, "run with LOFT_FEATURES_STUDIO_DESIGNS=false");
  const admin = await ApiSession.admin();
  const owner = await listener(browser, baseURL, "기본디자인", "design-off");
  const room = await allocate(owner.page, admin, `${prefix}off`);
  await enter(owner.page, room);
  expect((await refused(owner.page, "/api/me/studio/design", "live")).status()).toBe(404);
  expect((await mapView(owner.page))?.mapId).toBe("studio");
});
