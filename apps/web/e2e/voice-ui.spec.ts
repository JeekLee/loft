import { panelText } from "./shell";
import { ClientMessageSchema, create, Facing, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, type Locator, type Page, test } from "./hermetic-fixtures";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { answerPing } from "./pong";

// Hermetic (no server), M3 V7: with VITE_FEATURE_VOICE on (dev server), at phone width (390×844, user decision
// msg_7f62e830f4f5) the mic button sits next to the emote bar and the people drawer's ⋯ menu opens, both
// touch-sized and without horizontal overflow. No LiveKit here: the token endpoint answers 404 (voice
// unavailable), which is one of the mic button's states.
test.use({ viewport: { width: 390, height: 844 }, hasTouch: true });

const WIDTH = 390;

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
  await page.route("**/api/friends", route => route.fulfill({ json: { friends: [], received: [], sent: [], acceptsRequests: true } }));
  await page.route("**/api/me/blocks", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/me/studio", (route) => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/voice/token", (route) =>
    route.fulfill({ status: 404, json: { code: "COM-404", message: "voice off", timestamp: "2026-11-05T00:00:00Z" } }),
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
        appearance: avatarManifest.default,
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

async function expectInside(locator: Locator) {
  const box = await locator.boundingBox();
  expect(box).not.toBeNull();
  expect(box!.x).toBeGreaterThanOrEqual(0);
  expect(box!.x + box!.width).toBeLessThanOrEqual(WIDTH);
  return box!;
}

const noHorizontalScroll = (page: Page) =>
  expect
    .poll(() =>
      // e2e is type-checked without the DOM lib (as in avatar.spec.ts).
      page.evaluate(() => (globalThis as unknown as { document: { documentElement: { scrollWidth: number } } }).document.documentElement.scrollWidth),
    )
    .toBeLessThanOrEqual(WIDTH);

test("phone width: the mic button sits by the emote bar, touch-sized, without overflow", async ({ page }) => {
  await page.goto("/");
  const mic = page.getByRole("button", { name: ko.voice.mic.label, exact: true });
  await expect(mic).toBeVisible();
  // The token endpoint said 404: voice is unavailable here, and the button says so (inert, crossed out).
  await expect(mic).toHaveAttribute("data-state", "voiceUnavailable");
  await expect(mic).toHaveAttribute("aria-pressed", "false");
  const box = await expectInside(mic);
  expect(box.width).toBeGreaterThanOrEqual(44);
  expect(box.height).toBeGreaterThanOrEqual(44);
  const bar = await expectInside(page.getByRole("button", { name: ko.shell.emoteOpen, exact: true }));
  // Same row: vertically overlapping, mic to the left of the emote bar.
  expect(box.x + box.width).toBeLessThanOrEqual(bar.x);
  expect(box.y).toBeLessThan(bar.y + bar.height);
  await noHorizontalScroll(page);
});

test("phone width: the people drawer's ⋯ menu opens inside the screen with touch-sized items", async ({ page }) => {
  await page.goto("/");
  await page.getByRole("button", { name: panelText("open") }).click();
  const drawer = page.getByRole("dialog", { name: panelText("label") });
  await expect(drawer.getByText("솔", { exact: true })).toBeVisible();
  // No menu on my own row.
  await expect(drawer.getByRole("button", { name: ko.world.people.menu.open.replace("{{name}}", "루나") })).toHaveCount(0);
  const trigger = drawer.getByRole("button", { name: ko.world.people.menu.open.replace("{{name}}", "솔") });
  const triggerBox = await expectInside(trigger);
  expect(triggerBox.height).toBeGreaterThanOrEqual(44);
  await trigger.tap();
  const menu = page.getByRole("menu");
  await expect(menu).toBeVisible();
  await expectInside(menu);
  const items = menu.getByRole("menuitem");
  await expect(items).toHaveText([ko.friends.person.request, ko.world.people.menu.mute, ko.world.people.menu.block, ko.world.people.menu.report]);
  for (const item of await items.all()) {
    const itemBox = await expectInside(item);
    expect(itemBox.height).toBeGreaterThanOrEqual(44);
  }
  await noHorizontalScroll(page);
  // Escape closes the menu (not the drawer) and returns the focus.
  await page.keyboard.press("Escape");
  await expect(menu).toHaveCount(0);
  await expect(trigger).toBeFocused();
  await expect(drawer).toBeVisible();
});
