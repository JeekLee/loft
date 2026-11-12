import { test as base, type BrowserContext } from "@playwright/test";

export * from "@playwright/test";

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
