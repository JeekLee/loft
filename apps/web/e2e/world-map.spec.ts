import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, test } from "@playwright/test";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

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
      if (typeof data === "string") return;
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
            presences: [person("me", "루나", "1234", 112), person("sol", "솔", "1111", 208)],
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
  await expect(map.getByText("1층")).toBeVisible();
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

  const toggle = page.getByRole("button", { name: ko.world.panel.open });
  await toggle.click();
  const panel = page.getByRole("complementary", { name: ko.world.panel.label });
  await expect(panel).toBeVisible();
  await expect(panel.getByText("솔")).toBeVisible();
  await page.getByRole("button", { name: ko.world.panel.close }).click();
  await expect(panel).toHaveCount(0);
});
