import type { BrowserContext, Page, TestInfo } from "@playwright/test";

import { fakeWorldsOf, forgetFakeWorlds } from "./fake-world";
import type { LoftHooks } from "./hooks";

/** Chromium aborts in-flight requests with this when any host interface changes (INV N1: Docker veth churn). */
const NETWORK_CHANGED = "ERR_NETWORK_CHANGED";

type PageRecord = { page: Page; label: string; networkChanged: number; state: unknown };

/**
 * Failure-time diagnostics for hermetic e2e (M21 H, INV N1). Watches every page of the given contexts; when the test
 * failed it attaches, per page, `__LOFT_E2E__.events`, `mapStats()`, `mapStatus()`, `worldState()` and the fake
 * world wire, and annotates a host network change (ERR_NETWORK_CHANGED count). Attribution only: it never retries.
 */
export function createDiagnostics() {
  const pages: PageRecord[] = [];
  const watch = (page: Page) => {
    const record: PageRecord = { page, label: `page${pages.length + 1}`, networkChanged: 0, state: null };
    pages.push(record);
    // One count per aborted request (the matching "Failed to load resource" console line is not counted again).
    page.on("requestfailed", request => { if (request.failure()?.errorText.includes(NETWORK_CHANGED)) record.networkChanged++; });
    // A page the spec closes before teardown keeps its last readable state.
    page.on("close", () => { if (record.state === null) record.state = "closed before teardown"; });
  };
  return {
    /** Starts watching `context`'s current and future pages. */
    watch(context: BrowserContext) {
      context.pages().forEach(watch);
      context.on("page", watch);
    },
    /** Attaches diagnostics when `testInfo` failed; always forgets the pages. */
    async finish(testInfo: TestInfo) {
      try {
        const changed = pages.reduce((sum, record) => sum + record.networkChanged, 0);
        // Annotated on passing tests too: boot-time measurements (T8) exclude runs the host network disturbed.
        if (changed > 0) {
          testInfo.annotations.push({ type: "N1", description: `host network changed during the test: ${changed}× ${NETWORK_CHANGED} (INV N1; attribution, not a retry)` });
        }
        if (testInfo.status === testInfo.expectedStatus) return;
        const report = await Promise.all(pages.map(async record => ({
          page: record.label,
          url: record.page.isClosed() ? null : record.page.url(),
          networkChanged: record.networkChanged,
          loft: record.page.isClosed() ? record.state : await read(record.page),
          wire: fakeWorldsOf(record.page).map(world => world.wire()),
        })));
        await testInfo.attach("loft-diagnostics", { body: JSON.stringify(report, (_, v: unknown) => typeof v === "bigint" ? Number(v) : v, 2), contentType: "application/json" });
      } finally {
        for (const record of pages) forgetFakeWorlds(record.page);
      }
    },
  };
}

/** One bounded read of the page's dev hooks (a hung page must not hang teardown). */
async function read(page: Page) {
  const evaluate = page.evaluate(() => {
    const hooks = (globalThis as { __LOFT_E2E__?: LoftHooks }).__LOFT_E2E__;
    const safe = <T,>(f: () => T) => { try { return f(); } catch (error) { return String(error); } };
    return {
      mapStatus: safe(() => hooks?.mapStatus?.() ?? null),
      worldState: safe(() => hooks?.worldState?.() ?? null),
      mapStats: safe(() => hooks?.mapStats?.() ?? null),
      mapId: safe(() => hooks?.mapView?.()?.mapId ?? null),
      events: hooks?.events ?? [],
    };
  }).catch((error: unknown) => `unreadable: ${String(error)}`);
  const timeout = new Promise<string>(resolve => setTimeout(() => resolve("unreadable: page did not answer in 3 s"), 3_000));
  return Promise.race([evaluate, timeout]);
}
