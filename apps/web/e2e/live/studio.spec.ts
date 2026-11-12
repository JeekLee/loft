import { panelText, floorText } from "../shell";
import type { ServerMessage } from "@loft/protocol";
import { expect, type Page, test } from "@playwright/test";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { E2E_ADMIN_EMAIL } from "./admin-email";
import { devLogin, fetchViewer } from "./dev-login";
import { ApiSession, approveByName, BotSocket, revokeAllNamed } from "./live-client";
import { worldLocation } from "./support/settings";
import {
  avatarOf,
  bubblesOn,
  clickDoor,
  clickMap,
  mapView,
  newPage,
  onboardThroughScreens,
  openElevator,
  pageApi,
  recordWire,
  rideTo,
  say,
  troubleOf,
} from "./world-page";

// Live (M4 S8): studios through the real server, the real studio BC and the world actor's rooms. The plan's list:
// the allocation flow with the applicant's notices, two browsers inside and outside a studio (a wire-level barrier
// proves nothing of the room reaches the corridor), the lock and its password, capacity 8 (bot sockets fill it),
// a new floor once every slot is taken, and giving a studio back. Every studio a scenario creates is named with
// PREFIX and revoked at the end, so a rerun on the same server starts from the same empty slots.

const PREFIX = "E2E ";
const t = (template: string, values: Record<string, string | number>) =>
  Object.entries(values).reduce((text, [key, value]) => text.replaceAll(`{{${key}}}`, String(value)), template);

const runId = () => Math.random().toString(36).slice(2, 6);

/** The viewer's studio as the board application reads it (`GET /api/me/studio`). */
async function myStudio(page: Page) {
  const response = await page.request.get("/api/me/studio");
  expect(response.ok()).toBe(true);
  return (await response.json()) as {
    studio: { id: string; name: string; floor: number; slot: number; locked: boolean } | null;
    notices: { id: string; kind: string }[];
  };
}

const slotOf = async (page: Page, slot: number) => (await mapView(page))?.slots.find((s) => s.slot === slot) ?? null;

/** A direct reply as its case, or the error code for an Error. */
const replyOf = (m: ServerMessage) => (m.body.case === "error" ? m.body.value.code : m.body.case);

const noticeRegion = (page: Page) => page.getByRole("region", { name: ko.studio.notice.region });

/** Frames of `frames` (from `from` on) that carry anything of `userId` or of a studio room. */
function roomLeaks(frames: readonly ServerMessage[], from: number, userId: string) {
  const leaks = frames.slice(from).filter((f) => {
    if (f.scope?.studioId) return true;
    switch (f.body.case) {
      case "chatBubble":
      case "emote":
        return f.body.value.userId === userId;
      case "positionsBatch":
        return f.body.value.positions.some((p) => p.userId === userId);
      case "presenceJoined":
        return f.body.value.presence?.userId === userId;
      default:
        return false;
    }
  });
  // Compact, readable on failure: case, seq and scope.
  return leaks.map((f) => `${f.body.case ?? "?"} seq=${f.seq} floor=${f.scope?.floorId ?? ""} studio=${f.scope?.studioId ?? ""}`);
}

async function openComputer(page: Page, owner: boolean) {
  await clickMap(page, 126, 65);
  await expect(page.getByRole("dialog", { name: owner ? ko.computer.manageTitle : ko.computer.infoTitle })).toBeVisible({ timeout: 15_000 });
}

test.afterAll(async () => {
  await revokeAllNamed(await ApiSession.admin(), PREFIX);
});

test("apply, approve, notice; two people inside and outside; lock and password; revoke", async ({ browser, baseURL }) => {
  test.setTimeout(240_000);
  const run = runId();
  let studioName = `${PREFIX}${run} 다락`;
  const a = await newPage(browser, baseURL);
  const b = await newPage(browser, baseURL);
  const bWire = recordWire(b);
  const aId = await onboardThroughScreens(a, `주인${run}`, "owner");
  const bId = await onboardThroughScreens(b, `손님${run}`, "guest");

  // The admin's screen: the bootstrap email signs in as ADMIN.
  await ApiSession.admin(); // onboards the admin account the first time
  const adminPage = await newPage(browser, baseURL);
  await devLogin(adminPage, E2E_ADMIN_EMAIL);
  expect((await fetchViewer(adminPage)).onboarding).toBe("COMPLETE");

  // Application setup uses HTTP here; the board UI path is covered by board.spec.ts (M11 N3).
  expect((await pageApi(a, "POST", "/api/studio-applications", { name: studioName, intro: "" })).ok()).toBe(true);
  await a.goto("/");
  await expect(a.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open", { timeout: 15_000 });

  // The admin approves it on /admin; A receives its notification-backed card and reads it.
  await adminPage.goto("/admin");
  await adminPage.getByRole("button", { name: t(ko.admin.applications.approveLabel, { name: studioName }) }).click();
  await expect.poll(async () => (await myStudio(a)).studio?.name, { timeout: 15_000 }).toBe(studioName);
  const { studio } = await myStudio(a);
  const floor = studio?.floor ?? 0;
  const slot = studio?.slot ?? 0;
  const location = t(ko.studio.location, { floor, slot });
  await expect(adminPage.getByText(t(ko.admin.applications.approved, { name: studioName, location }))).toBeVisible();
  const approved = noticeRegion(a).getByRole("article").filter({ hasText: ko.studio.notice.approved.title });
  await expect(approved).toBeVisible({ timeout: 15_000 });
  await expect(approved.getByText(t(ko.studio.notice.approved.body, { name: studioName, location }))).toBeVisible();
  await approved.getByRole("button", { name: ko.studio.notice.ack }).click();
  await expect(approved).toHaveCount(0);
  const inbox = await a.request.get("/api/me/notifications");
  expect(inbox.ok()).toBe(true);
  const notifications = await inbox.json() as { items: { kind: string; read: boolean; studio: { name: string } | null }[] };
  expect(notifications.items.find(item => item.kind === "STUDIO_APPROVED" && item.studio?.name === studioName)?.read).toBe(true);
  // R4 keeps legacy notices untouched for the flag-off fallback this release.
  expect((await myStudio(a)).notices.some(item => item.kind === "APPROVED")).toBe(true);

  // Both ride to the studio's floor: its door is in use and its plate shows the name.
  await rideTo(a, floor);
  await rideTo(b, floor);
  for (const page of [a, b]) {
    await expect.poll(async () => (await slotOf(page, slot))?.sprite ?? "").toMatch(/^studio-door-occupied/u);
    expect((await slotOf(page, slot))?.nameplate.startsWith(studioName.slice(0, 4))).toBe(true);
  }
  await expect.poll(async () => (await avatarOf(b, aId)) !== null, { timeout: 15_000 }).toBe(true);

  // A goes in: the studio map with its name; B, in the corridor, sees A leave.
  const beforeEntry = bWire.length;
  await clickDoor(a, { slot });
  await expect.poll(async () => (await mapView(a))?.mapId, { timeout: 15_000 }).toBe("studio");
  await expect(worldLocation(a).getByText(studioName)).toBeVisible();
  await expect.poll(async () => await avatarOf(b, aId)).toBeNull();
  const leftAt = bWire.findIndex((f, i) => i >= beforeEntry && f.body.case === "presenceLeft" && f.body.value.userId === aId);
  expect(leftAt, "B received A's PresenceLeft").toBeGreaterThanOrEqual(0);

  // Inside, A walks, talks and emotes. A draws its own bubble, so the actor has broadcast it to the room; then B
  // speaks in the corridor as the barrier. Once B has its own bubble, any leaked room frame would be there too.
  await clickMap(a, 80, 176);
  await expect.poll(async () => {
    const self = await avatarOf(a, aId);
    return self !== null && Math.abs(self.x - 80) <= 4 && Math.abs(self.y - 176) <= 4;
  }).toBe(true);
  const inside = "작업실 안에서만 들리는 말";
  await say(a, inside);
  await expect.poll(async () => (await avatarOf(a, aId))?.bubble).toBe(inside);
  await a.getByRole("button", { name: ko.world.emote.thumbsUp }).click();
  await expect.poll(async () => (await avatarOf(a, aId))?.emote).toBe("👍");
  const corridor = "복도 장벽";
  await say(b, corridor);
  await expect.poll(() => bubblesOn(bWire, corridor, bId).length).toBe(1);
  expect(roomLeaks(bWire, leftAt + 1, aId), "nothing of the room reached B in the corridor").toEqual([]);

  // B comes in (unlocked: no password): both inside see each other, and A's words reach B now.
  await clickDoor(b, { slot });
  await expect.poll(async () => (await mapView(b))?.mapId, { timeout: 15_000 }).toBe("studio");
  await expect.poll(async () => (await avatarOf(b, aId)) !== null).toBe(true);
  await expect.poll(async () => (await avatarOf(a, bId)) !== null).toBe(true);
  // The right panel lists the studio's people (only them). With M5 playback on, the queue tab is the default inside
  // a studio (plan P8): the people tab first.
  const panel = b.getByRole("complementary", { name: panelText("label") });
  await panel.getByRole("tab", { name: new RegExp(`^${ko.world.people.tab}`, "u") }).click();
  const studioPeople = panel.getByRole("list", { name: ko.world.people.listLabelStudio });
  await expect(studioPeople.getByText(`주인${run}`, { exact: true })).toBeVisible();
  await expect(studioPeople.getByRole("listitem")).toHaveCount(2);
  const together = "같이 있으니 들려요";
  await say(a, together);
  await expect.poll(async () => (await avatarOf(b, aId))?.bubble).toBe(together);

  // The guest opens the real laptop and sees read-only owner identity and live room presences.
  await openComputer(b, false);
  const info = b.getByRole("dialog", { name: ko.computer.infoTitle });
  await expect(info.getByText(`주인${run}#`, { exact: false })).toBeVisible();
  await expect(info.getByRole("listitem")).toHaveCount(2);
  await expect(info.getByRole("textbox")).toHaveCount(0);
  await b.keyboard.press("Escape");

  // B leaves through the glass door: back in the corridor in front of the studio's door.
  await clickDoor(b, { target: "exit" });
  await expect.poll(async () => (await mapView(b))?.mapId, { timeout: 15_000 }).toBe("floor-template");

  // The owner locks it (A stays inside: a lock only stops new entries). B's door turns locked; the server asks B
  // for the password (STU-002), refuses a wrong one (STU-003) and lets the right one in.
  await openComputer(a, true);
  const management = a.getByRole("dialog", { name: ko.computer.manageTitle });
  studioName = `${PREFIX}${run} 믹스`;
  await management.getByLabel(ko.computer.renameLabel).fill(studioName);
  await management.getByRole("button", { name: ko.studio.owner.rename.submit }).click();
  await expect(management.getByRole("status").filter({ hasText: studioName })).toHaveText(ko.studio.owner.rename.done.replace("{{name}}", studioName));
  await management.getByLabel(ko.studio.owner.lock.newPassword).fill("4321");
  await management.getByRole("button", { name: ko.computer.lockSet }).click();
  await expect(management.getByRole("button", { name: ko.studio.owner.lock.change })).toBeVisible();
  await management.getByRole("slider").fill("800");
  await management.getByRole("button", { name: ko.settings.studio.delay.save }).click();
  await expect(management.getByText(ko.settings.studio.delay.saved.replace("{{seconds}}", "0.80"))).toBeVisible();
  await a.keyboard.press("Escape");
  await expect.poll(async () => (await slotOf(b, slot))?.sprite ?? "", { timeout: 15_000 }).toMatch(/^studio-door-locked/u);
  await expect((worldLocation(a).getByRole("img", { name: ko.world.studio.locked }))).toBeVisible({ timeout: 15_000 });
  expect((await mapView(a))?.mapId).toBe("studio");
  await clickDoor(b, { slot });
  const dialog = b.getByRole("dialog", { name: t(ko.world.studio.password.title, { name: studioName }) });
  await expect(dialog).toBeVisible({ timeout: 15_000 });
  await dialog.getByLabel(ko.world.studio.password.label).fill("0000");
  await dialog.getByRole("button", { name: ko.world.studio.password.submit }).click();
  await expect(dialog.getByRole("alert")).toHaveText(ko.world.studio.error.wrongPassword);
  await dialog.getByLabel(ko.world.studio.password.label).fill("4321");
  await dialog.getByRole("button", { name: ko.world.studio.password.submit }).click();
  await expect(dialog).toHaveCount(0);
  await expect.poll(async () => (await mapView(b))?.mapId, { timeout: 15_000 }).toBe("studio");

  // The owner needs no password: A steps out and back in with no dialog.
  await clickDoor(a, { target: "exit" });
  await expect.poll(async () => (await mapView(a))?.mapId, { timeout: 15_000 }).toBe("floor-template");
  await clickDoor(a, { slot });
  await expect.poll(async () => (await mapView(a))?.mapId, { timeout: 15_000 }).toBe("studio");
  await expect(a.getByRole("dialog")).toHaveCount(0);

  await openComputer(a, true);
  await openComputer(b, false);

  // The admin revokes it with a reason: everyone inside comes out at the door ("작업실이 닫혔어요"), the door is
  // empty, and A gets the revoke notice with the reason.
  await adminPage.getByRole("tab", { name: ko.admin.tabs.studios }).click();
  await adminPage.getByRole("button", { name: t(ko.admin.studios.revokeLabel, { name: studioName }) }).click();
  const revoke = adminPage.getByRole("dialog", { name: t(ko.admin.studios.revokeTitle, { name: studioName }) });
  await revoke.getByRole("textbox", { name: ko.admin.reason.label }).fill("e2e 회수 사유");
  await revoke.getByRole("button", { name: ko.admin.reason.submitRevoke }).click();
  await expect(adminPage.getByText(t(ko.admin.studios.revoked, { name: studioName }))).toBeVisible();
  for (const page of [a, b]) {
    await expect(page.getByRole("dialog")).toHaveCount(0);
    if (page === b) await expect(page.getByText(ko.world.studio.closed)).toBeVisible({ timeout: 15_000 });
    await expect.poll(async () => (await mapView(page))?.mapId).toBe("floor-template");
    await expect.poll(async () => (await slotOf(page, slot))?.sprite).toBe("studio-door-empty");
  }
  const revoked = noticeRegion(a).getByRole("article").filter({ hasText: ko.studio.notice.revoked.title });
  await expect(revoked).toBeVisible({ timeout: 15_000 });
  await expect(revoked.getByText(t(ko.studio.notice.reason, { reason: "e2e 회수 사유" }))).toBeVisible();
  await revoked.getByRole("button", { name: ko.studio.notice.ack }).click();
  await expect(revoked).toHaveCount(0);
  // The persistent acknowledgement defers the owner's transient closed notice.
  await expect(a.getByText(ko.world.studio.closed)).toBeVisible();
  expect((await myStudio(a)).studio).toBeNull();

  // Only the refusals provoked on purpose: no corrections, gaps, out-of-scope events or other errors.
  expect(await troubleOf(a)).toEqual([]);
  expect(await troubleOf(b, ["STU-002", "STU-003"])).toEqual([]);
  for (const page of [a, b, adminPage]) await page.context().close();
});

test("capacity 8: seven bots and a browser fill a public studio, the ninth is refused and stays connected", async ({ browser, baseURL }) => {
  test.setTimeout(180_000);
  const run = runId();
  // Bots join floor 1 at the spawn (hall-1f), next to the public studio doors.
  const sessions = await Promise.all(Array.from({ length: 8 }, (_, i) => ApiSession.onboarded(`봇${run}${i}`)));
  const bots = await Promise.all(sessions.map((s) => BotSocket.join(s)));
  const [ninth, ...seven] = bots as [BotSocket, ...BotSocket[]];
  // From the spawn they step left to (3, 4), the cell under public-studio:1: in the door's reach.
  await Promise.all(bots.map((bot) => bot.walkTo(112, 144)));
  for (const bot of seven) {
    expect(replyOf(await bot.enter("public-1")), "a bot enters public-1").toBe("studioEntered");
  }

  // The browser is the eighth: it goes in through the door and sees all eight inside.
  const c = await newPage(browser, baseURL);
  const cId = await onboardThroughScreens(c, `팔번${run}`, "eighth");
  await clickDoor(c, { target: "public-studio:1" });
  await expect.poll(async () => (await mapView(c))?.mapId, { timeout: 15_000 }).toBe("studio");
  await expect(worldLocation(c).getByText("공개 작업실 1")).toBeVisible();
  await expect
    .poll(async () => (await mapView(c))?.avatars.map((v) => v.userId).sort(), { timeout: 15_000 })
    .toEqual([cId, ...seven.map((bot) => bot.userId)].sort());

  // The ninth bot is refused (STU-001) and its socket stays open and served.
  const refused = await ninth.enter("public-1");
  expect(replyOf(refused)).toBe("STU-001");
  await ninth.ping();
  expect(ninth.closed).toBe(false);

  // Someone in their disconnect grace still counts: a bot's socket drops, the ninth is still refused.
  const dropped = seven[0] as BotSocket;
  dropped.close();
  await expect.poll(() => dropped.closed).toBe(true);
  const stillFull = await ninth.enter("public-1");
  expect(replyOf(stillFull)).toBe("STU-001");

  // A browser at the door is told the studio is full and stays in the hall.
  const d = await newPage(browser, baseURL);
  await onboardThroughScreens(d, `구번${run}`, "ninth");
  await clickDoor(d, { target: "public-studio:1" });
  await expect(d.getByText(ko.world.studio.error.full)).toBeVisible({ timeout: 15_000 });
  expect((await mapView(d))?.mapId).toBe("hall-1f");

  // Everyone leaves, so a rerun finds the studio empty: the dropped bot comes back within its grace (its room
  // again) and walks out; the others walk out; the browser leaves through the glass door.
  const back = await BotSocket.join(sessions[1] as ApiSession);
  expect(back.frames.some((f) => f.body.case === "studioEntered"), "a reconnect within the grace resumes in the room").toBe(true);
  for (const bot of [back, ...seven.slice(1)]) expect((await bot.leave()).body.case).toBe("studioExited");
  await clickDoor(c, { target: "exit" });
  await expect.poll(async () => (await mapView(c))?.mapId, { timeout: 15_000 }).toBe("hall-1f");
  for (const bot of [back, ...bots]) bot.close();
  expect(await troubleOf(c)).toEqual([]);
  expect(await troubleOf(d, ["STU-001"])).toEqual([]);
  await c.context().close();
  await d.context().close();
});

test("a new floor once every slot is taken (5th approval on a fresh server = floor 3), live in the elevator; giving back", async ({ browser, baseURL }) => {
  test.setTimeout(240_000);
  const run = runId();
  const admin = await ApiSession.admin();

  // How many slots are free now: 4 per studio floor (FloorList) minus the allocated studios.
  const lister = await BotSocket.join(await ApiSession.onboarded(`층봇${run}`));
  lister.send({ case: "listFloors", value: {} });
  const list = await lister.next((m) => m.body.case === "floorList");
  const floors = list.body.case === "floorList" ? list.body.value.floors.map((f) => f.number).filter((n) => n >= 2) : [];
  lister.close();
  const top = Math.max(...floors);
  const allocated = (await admin.ok<{ kind: string }[]>("GET", "/api/admin/studios")).filter((s) => s.kind === "ALLOCATED");
  const free = floors.length * 4 - allocated.length;
  expect(free, "slots free before the scenario").toBeGreaterThanOrEqual(0);

  // Applicants fill every free slot, lowest floor and slot first.
  const filled: { floor: number; slot: number }[] = [];
  for (let i = 0; i < free; i++) {
    const name = `${PREFIX}${run} 칸${i}`;
    const applicant = await ApiSession.onboarded(`칸${run}${i}`);
    await applicant.ok("POST", "/api/studio-applications", { name, intro: "" });
    filled.push(await approveByName(admin, name));
  }
  const order = (s: { floor: number; slot: number }) => s.floor * 10 + s.slot;
  expect(filled.map(order), "lowest floor and slot first").toEqual([...filled.map(order)].sort((x, y) => x - y));
  expect(filled.every((s) => s.floor <= top)).toBe(true);

  // E applies last, with the elevator open: the approval adds floor top+1, slot 1, and the open list shows it live.
  const e = await newPage(browser, baseURL);
  const eId = await onboardThroughScreens(e, `새층${run}`, "newfloor");
  const name = `${PREFIX}${run} 새층`;
  await pageApi(e, "POST", "/api/studio-applications", { name, intro: "" });
  const elevator = await openElevator(e);
  const newFloor = elevator.getByRole("button", { name: t(ko.world.elevator.go, { number: top + 1 }) });
  await expect(newFloor).toHaveCount(0);
  const last = await approveByName(admin, name);
  expect(last).toMatchObject({ floor: top + 1, slot: 1 });
  if (floors.length === 1 && allocated.length === 0) expect(last.floor, "fresh server: the 5th approval opens floor 3").toBe(3);
  await expect(newFloor).toBeVisible({ timeout: 15_000 });
  await newFloor.click();
  await expect(worldLocation(e).getByText(floorText(top + 1))).toBeVisible({ timeout: 15_000 });
  await expect.poll(async () => (await slotOf(e, 1))?.sprite ?? "", { timeout: 15_000 }).toMatch(/^studio-door-occupied/u);

  // E goes in, then gives the studio back from the computer (confirm dialog); E stands in the corridor
  // of that floor (out at the door) and the door is empty again.
  await clickDoor(e, { slot: 1 });
  await expect.poll(async () => (await mapView(e))?.mapId, { timeout: 15_000 }).toBe("studio");
  // Open the in-room laptop without leaving the live world connection.
  await openComputer(e, true);
  await e.getByRole("button", { name: ko.computer.giveBack }).click();
  const confirm = e.getByRole("dialog", { name: ko.studio.owner.giveBack.title });
  await confirm.getByRole("button", { name: ko.computer.confirmReturn }).click();
  await expect(e.getByRole("dialog")).toHaveCount(0);
  expect((await myStudio(e)).studio).toBeNull();
  await expect(worldLocation(e).getByText(floorText(top + 1))).toBeVisible({ timeout: 15_000 });
  await expect.poll(async () => (await slotOf(e, 1))?.sprite ?? "", { timeout: 15_000 }).toBe("studio-door-empty");
  await expect.poll(async () => (await avatarOf(e, eId)) !== null).toBe(true);
  expect(await troubleOf(e)).toEqual([]);
  await e.context().close();
});
