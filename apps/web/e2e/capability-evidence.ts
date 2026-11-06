import type { Page, TestInfo } from "@playwright/test";

export async function capabilityEvidence(page: Page, info: TestInfo, name: string) {
  if (process.env.LOFT_I1_EVIDENCE) {
    if (await page.locator(".game-shell").count()) await page.locator("canvas").waitFor({ state: "visible", timeout: 15000 });
    await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: `${process.env.LOFT_I1_EVIDENCE}/${info.project.name}-${name}.png` });
  }
}

