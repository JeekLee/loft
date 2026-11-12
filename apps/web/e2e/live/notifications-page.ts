import { expect, type Page } from "@playwright/test";
import type { components } from "../../src/shared/api/http/schema";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { fetchViewer } from "./dev-login";
import { ApiSession, approveByName } from "./live-client";
import { t } from "./playback-page";
import { pageApi } from "./world-page";

export { ko, t };
export const notificationFlagOff = process.env.LOFT_E2E_NOTIFICATIONS === "false";
export const notificationPrefix = "E2E M20 L ";
export const bell = (page: Page, count: number) => page.getByRole("button", { name: t(ko.notification.badge, { count }), exact: true });
export const inbox = (page: Page) => page.getByRole("dialog", { name: ko.notification.title, exact: true });
export const resultCard = (page: Page) => page.getByRole("region", { name: ko.studio.notice.region });
export const receivedText = (name: string) => t(ko.notification.kind.FRIEND_REQUEST_RECEIVED, { name });
export async function notifications(page: Page) {
  const response = await page.request.get("/api/me/notifications");
  expect(response.status()).toBe(200);
  return response.json() as Promise<{ items: components["schemas"]["NotificationItem"][]; unreadCount: number }>;
}
export async function sendRequest(from: Page, to: Page) {
  const { id } = await fetchViewer(to);
  await pageApi(from, "POST", "/api/friends/requests", { userId: id });
}
export async function openFriends(page: Page) {
  const expand = page.getByRole("button", { name: ko.shell.panelOpen, exact: true });
  if (await expand.isVisible()) await expand.click();
  await page.getByRole("tab", { name: ko.friends.tab, exact: false }).click();
  return page.getByRole("tabpanel");
}
export async function allocate(page: Page, admin: ApiSession, name: string) {
  await pageApi(page, "POST", "/api/studio-applications", { name, intro: "" });
  return approveByName(admin, name);
}

/** Capture the actual app socket before navigation, as in reconnect-resume.spec.ts. */
export async function captureSocket(page: Page) {
  await page.addInitScript(() => {
    const Native = WebSocket;
    globalThis.WebSocket = class extends Native {
      constructor(url: string | URL, protocols?: string | string[]) {
        super(url, protocols);
        if (new URL(String(url), location.href).pathname === "/ws") Object.assign(window, { __notificationSocket: this });
      }
    };
  });
}
export async function dropSocket(page: Page) {
  await page.evaluate(async () => {
    const socket = (window as unknown as { __notificationSocket: WebSocket }).__notificationSocket;
    await new Promise<void>(resolve => {
      if (socket.readyState === WebSocket.CLOSED) return resolve();
      socket.addEventListener("close", () => resolve(), { once: true });
      socket.close(4001, "notification resume test");
    });
  });
}
