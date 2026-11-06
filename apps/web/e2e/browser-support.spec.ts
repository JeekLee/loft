import { ClientMessageSchema, create, fromBinary, ServerMessageSchema, toBinary } from "@loft/protocol";
import { expect, test } from "./hermetic-fixtures";
import { answerPing } from "./pong";
import avatarManifest from "../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

import { capabilityEvidence } from "./capability-evidence";

test("measured browser API surface permits login without a site-wide perform gate", async ({ page, browserName }) => {
  await page.route("**/api/me", route => route.fulfill({ status: 401, body: "{}" }));
  await page.goto("/login");
  const surface = await page.evaluate(() => ({
    core: [globalThis.WebSocket, globalThis.AudioContext].every(api => typeof api === "function"),
    decode: [globalThis.AudioDecoder, globalThis.AudioWorkletNode].every(api => typeof api === "function"),
    scriptTransform: typeof globalThis.RTCRtpScriptTransform === "function",
    legacy: [globalThis.RTCRtpSender, globalThis.RTCRtpReceiver].every(api =>
      typeof (api?.prototype as { createEncodedStreams?: unknown })?.createEncodedStreams === "function"),
  }));
  expect(surface).toEqual({ core: true, decode: true, scriptTransform: browserName === "chromium", legacy: browserName === "chromium" });
  await expect(page.getByRole("link", { name: ko.login.continueWithGoogle })).toBeVisible();
  await expect(page.getByRole("heading", { name: ko.browserSupport.title })).toHaveCount(0);
});

test("missing core shows only the notice before login, API and sockets", async ({ page }, info) => {
  let requests = 0;
  let sockets = 0;
  page.on("request", request => { if (new URL(request.url()).pathname.startsWith("/api/")) requests++; });
  page.on("websocket", socket => { if (new URL(socket.url()).pathname === "/ws") sockets++; });
  await page.addInitScript(() => { Reflect.deleteProperty(globalThis, "AudioContext"); });
  await page.goto("/login");
  await expect(page.getByRole("heading", { name: ko.browserSupport.title })).toBeInViewport();
  await expect(page.getByText(ko.browserSupport.description)).toBeVisible();
  await expect(page.getByRole("button")).toHaveCount(0);
  await expect(page.getByRole("link")).toHaveCount(0);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  expect(requests).toBe(0);
  expect(sockets).toBe(0);
  await capabilityEvidence(page, info, "unsupported-core");
});

test("without encoded streams a visitor can sign in and enter the world", async ({ page }) => {
  await page.addInitScript(() => {
    for (const api of [globalThis.RTCRtpSender, globalThis.RTCRtpReceiver])
      if (api) Reflect.deleteProperty(api.prototype, "createEncodedStreams");
  });
  let loggedIn = false;
  await page.route("**/api/me", route => route.fulfill(loggedIn ? { json: {
    id: "me", email: "luna@example.com", role: "USER", nickname: { name: "루나", tag: "1234", display: "루나#1234" },
    avatar: avatarManifest.default, onboarding: "COMPLETE",
  } } : { status: 401, body: "{}" }));
  await page.route("**/oauth2/authorization/google", route => {
    loggedIn = true;
    // WebKit's interception protocol cannot fulfill 3xx responses. Model the provider's return
    // navigation with an HTML redirect while keeping the authenticated session stub hermetic.
    return route.fulfill({ contentType: "text/html", body: '<!doctype html><meta http-equiv="refresh" content="0;url=/">' });
  });
  await page.route("**/api/me/studio", route => route.fulfill({ json: { studio: null, application: null, notices: [] } }));
  await page.route("**/api/me/blocks", route => route.fulfill({ json: [] }));
  await page.route("**/api/voice/token", route => route.fulfill({ status: 404 }));
  await page.routeWebSocket(/\/ws$/, ws => ws.onMessage(data => {
    if (typeof data === "string" || answerPing(ws, data)) return;
    if (fromBinary(ClientMessageSchema, new Uint8Array(data)).body.case !== "joinWorld") return;
    ws.send(Buffer.from(toBinary(ServerMessageSchema, create(ServerMessageSchema, {
      scope: { worldId: "loft", floorId: "1" },
      body: { case: "snapshot", value: { seq: 1n, selfUserId: "me", floor: { floorId: "1", number: 1, mapId: "hall-1f" } } },
    }))));
  }));
  await page.goto("/login");
  await page.getByRole("link", { name: ko.login.continueWithGoogle }).click();
  await expect(page.locator("[data-shell-hud] [data-display-name]")).toHaveText("루나#1234");
  await expect(page.getByRole("heading", { name: ko.browserSupport.title })).toHaveCount(0);
});
