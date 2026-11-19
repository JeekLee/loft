import type { Page } from '@playwright/test';
/** Serve the real configuration boundary with one launch flag overridden, before app boot. */
export async function studioEventsOff(page: Page) {
  await page.route('**/src/shared/config/features.ts', route => route.fulfill({ contentType: 'application/javascript', body: 'import { clientEnv } from "/src/shared/config/client-env.ts"; export const features = { ...clientEnv.features, studioEvents: false };' }));
}
