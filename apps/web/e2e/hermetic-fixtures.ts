import { test as base, type BrowserContext, type BrowserContextOptions, type Page } from "@playwright/test";

import { createDiagnostics } from "./support/diagnostics";
import { FIRST_BOOT_MS, waitForMap } from "./support/world";

export * from "@playwright/test";

/**
 * Deprecated alias kept until the A-units migrate their specs: the first map `mapId` with the own avatar drawn, on
 * the shared first-boot budget (`support/world.ts` FIRST_BOOT_MS). New code uses `gotoWorld`/`waitForMap`.
 */
export async function waitForFirstMap(page: Page, mapId: string) {
  await waitForMap(page, mapId, { timeout: FIRST_BOOT_MS, settle: false, boot: true });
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

/** The REST defaults every hermetic context gets (page routes and MSW still win). */
async function stubHermeticDefaults(context: BrowserContext) {
  await stubBulletinFeed(context);
  await context.route("**/api/me/notifications?*", route => route.fulfill({ json: { items: [], unreadCount: 0, nextBefore: null } }));
  await stubFriendData(context);
  await context.route("**/api/studios/*/announcements", route => route.fulfill({ json: { revision: 0, items: [], nextChangeAt: null } }));
  await context.route("**/api/library", route => route.fulfill({ json: { folders: [], items: [], limits: { maxItems: 1000, maxFolders: 200, maxDepth: 10, folderNameMax: 40 } } }));
}

type Diagnostics = ReturnType<typeof createDiagnostics> & { extra: BrowserContext[] };

/** Hermetic-only defaults, including every page in the test's context. Live tests use Playwright directly. */
export const test = base.extend<{
  /** Auto: failure-time diagnostics for every watched page (support/diagnostics.ts). Never retries. */
  diagnostics: Diagnostics;
  /** Another browser context (a second user) with the hermetic defaults and diagnostics; closed after the test. */
  newContext: (options?: BrowserContextOptions) => Promise<BrowserContext>;
}>({
  context: async ({ context }, use) => {
    await stubHermeticDefaults(context);
    await use(context);
  },
  diagnostics: [async ({ context }, use, testInfo) => {
    const diagnostics = Object.assign(createDiagnostics(), { extra: [] as BrowserContext[] });
    diagnostics.watch(context);
    await use(diagnostics);
    // Read the pages before any context closes.
    await diagnostics.finish(testInfo);
    await Promise.all(diagnostics.extra.map(extra => extra.close()));
  }, { auto: true }],
  newContext: async ({ browser, baseURL, diagnostics }, use) => {
    await use(async options => {
      const context = await browser.newContext({ baseURL, ...options });
      diagnostics.extra.push(context);
      diagnostics.watch(context);
      await stubHermeticDefaults(context);
      return context;
    });
  },
});
