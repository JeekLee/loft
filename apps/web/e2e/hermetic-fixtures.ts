import { test as base, type BrowserContext, type BrowserContextOptions } from "@playwright/test";

import { createDiagnostics } from "./support/diagnostics";

export * from "@playwright/test";

/** Stateful JWT recovery fixture: probes remain pre-controller until one successful refresh. */
export async function stubAuthRecovery(context: BrowserContext, viewer: unknown, results: number[] = [204]) {
  let renewed = false;
  let refreshes = 0;
  await context.route("**/api/auth/csrf", route => route.fulfill({ status: 204, headers: {
    "set-cookie": "XSRF-TOKEN=hermetic-xsrf; Path=/; SameSite=Lax", "cache-control": "no-store",
  } }));
  await context.route("**/api/auth/refresh", route => {
    const status = results[Math.min(refreshes++, results.length - 1)] ?? 401;
    renewed = status === 204;
    return route.fulfill({ status, headers: { "cache-control": "no-store" },
      ...(status === 204 ? {} : { json: { code: status === 409 ? "IDN-903" : status === 503 ? "IDN-905" : "IDN-901", message: "Authentication result" } }),
    });
  });
  await context.route("**/api/me", route => route.fulfill(renewed
    ? { json: viewer, headers: { "X-Loft-Token-Kind": "ACCESS" } }
    : { status: 401, json: { code: "SEC-903", message: "Access token expired" }, headers: { "X-Loft-Auth-Failure": "pre-controller" } }));
  return { refreshes: () => refreshes };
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
  await context.route("**/api/auth/csrf", route => route.fulfill({ status: 204, headers: {
    "set-cookie": "XSRF-TOKEN=hermetic-xsrf; Path=/; SameSite=Lax", "cache-control": "no-store",
  } }));
  await context.route("**/api/auth/refresh", route => route.fulfill({ status: 401,
    json: { code: "IDN-901", message: "Refresh token invalid" }, headers: { "cache-control": "no-store" },
  }));
  await stubBulletinFeed(context);
  await context.route("**/api/me/notifications?*", route => route.fulfill({ json: { items: [], unreadCount: 0, nextBefore: null } }));
  await context.route("**/api/me/notification-preferences", route => route.fulfill({ json: { friendPerform: true } }));
  // M22: the ✉ badge loads the first conversation page on every world page (flag on in e2e).
  await context.route("**/api/me/conversations?*", route => route.fulfill({ json: { items: [], unreadConversations: 0, nextBefore: null } }));
  // M22 W2: Settings › 알림 loads 쪽지 받기 (flag on in e2e).
  await context.route("**/api/me/message-settings", route => route.fulfill({ json: { receive: "EVERYONE" } }));
  await stubFriendData(context);
  const emptyGatherings = () => ({ items: [], serverNow: new Date().toISOString(), nextChangeAt: null, scheduledCount: 0, maxScheduled: 5, pastCount: 0, friendCount: 0 });
  await context.route("**/api/me/studio/gatherings", route => route.fulfill({ json: emptyGatherings() }));
  await context.route("**/api/gatherings", route => route.fulfill({ json: emptyGatherings() }));
  await context.route("**/api/admin/gatherings/counts", route => route.fulfill({ json: {} }));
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
