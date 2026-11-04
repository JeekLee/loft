import { expect, type Page, test } from "@playwright/test";

import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

// Hermetic (no server): the M4 studio screens at phone width (390×844, responsive-ready user decision):
// no horizontal scroll and every control at least 40px tall.
test.use({ viewport: { width: 390, height: 844 } });

const viewer = (role: "USER" | "ADMIN") => ({
  id: "0190f5a2-7b3c-7def-8000-000000000001",
  email: "luna@example.com",
  role,
  nickname: { name: "루나", tag: "1234", display: "루나#1234" },
  avatar: avatarManifest.default,
  onboarding: "COMPLETE",
});

async function stub(page: Page, role: "USER" | "ADMIN") {
  await page.route("**/api/me", (route) => route.fulfill({ json: viewer(role) }));
  await page.route("**/api/me/studio", (route) =>
    route.fulfill({
      json: {
        studio: { id: "s1", name: "아주 긴 이름의 밤샘 작업실 스무 글자", intro: "", floor: 3, slot: 2, locked: true },
        application: null,
        notices: [
          {
            id: "n1",
            kind: "REVOKED",
            studioName: "옛 작업실",
            reason: "오래 쓰지 않아서 회수했어요",
            floor: 2,
            slot: 1,
            createdAt: "2026-11-05T00:00:00Z",
          },
        ],
      },
    }),
  );
  await page.route("**/api/admin/studio-applications", (route) =>
    route.fulfill({
      json: [
        {
          id: "a1",
          applicant: { userId: "u2", name: "솔", tag: "1111" },
          name: "새벽 작업실",
          intro: "같이 곡 들어요",
          submittedAt: "2026-11-05T00:00:00Z",
        },
      ],
    }),
  );
}

async function expectPhoneFriendly(page: Page, scope: ReturnType<Page["locator"]>) {
  // A string expression: the e2e tsconfig has no DOM lib.
  const scrollWidth = Number(await page.evaluate("document.documentElement.scrollWidth"));
  expect(scrollWidth).toBeLessThanOrEqual(390);
  for (const control of await scope.locator("button, input, a[href]").all()) {
    if (!(await control.isVisible())) continue;
    const box = await control.boundingBox();
    expect(box?.height, (await control.getAttribute("aria-label")) ?? (await control.textContent()) ?? "").toBeGreaterThanOrEqual(40);
  }
}

test("settings 작업실 at 390×844", async ({ page }) => {
  await stub(page, "USER");
  await page.goto("/settings");
  const section = page.getByRole("region", { name: ko.settings.studio.heading });
  await expect(section.getByText("3층 2호")).toBeVisible();
  await expectPhoneFriendly(page, section);
});

test("home notice card at 390×844", async ({ page }) => {
  await stub(page, "USER");
  await page.goto("/");
  const region = page.getByRole("region", { name: ko.studio.notice.region });
  await expect(region.getByRole("heading", { name: ko.studio.notice.revoked.title })).toBeVisible();
  await expectPhoneFriendly(page, region);
});

test("admin at 390×844: link on home, tabs and actions", async ({ page }) => {
  await stub(page, "ADMIN");
  await page.goto("/");
  await page.getByRole("link", { name: ko.home.openAdmin }).click();
  await expect(page.getByRole("heading", { level: 1, name: ko.admin.title })).toBeVisible();
  await expect(page.getByText("새벽 작업실")).toBeVisible();
  await expectPhoneFriendly(page, page.locator("main"));
});
