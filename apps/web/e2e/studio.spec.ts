import { clickVisibleMap, floorText } from "./shell";
import {
  ClientMessageSchema,
  create,
  Facing,
  fromBinary,
  type ServerMessage,
  ServerMessageSchema,
  StudioExitReason,
  StudioKind,
  StudioSlotState,
  toBinary,
} from "@loft/protocol";
import { expect, type Page, test } from "@playwright/test";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { answerPing } from "./pong";

// Hermetic (no server, VITE_FEATURE_STUDIOS=true): /ws is answered here. M4 S6: floor 2 doors drawn by slot
// state with name plates, a locked studio asks for its password, the studio map and its name, and leaving
// through the glass door. Phone width (390×844): the dialog's controls are touch-sized.
test.use({ viewport: { width: 390, height: 844 } });

const me = (x: number, y: number) => ({
  userId: "me",
  displayName: "루나",
  tag: "1234",
  x,
  y,
  facing: Facing.DOWN,
  appearance: avatarManifest.default,
});
const secret = {
  studioId: "s-secret",
  name: "비밀 작업실",
  ownerUserId: "garam",
  locked: true,
  floorId: "2",
  slot: 2,
  kind: StudioKind.ALLOCATED,
};
const floor2Slots = [
  { slot: 1, state: StudioSlotState.OCCUPIED, name: "솔의 방", studioId: "s-sol", online: 1 },
  { slot: 2, state: StudioSlotState.LOCKED, name: "비밀 작업실", studioId: "s-secret", online: 0 },
  { slot: 3, state: StudioSlotState.EMPTY, name: "", studioId: "", online: 0 },
  { slot: 4, state: StudioSlotState.EMPTY, name: "", studioId: "", online: 0 },
];
const floor2 = (x: number, y: number) => ({
  seq: 1n,
  selfUserId: "me",
  floor: { floorId: "2", number: 2, mapId: "floor-template" },
  presences: [me(x, y)],
  slots: floor2Slots,
});

test.beforeEach(async ({ page }) => {
  await page.route("**/api/me", (route) =>
    route.fulfill({
      json: {
        id: "0190f5a2-7b3c-7def-8000-000000000001",
        email: "luna@example.com",
        role: "USER",
        nickname: { name: "루나", tag: "1234", display: "루나#1234" },
        avatar: avatarManifest.default,
        onboarding: "COMPLETE",
      },
    }),
  );
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.routeWebSocket(/\/ws$/, (ws) => {
    const send = (message: ServerMessage) => ws.send(Buffer.from(toBinary(ServerMessageSchema, message)));
    const enterAttempts: string[] = [];
    ws.onMessage((data) => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
      const body = message.body;
      if (body.case === "joinWorld") {
        send(create(ServerMessageSchema, { scope: { worldId: "loft", floorId: "2" }, body: { case: "snapshot", value: floor2(240, 144) } }));
      } else if (body.case === "enterStudio") {
        enterAttempts.push(body.value.password);
        if (body.value.studioId !== "s-secret" || body.value.password !== "1234") {
          const code = body.value.password === "" ? "STU-002" : "STU-003";
          send(create(ServerMessageSchema, { body: { case: "error", value: { code, message: code } } }));
          return;
        }
        send(
          create(ServerMessageSchema, {
            scope: { worldId: "loft", studioId: "s-secret" },
            body: {
              case: "studioEntered",
              value: {
                studio: secret,
                snapshot: {
                  seq: 1n,
                  selfUserId: "me",
                  floor: { floorId: "2", number: 2, mapId: "studio" },
                  presences: [me(208, 112), { ...me(80, 144), userId: "garam", displayName: "가람" }],
                  studio: secret,
                },
              },
            },
          }),
        );
      } else if (body.case === "leaveStudio") {
        send(
          create(ServerMessageSchema, {
            scope: { worldId: "loft", floorId: "2" },
            body: {
              case: "studioExited",
              value: { studioId: "s-secret", reason: StudioExitReason.LEFT, snapshot: { ...floor2(240, 112), seq: 2n } },
            },
          }),
        );
      }
    });
  });
});

type View = {
  mapId: string | null;
  camera: { viewport: { x: number } } | null;
  slots: { slot: number; sprite: string; nameplate: string }[];
};
const mapView = (page: Page) =>
  page.evaluate(() => (globalThis as { __LOFT_E2E__?: { mapView?: () => unknown } }).__LOFT_E2E__?.mapView?.() as View | null ?? null);
/** Clicks a map pixel (the camera follows the viewer, so it is computed right before the click). */
async function clickMap(page: Page, x: number, y: number) {
  if (test.info().config.metadata.uiV2) return clickVisibleMap(page, x, y);
  const point = await page.evaluate(
    ([px, py]) =>
      (globalThis as { __LOFT_E2E__?: { mapToClient?: (x: number, y: number) => { x: number; y: number } | null } }).__LOFT_E2E__?.mapToClient?.(
        px!,
        py!,
      ) ?? null,
    [x, y],
  );
  expect(point).not.toBeNull();
  await page.mouse.click(point!.x, point!.y);
}

test("floor doors by slot state, the locked studio's password dialog, the studio map and leaving", async ({ page }) => {
  await page.goto("/");
  const map = page.getByRole("region", { name: ko.world.map.region });
  const location = test.info().config.metadata.uiV2 ? page.locator("[data-shell-location]") : map;
  await expect(location.getByText(floorText(2), { exact: true })).toBeVisible();

  // Door sprites by state + plate colour (R3), the names on the plates.
  await expect
    .poll(async () => (await mapView(page))?.slots.map((s) => s.sprite))
    .toEqual(["studio-door-occupied", "studio-door-locked-mint", "studio-door-empty", "studio-door-empty"]);
  const plates = (await mapView(page))!.slots.map((s) => s.nameplate);
  expect(plates[0]!.startsWith("솔")).toBe(true);
  expect(plates[1]!.startsWith("비밀")).toBe(true);
  expect(plates.slice(2)).toEqual(["", ""]);

  // The locked door: walk there, the server says locked, the dialog asks for the password.
  await clickMap(page, 240, 70);
  const dialog = page.getByRole("dialog", { name: "비밀 작업실 비밀번호" });
  await expect(dialog).toBeVisible();
  const input = dialog.getByLabel(ko.world.studio.password.label);
  const submit = dialog.getByRole("button", { name: ko.world.studio.password.submit });
  const cancel = dialog.getByRole("button", { name: ko.world.studio.password.cancel });
  for (const control of [input, submit, cancel]) {
    expect((await control.boundingBox())!.height).toBeGreaterThanOrEqual(40);
  }
  await input.fill("0000");
  await submit.click();
  await expect(dialog.getByRole("alert")).toHaveText(ko.world.studio.error.wrongPassword);
  await input.fill("1234");
  await submit.click();
  await expect(dialog).toHaveCount(0);

  // Inside: the studio map, its name and lock mark instead of the floor number.
  await expect.poll(async () => (await mapView(page))?.mapId).toBe("studio");
  await expect(location.getByText("비밀 작업실", { exact: true })).toBeVisible();
  await expect(test.info().config.metadata.uiV2 ? location.getByRole("img", { name: ko.world.studio.locked }) : location.getByText(ko.world.studio.locked)).toBeVisible();
  await expect(location.getByText(floorText(2), { exact: true })).toHaveCount(test.info().config.metadata.uiV2 ? 1 : 0);

  // Leave through the glass door (a tap on it walks to the exit cell); the hint says 나가기 on the way.
  await clickMap(page, 208, 40);
  await expect.poll(async () => (await mapView(page))?.mapId).toBe("floor-template");
  await expect(location.getByText(floorText(2), { exact: true })).toBeVisible();
  // M6 user decision: the interaction lives in the world, with no separate HUD chip.
  await expect(map.getByRole("button")).toHaveCount(0);

  // An empty door only says so (desktop width: the whole floor is in view).
  await page.setViewportSize({ width: 1600, height: 900 });
  // Wait for the reframe: the floor fits, so the camera viewport is centred (x > 0).
  await expect.poll(async () => ((await mapView(page))?.camera?.viewport.x ?? 0) > 0).toBe(true);
  await clickMap(page, 336, 70);
  await expect(page.getByText(ko.world.studio.error.empty)).toBeVisible();
});
