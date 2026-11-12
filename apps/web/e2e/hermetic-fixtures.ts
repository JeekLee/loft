import { expect, test as base, type BrowserContext, type Page } from "@playwright/test";

export * from "@playwright/test";

/**
 * Navigation also cold-loads the lazy Phaser engine, boots its scene, and prepares
 * map/font/avatar/tile assets. Allow 15 s on the shared CI/Orca host (the default
 * 5 s assertion budget can expire during boot); later map transitions stay strict.
 */
export async function waitForFirstMap(page: Page, mapId: string) {
  await expect.poll(() => page.evaluate(() =>
    (globalThis as { __LOFT_E2E__?: { mapView?(): { mapId: string | null } | null } })
      .__LOFT_E2E__?.mapView?.()?.mapId), {
    timeout: 15_000,
    message: `first map ${mapId} ready after navigation`,
  }).toBe(mapId);
}

/** Default for authenticated fixture viewers; page routes retain priority for stateful board cases. */
export async function stubBulletinFeed(context: BrowserContext) {
  await context.route("**/api/notices", route => route.fulfill({ json: { notices: [], unread: false } }));
  await context.route("**/api/notices/seen", route => route.fulfill({ status: 204 }));
}

/** Shared by the default fixture and scenarios that create their own browser contexts. */
export async function stubFriendData(context: BrowserContext) {
  // Context defaults lose to page routes/MSW used by dedicated social scenarios.
  await context.route("**/api/friends", route => route.fulfill({ json: { friends: [], received: [], sent: [], acceptsRequests: true } }));
  await context.route("**/api/me/friend-settings", route => route.fulfill({ json: { acceptsRequests: true } }));
}

/** Hermetic-only defaults, including every page in the test's context. Live tests use Playwright directly. */
export const test = base.extend({
  context: async ({ context }, use) => {
    await stubBulletinFeed(context);
    await context.route("**/api/me/notifications?*", route => route.fulfill({ json: { items: [], unreadCount: 0, nextBefore: null } }));
    await stubFriendData(context);
    await context.route("**/api/studios/*/announcements", route => route.fulfill({ json: { revision: 0, items: [], nextChangeAt: null } }));
    await context.route("**/api/library", route => route.fulfill({ json: { folders: [], items: [], limits: { maxItems: 1000, maxFolders: 200, maxDepth: 10, folderNameMax: 40 } } }));
    await use(context);
  },
});
