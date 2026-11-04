import { expect, type Page } from "@playwright/test";

/**
 * Signs the browser context in through the server's `POST /api/dev/login` (bean exists only under the
 * `dev`/`e2e` Spring profiles) as if Google had returned `email`. CSRF is double-submit: any response
 * under `/api/**` (here the anonymous 401 of `GET /api/me`) sets the `XSRF-TOKEN` cookie, which goes back
 * as the `X-XSRF-TOKEN` header.
 */
export async function devLogin(page: Page, email: string): Promise<void> {
  await page.request.get("/api/me");
  const xsrf = (await page.context().cookies()).find((cookie) => cookie.name === "XSRF-TOKEN");
  expect(xsrf, "XSRF-TOKEN cookie from /api/me").toBeDefined();
  const response = await page.request.post("/api/dev/login", {
    data: { email },
    headers: { "X-XSRF-TOKEN": xsrf?.value ?? "" },
  });
  expect(response.status(), "POST /api/dev/login").toBe(204);
}

/** The viewer as the server sees it (`GET /api/me`) with the browser context's session. */
export type LiveViewer = {
  id: string;
  nickname: { tag: string } | null;
  avatar: Record<string, string> | null;
  onboarding: "NICKNAME" | "AVATAR" | "COMPLETE";
};

export async function fetchViewer(page: Page): Promise<LiveViewer> {
  const response = await page.request.get("/api/me");
  expect(response.status(), "GET /api/me").toBe(200);
  return (await response.json()) as LiveViewer;
}

/** A unique dev-login email per test run, so reruns against the same database never meet an old account. */
export function uniqueEmail(label: string): string {
  return `${label}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}@e2e.loft.test`;
}
