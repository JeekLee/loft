import { test as base, type BrowserContext } from "@playwright/test";

export * from "@playwright/test";

/** Default for authenticated fixture viewers; page routes retain priority for stateful board cases. */
export async function stubBulletinFeed(context: BrowserContext) {
  await context.route("**/api/notices", route => route.fulfill({ json: { notices: [], unread: false } }));
  await context.route("**/api/notices/seen", route => route.fulfill({ status: 204 }));
}

/** Hermetic-only defaults, including every page in the test's context. Live tests use Playwright directly. */
export const test = base.extend({
  context: async ({ context }, use) => {
    await stubBulletinFeed(context);
    await use(context);
  },
});
