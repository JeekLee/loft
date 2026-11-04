import http from "node:http";
import fs from "node:fs";
import { createRequire } from "node:module";
import { AccessToken, RoomServiceClient } from "livekit-server-sdk";
// Throwaway spike harness (docs/spikes/V1-livekit-subscription.md §8). Playwright comes from apps/web.
const require = createRequire(new URL("../../../apps/web/package.json", import.meta.url));
const { chromium } = require("@playwright/test");

export const WS = "ws://127.0.0.1:17880", HTTP = "http://127.0.0.1:17880";
// devkey/secret = the public placeholder keys of `livekit-server --dev`, not real credentials.
export const svc = new RoomServiceClient(HTTP, "devkey", "secret");
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const dir = new URL(".", import.meta.url).pathname;
const server = http.createServer((req, res) => {
  const f = req.url.startsWith("/lk.js") ? "lk.js" : "page.html"; // lk.js = livekit-client dist/livekit-client.umd.js
  res.writeHead(200, { "content-type": f.endsWith(".js") ? "text/javascript" : "text/html" });
  res.end(fs.readFileSync(dir + f));
});
await new Promise((r) => server.listen(Number(process.env.PAGE_PORT || 17890), "127.0.0.1", r));
const browser = await chromium.launch({ args: ["--use-fake-device-for-media-stream", "--use-fake-ui-for-media-stream", "--autoplay-policy=no-user-gesture-required"] });
export async function token(room, identity, ttl = "10m", grant = {}) {
  const at = new AccessToken("devkey", "secret", { identity, ttl });
  at.addGrant({ roomJoin: true, room, canPublish: true, canSubscribe: true, canPublishData: false, ...grant });
  return at.toJwt();
}
export async function client(room, identity, { autoSubscribe = false, ttl, grant } = {}) {
  const ctx = await browser.newContext({ permissions: ["microphone"] });
  const page = await ctx.newPage();
  page.on("pageerror", (e) => console.log(identity, "pageerror", e.message));
  await page.goto(`http://127.0.0.1:${process.env.PAGE_PORT || 17890}/`);
  await page.evaluate(([u, t, a]) => window.join(u, t, a), [WS, await token(room, identity, ttl, grant), autoSubscribe]);
  const c = {
    page, identity,
    ev: (fn, arg) => page.evaluate(fn, arg),
    events: () => page.evaluate(() => window.state.events),
    state: () => page.evaluate(() => window.state),
    subs: () => page.evaluate(() => window.subs()),
    sub: (id, on) => page.evaluate(([i, o]) => window.sub(i, o), [id, on]),
    bytes: (id) => page.evaluate((i) => window.bytes(i), id),
    sid: (id) => page.evaluate((i) => window.trackSid(i), id),
    mic: () => page.evaluate(() => window.mic()),
    close: () => ctx.close(),
  };
  return c;
}
export async function done() { await browser.close(); server.close(); }
export const show = async (label, c) => console.log(label, c.identity, JSON.stringify(await c.subs()), "\n   events:", (await c.events()).slice(-6).join(" | "));
