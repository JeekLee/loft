import { panelText, floorText } from "./shell";
import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, test } from "@playwright/test";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { answerPing } from "./pong";

// Hermetic (no server): /api/me is stubbed and /ws is answered here with real protocol frames, so the map
// loads floor 1 (hall-1f) with two people. User decision (msg_7f62e830f4f5): at 390×844 the page loads,
// the map canvas renders and the people drawer toggles.
test.use({ viewport: { width: 390, height: 844 } });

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
  await page.routeWebSocket(/\/ws$/, (ws) => {
    ws.onMessage((data) => {
      if (typeof data === "string" || answerPing(ws, data)) return;
      const message = fromBinary(ClientMessageSchema, new Uint8Array(data));
      if (message.body.case !== "joinWorld") return;
      const person = (userId: string, displayName: string, tag: string, x: number) => ({
        userId,
        displayName,
        tag,
        x,
        y: 144,
        facing: Facing.DOWN,
        // Not in the manifest: drawn with the manifest default look (R11).
        appearance: { skin: "x", hairStyle: "x", hairColor: "x", outfit: "x", accessory: "x" },
      });
      const snapshot = create(ServerMessageSchema, {
        seq: 0n,
        scope: { worldId: "loft", floorId: "1" },
        body: {
          case: "snapshot",
          value: {
            seq: 1n,
            selfUserId: "me",
            floor: { floorId: "1", number: 1, mapId: "hall-1f" },
            presences: [person("me", "루나", "1234", 144), person("sol", "솔", "1111", 240)],
          },
        },
      });
      ws.send(Buffer.from(toBinary(ServerMessageSchema, snapshot)));
    });
  });
});

test("phone width: the map canvas renders the floor and the people drawer toggles", async ({ page }) => {
  await page.goto("/");

  const map = page.getByRole("region", { name: ko.world.map.region });
  await expect(map).toBeVisible();
  await expect(page.getByText(floorText(1), { exact: true })).toBeVisible();
  const canvas = map.locator("[data-world-map-canvas] canvas");
  await expect(canvas).toBeVisible();
  const box = await canvas.boundingBox();
  expect(box?.width).toBeGreaterThan(380);
  expect(box?.height).toBeGreaterThan(300);

  // The scene runs and draws both avatars.
  await expect
    .poll(() =>
      page.evaluate(() => {
        const stats = (globalThis as { __LOFT_E2E__?: { mapStats?: () => { frames: number; avatars: number } } })
          .__LOFT_E2E__?.mapStats?.();
        return stats ? stats.frames > 10 && stats.avatars === 2 : false;
      }),
    )
    .toBe(true);
  await expect(page.getByText(ko.world.map.loading)).toHaveCount(0);

  const toggle = page.getByRole("button", { name: panelText("open") });
  await toggle.click();
  const panel = page.getByRole("complementary", { name: panelText("label") });
  await expect(panel).toBeVisible();
  await expect(panel.getByText("솔")).toBeVisible();
  if (test.info().config.metadata.uiV2) {
    await panel.press("Enter");
    const input = page.getByRole("textbox", { name: ko.world.bubble.label });
    await expect(input).toBeVisible();
    await expect.poll(async () => {
      const drawer = (await panel.boundingBox())!;
      const controls = (await page.locator("[data-shell-controls]").boundingBox())!;
      return drawer.y + drawer.height <= controls.y;
    }).toBe(true);
    await input.press("Escape");
  }
  await page.getByRole("button", { name: panelText("close") }).click();
  await expect(panel).toHaveCount(0);
});

type Camera = { zoom: number; viewport: { x: number; y: number; width: number; height: number } };
const camera = (page: import("@playwright/test").Page) =>
  page.evaluate(
    () =>
      (globalThis as { __LOFT_E2E__?: { mapView?: () => { camera: Camera | null } } }).__LOFT_E2E__?.mapView?.()
        .camera ?? null,
  );

test("M2b framing: whole-number zoom, the hall centred where it fits, followed where it does not", async ({ page }) => {
  await page.setViewportSize({ width: 1366, height: 768 });
  await page.goto("/");
  const canvas = page.getByRole("region", { name: ko.world.map.region }).locator("[data-world-map-canvas] canvas");
  await expect.poll(() => camera(page)).not.toBeNull();

  const centred = async () => {
    const box = (await canvas.boundingBox())!;
    const cam = (await camera(page))!;
    return { box, cam };
  };
  // Desktop: the map fits both axes, so the viewport is the zoomed map, centred, with the dark bg around it.
  await expect
    .poll(async () => {
      const { box, cam } = await centred();
      if (test.info().config.metadata.uiV2) return cam.viewport.x >= 12 && cam.viewport.y >= 140 && cam.viewport.x + cam.viewport.width < box.width - 250 && cam.viewport.y + cam.viewport.height < box.height - 100;
      const leftOver = (box.width - cam.viewport.width) / 2;
      const topOver = (box.height - cam.viewport.height) / 2;
      return (
        Number.isInteger(cam.zoom) &&
        cam.zoom >= 2 &&
        cam.zoom <= 4 &&
        cam.viewport.width < box.width &&
        Math.abs(cam.viewport.x - leftOver) <= 1 &&
        Math.abs(cam.viewport.y - topOver) <= 1
      );
    })
    .toBe(true);

  // Phone: zoom 2 makes the hall wider than the canvas: x follows (whole width), y stays centred.
  await page.setViewportSize({ width: 390, height: 844 });
  await expect
    .poll(async () => {
      const { box, cam } = await centred();
      return cam.zoom === 2 && cam.viewport.x === (test.info().config.metadata.uiV2 ? 12 : 0) && Math.abs(cam.viewport.width - (box.width - (test.info().config.metadata.uiV2 ? 24 : 0))) <= 1;
    })
    .toBe(true);
});

test("M2b U2: Enter toggles the speech-bubble input (opens; empty Enter closes; text Enter sends and closes)", async ({
  page,
}) => {
  await page.goto("/");
  await expect.poll(() => camera(page)).not.toBeNull();
  const input = page.getByRole("textbox", { name: ko.world.bubble.label });

  await page.locator("body").press("Enter");
  await expect(input).toBeFocused();
  await input.press("Enter");
  await expect(input).toHaveCount(0);

  await page.locator("body").press("Enter");
  await input.fill("안녕");
  await input.press("Enter");
  // Closing with text means it went out (offline keeps it open with a notice); what was sent: the unit test.
  await expect(input).toHaveCount(0);
  await page.locator("body").press("Enter");
  await expect(input).toHaveValue("");
});
