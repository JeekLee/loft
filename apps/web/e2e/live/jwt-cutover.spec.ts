import type { WebSocketRoute } from "@playwright/test";
import { expect, test } from "./support/diagnostics";
import { joinWithVoice, setMic, voice } from "./voice-page";
import { avatarOf } from "./world-page";
import { openLogout } from "./support/settings";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

for (const locks of [true, false]) {
  test(`JWT 4410 refresh preserves world, voice and microphone (Web Locks ${locks})`, async ({ browser, baseURL }) => {
    test.setTimeout(90_000);
    let active: { page: WebSocketRoute; server: WebSocketRoute } | undefined;
    let connections = 0;
    const user = await joinWithVoice(browser, baseURL, `갱신${Math.random().toString(36).slice(2, 6)}`, async context => {
      if (!locks) await context.addInitScript(() => Object.defineProperty(navigator, "locks", { value: undefined }));
      await context.routeWebSocket(url => url.pathname === "/ws", page => {
        const server = page.connectToServer();
        active = { page, server }; connections++;
        page.onMessage(message => server.send(message));
        server.onMessage(message => page.send(message));
      });
    });
    try {
      await setMic(user.page, true);
      let refreshes = 0;
      let expired = false;
      // The injected close must agree with the probe: the real server's freshly issued cookie has not expired.
      await user.page.route("**/api/me", route => expired
        ? route.fulfill({ status: 401, contentType: "application/json", body: JSON.stringify({ code: "SEC-903" }), headers: { "X-Loft-Auth-Failure": "pre-controller" } })
        : route.continue());
      user.page.on("request", request => { if (new URL(request.url()).pathname === "/api/auth/refresh") { refreshes++; expired = false; } });
      const before = connections;
      expect(active).toBeDefined();
      expired = true;
      // Exercise the actual browser close/recovery path, while the IT independently proves server expiry timing.
      active!.page.close({ code: 4410, reason: "AUTH_EXPIRED" });
      active!.server.close({ code: 4410, reason: "AUTH_EXPIRED" });
      await expect.poll(() => refreshes).toBe(1);
      await expect.poll(() => connections).toBeGreaterThan(before);
      await expect(user.page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open");
      await expect.poll(() => voice(user.page, "status")).toBe("connected");
      await expect.poll(() => voice(user.page, "mic")).toBe("on");
      await expect.poll(async () => await avatarOf(user.page, user.id) !== null).toBe(true);
    } finally { await user.page.context().close(); }
  });
}

test("logout clears all tabs sharing a family and preserves another family", async ({ browser, baseURL }) => {
  test.setTimeout(90_000);
  const user = await joinWithVoice(browser, baseURL, `퇴장${Math.random().toString(36).slice(2, 6)}`);
  const other = await joinWithVoice(browser, baseURL, `유지${Math.random().toString(36).slice(2, 6)}`);
  const tab = await user.page.context().newPage();
  try {
    await tab.goto("/");
    await expect(tab.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open");
    await openLogout(tab);
    await tab.getByRole("button", { name: ko.logout.button }).click();
    await expect(tab).toHaveURL(/\/login/);
    await expect(user.page).toHaveURL(/\/login/);
    await expect.poll(() => voice(other.page, "status")).toBe("connected");
    await expect(other.page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open");
  } finally {
    await user.page.context().close(); await other.page.context().close();
  }
});
