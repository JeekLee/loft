import { expect, test } from "./hermetic-fixtures";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { answerPing, gotoFixture } from "./support";

// Hermetic (no server): a viewer with a nickname but no avatar (an M1 user after W4) lands on the avatar step.
// User decision (msg_7f62e830f4f5): it works at 390 px, touch targets ≥ 40 px, nothing hover-only.
test.use({ viewport: { width: 390, height: 844 }, hasTouch: true });

const viewer = {
  id: "0190f5a2-7b3c-7def-8000-000000000004",
  email: "avatar@example.com",
  role: "USER",
  nickname: { name: "루나", tag: "1234", display: "루나#1234" },
  avatar: null as Record<string, string> | null,
  onboarding: "AVATAR",
};

test("phone width: the avatar step fits, walks the preview, and saving goes home", async ({ page }) => {
  let saved: unknown = null;
  await page.route("**/api/me", (route) => route.fulfill({ json: viewer }));
  await page.route("**/api/me/avatar", async (route) => {
    saved = route.request().postDataJSON();
    await route.fulfill({ json: { ...viewer, avatar: saved, onboarding: "COMPLETE" } });
  });
  // Home after saving opens /ws; nothing answers it here.
  await page.routeWebSocket(/\/ws$/, (ws) => {
    ws.onMessage((data) => void answerPing(ws, data));
  });

  // The avatar step is a DOM page (no map): its heading is the page's readiness, on the first-boot budget.
  await gotoFixture(page, "/", { ready: page.getByRole("heading", { level: 1, name: ko.onboarding.avatar.title }) });
  await expect(page).toHaveURL(/\/onboarding$/u);
  await expect(page.getByRole("heading", { level: 1, name: ko.onboarding.avatar.title })).toBeVisible();
  const preview = page.getByRole("img", { name: ko.avatar.editor.preview });
  await expect(preview).toBeVisible();

  // No horizontal scrolling at 390 px.
  // The e2e project has no DOM lib; the browser side is typed by hand.
  const overflow = await page.evaluate(() => {
    const root = (globalThis as unknown as { document: { documentElement: { scrollWidth: number; clientWidth: number } } })
      .document.documentElement;
    return root.scrollWidth - root.clientWidth;
  });
  expect(overflow).toBeLessThanOrEqual(0);

  // Every choice, the rotate/random buttons and save are ≥ 40 px tall and inside the viewport.
  const targets = page.locator("[data-avatar-option], form button");
  const count = await targets.count();
  expect(count).toBeGreaterThan(30);
  for (let i = 0; i < count; i++) {
    const box = await targets.nth(i).boundingBox();
    expect(box?.height ?? 0).toBeGreaterThanOrEqual(40);
    expect((box?.x ?? -1) >= 0 && (box?.x ?? 0) + (box?.width ?? 0) <= 390).toBe(true);
  }

  // The preview draws the composited avatar and walks; the rotate button turns it.
  await expect(preview).not.toHaveAttribute("data-look", "");
  // Walking = the drawn frame changes: sample until a second frame shows (was 8 reads 70 ms apart).
  const frames = new Set<string>();
  await expect.poll(async () => {
    frames.add((await preview.getAttribute("data-frame")) ?? "");
    return frames.size;
  }, { intervals: [50] }).toBeGreaterThan(1);
  await page.getByRole("button", { name: ko.avatar.editor.rotate }).click();
  await expect(preview).toHaveAttribute("data-direction", "left");
  type Canvas = {
    width: number;
    height: number;
    getContext(type: "2d"): { getImageData(x: number, y: number, w: number, h: number): { data: ArrayLike<number> } } | null;
  };
  const painted = await preview.evaluate((element) => {
    const canvas = element as unknown as Canvas;
    const data = canvas.getContext("2d")?.getImageData(0, 0, canvas.width, canvas.height).data ?? [];
    let opaque = 0;
    for (let i = 3; i < data.length; i += 4) if ((data[i] ?? 0) > 0) opaque++;
    return opaque;
  });
  expect(painted).toBeGreaterThan(50);

  // Tap a choice (touch, no hover), save, and the guard sends the completed viewer home.
  await page.getByText(ko.avatar.accessory.cap, { exact: true }).tap();
  await page.route("**/api/me", (route) => route.fulfill({ json: { ...viewer, avatar: saved, onboarding: "COMPLETE" } }));
  await page.getByRole("button", { name: ko.onboarding.avatar.submit }).click();
  await expect(page).toHaveURL(/\/$/u);
  // Untouched axes keep the manifest default.
  expect(saved).toEqual({ ...avatarManifest.default, accessory: "cap" });
});
