import { ClientMessageSchema, fromBinary, ServerMessageSchema } from "@loft/protocol";
import { type Page } from "@playwright/test";
import { expect, test } from "./support/diagnostics";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { ApiSession, approveByName, revokeAllNamed } from "./live-client";
import { clickDoor, clickMap, mapView, newPage, onboardThroughScreens, pageApi, recordWire, rideTo, troubleOf } from "./world-page";
import { worldLocation } from "./support/settings";

// A single ordered journal bounds both directions at the destination response. Store only
// command/event names and target IDs: password payloads never enter this journal.
function recordVisitTraffic(page: Page) {
  const traffic: { direction: "sent" | "received"; kind: string; target?: string }[] = [];
  page.on("websocket", socket => {
    if (!new URL(socket.url()).pathname.endsWith("/ws")) return;
    socket.on("framesent", ({ payload }) => {
      if (typeof payload === "string") return;
      const { body } = fromBinary(ClientMessageSchema, new Uint8Array(payload));
      traffic.push({ direction: "sent", kind: body.case ?? "unknown", target: body.case === "visitFriendStudio" ? body.value.friendUserId : undefined });
    });
    socket.on("framereceived", ({ payload }) => {
      if (typeof payload === "string") return;
      const { body } = fromBinary(ServerMessageSchema, new Uint8Array(payload));
      traffic.push({ direction: "received", kind: body.case ?? "unknown", target: body.case === "studioEntered" ? body.value.studio?.studioId : undefined });
    });
  });
  return traffic;
}

async function friends(page: Page) {
  const expand = page.getByRole("button", { name: "패널 펼치기" });
  if (await expand.isVisible()) await expand.click();
  await page.getByRole("tab", { name: /친구/u }).click();
  return page.getByRole("tabpanel");
}

for (const phone of [false, true]) {
  test.describe(phone ? "phone" : "desktop", () => {
    test.use({ actionTimeout: 15_000 });
    test("friend studio visits: cross-floor and room-to-room, password, regular and refusal", async ({ browser, baseURL }) => {
      test.setTimeout(180_000);
      const run = Math.random().toString(36).slice(2, 7);
      const prefix = `E2E L ${run} `;
      const admin = await ApiSession.admin();
      // newPage makes its own context; explicitly set phone geometry on its context.
      const a = phone ? await (await browser.newContext({ baseURL, viewport: { width: 412, height: 915 }, isMobile: true, hasTouch: true })).newPage() : await newPage(browser, baseURL);
      const b = await newPage(browser, baseURL);
      const wire = recordWire(a);
      const traffic = recordVisitTraffic(a);
      const bName = `달${run}`;
      try {
        const aId = await onboardThroughScreens(a, `별${run}`, "visit-a");
        const bId = await onboardThroughScreens(b, bName, "visit-b");
        const name = `${prefix}믹스`;
        expect((await pageApi(b, "POST", "/api/studio-applications", { name, intro: "" })).ok()).toBe(true);
        const studio = await approveByName(admin, name);
        expect(studio.floor).toBeGreaterThan(1);
        expect((await pageApi(a, "POST", "/api/friends/requests", { userId: bId })).ok()).toBe(true);
        expect((await pageApi(b, "POST", `/api/friends/requests/${aId}/accept`)).ok()).toBe(true);
        // B sees a friend without an allocated studio: neither row nor menu offers a visit.
        const bPanel = await friends(b);
        await expect(bPanel.getByRole("button", { name: `별${run} 메뉴` })).toBeVisible();
        await expect(bPanel.getByRole("button", { name: ko.friends.visit, exact: true })).toHaveCount(0);
        await bPanel.getByRole("button", { name: `별${run} 메뉴` }).click();
        await expect(b.getByRole("menu")).toBeVisible();
        await expect(b.getByRole("menuitem", { name: ko.friends.visitStudio })).toHaveCount(0);
        await b.keyboard.press("Escape");

        const visit = async () => {
          const panel = await friends(a);
          await expect(panel.getByRole("button", { name: `${bName} 메뉴` })).toBeVisible();
          if (phone) {
            await panel.getByRole("listitem").filter({ has: a.getByRole("button", { name: `${bName} 메뉴` }) }).getByRole("button").first().click();
          }
          // Start immediately before the visit action, after opening the phone row sheet.
          const start = traffic.length;
          if (phone) await a.getByRole("dialog").getByRole("button", { name: ko.friends.visitStudio }).click();
          else await panel.getByRole("button", { name: ko.friends.visit, exact: true }).click();
          return start;
        };
        const assertDirectVisit = async (start: number) => {
          const destination = () => traffic.findIndex((event, index) => index >= start && event.direction === "received" && event.kind === "studioEntered" && event.target === studio.studioId);
          await expect.poll(destination, { timeout: 15_000 }).toBeGreaterThanOrEqual(start);
          // Ignore later traffic even if rendering the room takes longer than its entry response.
          const scoped = traffic.slice(start, destination() + 1);
          expect(scoped.filter(event => event.direction === "sent" && event.kind === "visitFriendStudio")).toEqual([
            { direction: "sent", kind: "visitFriendStudio", target: bId },
          ]);
          expect(scoped.filter(event => event.direction === "sent" && ["move", "enterStudio", "leaveStudio", "useElevator"].includes(event.kind)), "visit sends no walking, door, exit or elevator commands").toEqual([]);
          expect(scoped.filter(event => event.direction === "received" && ["floorChanged", "studioExited"].includes(event.kind)), "visit has no intermediate floor or corridor transition").toEqual([]);
        };
        const entered = async (from: number) => {
          await expect.poll(() => wire.slice(from).filter(m => m.body.case === "studioEntered" && m.body.value.studio?.studioId === studio.studioId).length, { timeout: 15_000 }).toBe(1);
          await expect.poll(async () => (await mapView(a))?.mapId).toBe("studio");
          await expect(worldLocation(a).getByText(name, { exact: true })).toBeVisible();
          if (phone && await a.getByRole("button", { name: ko.shell.panelClose }).isVisible()) {
            await a.getByRole("button", { name: ko.shell.panelClose }).click();
          }
          await expect(a.getByRole("dialog")).toHaveCount(0);
        };
        expect((await mapView(a))?.mapId).toBe("hall-1f");
        let from = wire.length;
        const fromHall = await visit();
        await entered(from);
        await assertDirectVisit(fromHall);
        // Go to another room through its ordinary door, then visit without leaving that room first.
        await clickDoor(a, { target: "exit" });
        await expect.poll(async () => (await mapView(a))?.mapId).toBe("floor-template");
        await rideTo(a, 1);
        await clickDoor(a, { target: "public-studio:1" });
        await expect.poll(async () => (await mapView(a))?.mapId).toBe("studio");
        from = wire.length;
        const fromRoom = await visit();
        await entered(from);
        await assertDirectVisit(fromRoom);
        expect((await pageApi(b, "PUT", "/api/me/studio/lock", { password: "4321" })).ok()).toBe(true);
        await clickDoor(a, { target: "exit" });
        await expect.poll(async () => (await mapView(a))?.mapId).toBe("floor-template");
        const before = await mapView(a);
        from = wire.length;
        await visit();
        const dialog = a.getByRole("dialog", { name: `${bName}의 ${name}`, exact: true });
        await expect(dialog).toBeVisible();
        await expect(dialog.getByText(`${studio.floor}F · 잠겨 있어요`, { exact: true })).toBeVisible();
        await dialog.getByLabel(ko.world.studio.password.label).fill("0000");
        await dialog.getByRole("button", { name: ko.world.studio.password.submit }).click();
        await expect(dialog.getByRole("alert")).toHaveText(ko.world.studio.error.wrongPassword);
        expect((await mapView(a))?.mapId).toBe(before?.mapId);
        expect((await mapView(a))?.avatars.find(p => p.userId === aId)).toMatchObject(before!.avatars.find(p => p.userId === aId)!);
        expect(wire.slice(from).some(m => m.body.case === "studioEntered")).toBe(false);
        await dialog.getByLabel(ko.world.studio.password.label).fill("4321");
        await dialog.getByRole("button", { name: ko.world.studio.password.submit }).click();
        await entered(from);
        expect((await pageApi(b, "POST", "/api/me/studio/regulars", { userId: aId })).ok()).toBe(true);
        await clickDoor(a, { target: "exit" });
        await expect.poll(async () => (await mapView(a))?.mapId).toBe("floor-template");
        from = wire.length;
        await visit();
        await entered(from);
        expect(wire.slice(from).filter(m => m.body.case === "error")).toEqual([]);
        if (!phone) {
          await rideTo(b, studio.floor);
          await clickDoor(b, { slot: studio.slot });
          await expect.poll(async () => (await mapView(b))?.mapId).toBe("studio");
          await clickMap(b, 128, 71);
          const management = b.getByRole("dialog", { name: ko.computer.manageTitle });
          await expect(management).toBeVisible();
          await management.getByRole("tab", { name: ko.management.tabs.kick }).click();
          await management.getByRole("radio", { name: new RegExp(`^별${run}#`, "u") }).check();
          await management.getByRole("combobox", { name: ko.management.kick.when }).selectOption("10");
          await management.getByRole("button", { name: ko.management.kick.continue }).click();
          await b.getByRole("dialog", { name: /내보낼까요/u }).getByRole("button", { name: ko.management.kick.immediate, exact: true }).click();
          await expect(a.getByText(ko.management.notice.kicked, { exact: true })).toBeVisible();
          await expect.poll(async () => (await mapView(a))?.mapId).toBe("floor-template");
          // mapId changes before Phaser draws the new avatars; wait for the authoritative exit spot.
          const exit = wire.findLast(message => message.body.case === "studioExited");
          const spot = exit?.body.case === "studioExited" ? exit.body.value.snapshot?.presences.find(person => person.userId === aId) : undefined;
          expect(spot, "kick response includes the corridor placement").toBeDefined();
          await expect.poll(async () => {
            const avatar = (await mapView(a))?.avatars.find(person => person.userId === aId);
            return avatar !== undefined && Math.abs(avatar.x - spot!.x) <= 1 && Math.abs(avatar.y - spot!.y) <= 1;
          }, { message: "kicked avatar is drawn and settled at the exit spot" }).toBe(true);
          const position = (await mapView(a))?.avatars.find(p => p.userId === aId);
          from = wire.length;
          await visit();
          await expect(a.getByText(ko.management.notice.banned.replace("{{minutes}}", "10"), { exact: true })).toBeVisible();
          expect((await mapView(a))?.mapId).toBe("floor-template");
          expect((await mapView(a))?.avatars.find(p => p.userId === aId)).toMatchObject(position!);
          expect(wire.slice(from).some(m => m.body.case === "studioEntered")).toBe(false);
          await expect(a.getByRole("dialog")).toHaveCount(0);
        }
        expect(await troubleOf(a, ["STU-002", "STU-003", "STU-024"])).toEqual([]);
      } finally {
        try {
          await Promise.all([a.context().close(), b.context().close()]);
        } finally {
          await revokeAllNamed(admin, prefix);
        }
      }
    });
  });
}
