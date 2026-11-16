import { randomUUID } from "node:crypto";
import { mkdirSync } from "node:fs";
import { join } from "node:path";

import type { ServerMessage } from "@loft/protocol";
import { type Browser, expect, type Page } from "@playwright/test";

import avatarManifest from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import type { components } from "../../src/shared/api/http/schema";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { gotoWorld } from "../support";
import { devLogin, fetchViewer, uniqueEmail } from "./dev-login";
import { t, track } from "./playback-page";
import { settingsEntry } from "./support/settings";
import { captureSocket } from "./notifications-page";
import { pageApi, recordWire } from "./world-page";

// Shared helpers of the M22 L live specs (쪽지 and friend perform alerts): people made through the API, the ✉/🔔 HUD,
// the 쪽지함 window, Settings › 알림 and the screenshot gallery (LOFT_E2E_EVIDENCE_DIR, as the W1/W2 hermetic specs).

export { ko, t };
export type Size = { width: number; height: number };
export const DESKTOP: Size = { width: 1920, height: 1080 };
export const PHONE: Size = { width: 412, height: 915 };
export const sizes = [{ phone: false, size: DESKTOP, tag: "desktop 1920" }, { phone: true, size: PHONE, tag: "phone 412" }] as const;

export type Person = { page: Page; id: string; name: string; tag: string; handle: string; wire: ServerMessage[]; navigations: () => number };

/**
 * A new account made through the API in its own browser context (dev login, nickname, default avatar), then the world
 * at `/` with its map and own avatar drawn. Phone contexts are touch devices like the friends-visit phone scenario.
 */
export async function person(browser: Browser, baseURL: string | undefined, name: string, label: string, size: Size = DESKTOP, { socket = false } = {}): Promise<Person> {
  const phone = size.width === PHONE.width;
  const context = await browser.newContext({ baseURL, viewport: size, ...(phone ? { isMobile: true, hasTouch: true } : {}) });
  const page = track(await context.newPage());
  await devLogin(page, uniqueEmail(label));
  await pageApi(page, "PUT", "/api/me/nickname", { name });
  await pageApi(page, "PUT", "/api/me/avatar", avatarManifest.default);
  const viewer = await fetchViewer(page);
  const tag = viewer.nickname?.tag ?? "";
  // Before the first navigation: every /ws frame decoded, and (on request) the app socket kept for dropSocket.
  const wire = recordWire(page);
  if (socket) await captureSocket(page);
  await gotoWorld(page, { mapId: "hall-1f" });
  await expect(page.getByTestId("connection-indicator")).toHaveAttribute("data-status", "open");
  // "Without a reload": document loads after the world loaded (history entries of phone sheets are not loads).
  let navigations = 0;
  page.on("load", () => navigations++);
  return { page, id: viewer.id, name, tag, handle: `${name}#${tag}`, wire, navigations: () => navigations };
}

/** `from` asks `to`, `to` accepts: friends through the real REST paths (friends*.live pattern). */
export async function befriend(from: Person, to: Person) {
  await pageApi(from.page, "POST", "/api/friends/requests", { userId: to.id });
  await pageApi(to.page, "POST", `/api/friends/requests/${from.id}/accept`);
}

export type SendResult = { status: number; body: { code?: string; message?: string } & Partial<components["schemas"]["SentMessage"]>; retryAfter: string | null };
/** `POST /api/me/messages` with the page's session; never asserts, so refusals can be compared. */
export async function sendMessage(page: Page, recipientId: string, body: string): Promise<SendResult> {
  const xsrf = (await page.context().cookies()).find(c => c.name === "XSRF-TOKEN")?.value ?? "";
  const response = await page.request.post("/api/me/messages", { data: { recipientId, body, clientId: randomUUID() }, headers: { "X-XSRF-TOKEN": xsrf } });
  return { status: response.status(), body: await response.json() as SendResult["body"], retryAfter: response.headers()["retry-after"] ?? null };
}
export async function sent(page: Page, recipientId: string, body: string) {
  const result = await sendMessage(page, recipientId, body);
  expect(result.status, `POST /api/me/messages → ${result.status} ${JSON.stringify(result.body)}`).toBe(201);
  return result.body as components["schemas"]["SentMessage"];
}

type Conversations = components["schemas"]["ConversationPage"];
export async function conversations(page: Page): Promise<Conversations> {
  const response = await page.request.get("/api/me/conversations");
  expect(response.status()).toBe(200);
  return await response.json() as Conversations;
}
type Inbox = { items: components["schemas"]["NotificationItem"][]; unreadCount: number };
export async function notifications(page: Page): Promise<Inbox> {
  const response = await page.request.get("/api/me/notifications");
  expect(response.status()).toBe(200);
  return await response.json() as Inbox;
}
export async function lookup(page: Page, handle: string) {
  const response = await page.request.get(`/api/messages/recipients?handle=${encodeURIComponent(handle)}`);
  expect(response.status()).toBe(200);
  return await response.json() as components["schemas"]["MessageRecipient"];
}

export const envelope = (page: Page, count: number) => page.getByRole("button", { name: t(ko.message.hudButton, { count }), exact: true });
export const bell = (page: Page, count: number) => page.getByRole("button", { name: t(ko.notification.badge, { count }), exact: true });
export const inbox = (page: Page) => page.getByRole("dialog", { name: ko.notification.title, exact: true });
export const messagesWindow = (page: Page) => page.getByRole("dialog", { name: ko.message.title, exact: true });
export const thread = (page: Page, name: string) => messagesWindow(page).getByRole("region", { name, exact: true });
export const inboxRow = (page: Page, text: string) => inbox(page).locator("[data-notification-id]").filter({ hasText: text });
export const performToast = (page: Page) => page.locator("[data-perform-toast]");
export const refusalCopy = (code: keyof typeof ko.message.error) => ko.message.error[code];

/** Opens the 쪽지함 from the ✉ HUD button (which says how many conversations are unread). */
export async function openMessages(page: Page, unread: number) {
  await envelope(page, unread).click();
  await expect(messagesWindow(page)).toBeVisible();
  return messagesWindow(page);
}
/** Selects the conversation with `name` in the open 쪽지함 list and returns its thread. */
export async function openConversation(page: Page, name: string) {
  await messagesWindow(page).getByRole("button", { name: new RegExp(`^${name}`, "u") }).click();
  await expect(thread(page, name)).toBeVisible();
  return thread(page, name);
}

/**
 * 쪽지함 › + 새 쪽지 › 받는 사람 = `handle` (exact 닉네임#태그 lookup on Enter). Returns the dialog: a refusal the
 * server reports for that person (R33) is its alert, with 보내기 disabled.
 */
export async function composeTo(page: Page, unread: number, handle: string) {
  await openMessages(page, unread);
  await messagesWindow(page).getByRole("button", { name: ko.message.new, exact: true }).click();
  const dialog = page.getByRole("dialog", { name: ko.message.compose.title, exact: true });
  await expect(dialog.getByText(ko.message.compose.help, { exact: true })).toBeVisible();
  const lookedUp = page.waitForResponse(r => new URL(r.url()).pathname === "/api/messages/recipients" && r.request().method() === "GET");
  const recipient = dialog.getByRole("textbox", { name: ko.message.compose.recipient, exact: true });
  await recipient.fill(handle);
  await recipient.press("Enter");
  expect((await lookedUp).status()).toBe(200);
  return dialog;
}

/** Settings › 알림 › 쪽지 받기 = `choice` through the screen; waits for the server to store it. */
export async function setReceive(page: Page, choice: "EVERYONE" | "FRIENDS" | "NOBODY") {
  await settingsEntry(page).click();
  const settings = page.getByRole("dialog", { name: ko.settingsWindow.title, exact: true });
  await settings.getByRole("tab", { name: ko.settingsWindow.notifications, exact: true }).click();
  const group = settings.getByRole("radiogroup", { name: ko.message.settings.receive, exact: true });
  const stored = page.waitForResponse(r => new URL(r.url()).pathname === "/api/me/message-settings" && r.request().method() === "PUT");
  await group.locator("label").filter({ hasText: ko.message.settings[choice] }).click();
  expect((await stored).ok()).toBe(true);
  await expect(group.getByRole("radio", { name: ko.message.settings[choice], exact: true })).toBeChecked();
  const response = await page.request.get("/api/me/message-settings");
  expect(await response.json()).toEqual({ receive: choice });
  return settings;
}

/** Screenshot for the gallery when LOFT_E2E_EVIDENCE_DIR is set (W2 pattern), into its `L-evidence/` folder. */
export async function shot(page: Page, name: string) {
  const root = process.env.LOFT_E2E_EVIDENCE_DIR;
  if (!root) return;
  const dir = join(root, "L-evidence");
  mkdirSync(dir, { recursive: true });
  await page.screenshot({ path: join(dir, `${name}.png`) });
}
