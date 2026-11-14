import { type Page } from "@playwright/test";
import { expect, test } from "./support/diagnostics";
import { fetchViewer } from "./dev-login";
import { newPage, onboardThroughScreens, recordWire } from "./world-page";

async function openFriends(page: Page) {
  const expand = page.getByRole("button", { name: "패널 펼치기" });
  if (await expand.isVisible()) await expand.click();
  await page.getByRole("tab", { name: /친구/u }).click();
  return page.getByRole("tabpanel");
}
test("two people request by exact handle, receive a pushed badge, accept and unfriend", async ({ browser, baseURL }) => {
  test.setTimeout(120_000);
  const run = Math.random().toString(36).slice(2, 6);
  const a = await newPage(browser, baseURL), b = await newPage(browser, baseURL);
  try {
    const aName = `별${run}`, bName = `달${run}`;
    await onboardThroughScreens(a, aName, "friends-a");
    const bWire = recordWire(b);
    await onboardThroughScreens(b, bName, "friends-b");
    const bViewer = await fetchViewer(b);
    const aPanel = await openFriends(a);
    await aPanel.getByRole("textbox").fill(`${bName}#${bViewer.nickname!.tag}`);
    await aPanel.getByRole("button", { name: "신청", exact: true }).click();
    await expect(aPanel.getByRole("status")).toContainText("친구 신청을 보냈어요");
    // No navigation, tab open or manual refresh on B: this assertion requires the live push binding.
    await expect(b.getByRole("tab", { name: /친구/u }).getByLabel("받은 친구 신청 1개")).toBeVisible({ timeout: 15_000 });
    expect(bWire.some(message => message.body.case === "friendsChanged" && message.seq === 0n && !message.scope)).toBe(true);
    const bPanel = await openFriends(b);
    await bPanel.getByRole("button", { name: /받은 신청 1/u }).click();
    await bPanel.getByRole("button", { name: "수락", exact: true }).click();
    // Acceptance pushes can still read the server's pre-acceptance 5s presence cache. Exercise the retained focus
    // refresh: focus until the friend shows as online (no fixed wait for the cache to expire). Bound: the stale entry
    // lives at most 5 s, so the focus re-dispatch (each try ≤ 1 s) passes by ~6 s at worst; measured 1.2–2.5 s, 2–3
    // tries (n=6, 3 live runs on the host, M21 FINAL). 30 s = 5× that worst case.
    for (const [page, panel, name] of [[a, aPanel, bName], [b, bPanel, aName]] as const) {
      const online = panel.getByRole("region", { name: "접속 중 1" }).getByRole("button", { name: `${name} 메뉴` });
      await expect(async () => {
        await page.evaluate(() => window.dispatchEvent(new Event("focus")));
        await expect(online).toBeVisible({ timeout: 1_000 });
      }).toPass({ timeout: 30_000 });
      await expect(panel.getByText("접속 중 · 1F", { exact: true })).toBeVisible();
      await expect(page.getByRole("tab", { name: /친구/u }).locator("[aria-label^='받은 친구 신청']")).toHaveCount(0);
    }
    await aPanel.getByRole("button", { name: `${bName} 메뉴` }).click();
    await a.getByRole("menuitem", { name: "친구 끊기" }).click();
    await expect(aPanel.getByRole("button", { name: `${bName} 메뉴` })).toHaveCount(0);
    await expect(bPanel.getByRole("button", { name: `${aName} 메뉴` })).toHaveCount(0, { timeout: 15_000 });
  } finally { await a.context().close(); await b.context().close(); }
});
