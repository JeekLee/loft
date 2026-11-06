import { expect, test } from "./hermetic-fixtures";

type BrowserSurface = {
  RTCRtpSender: { prototype: { createEncodedStreams?: unknown } };
  RTCRtpReceiver: { prototype: { createEncodedStreams?: unknown } };
  AudioDecoder?: unknown;
  AudioWorkletNode?: unknown;
  document: { documentElement: { scrollWidth: number } };
  innerWidth: number;
};

test("Chromium exposes every required browser API", async ({ page }) => {
  await page.route("**/api/me", (route) => route.fulfill({ status: 401, body: "{}" }));
  await page.goto("/login");
  expect(await page.evaluate(() => {
    const globals = globalThis as unknown as BrowserSurface;
    const sender = globals.RTCRtpSender.prototype;
    const receiver = globals.RTCRtpReceiver.prototype;
    return [sender.createEncodedStreams, receiver.createEncodedStreams, globals.AudioDecoder, globals.AudioWorkletNode]
      .map((api) => typeof api === "function");
  })).toEqual([true, true, true, true]);
  await expect(page.getByRole("link", { name: /Google/ })).toBeVisible();
});

test("missing encoded streams shows only the notice before login at mobile size", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  let requests = 0;
  let sockets = 0;
  page.on("request", (request) => { if (new URL(request.url()).pathname.startsWith("/api/")) requests++; });
  page.on("websocket", (socket) => { if (new URL(socket.url()).pathname === "/ws") sockets++; });
  await page.addInitScript(() => {
    Reflect.deleteProperty((globalThis as unknown as BrowserSurface).RTCRtpSender.prototype, "createEncodedStreams");
  });
  await page.goto("/login");
  const heading = page.getByRole("heading", { name: "Chrome·Edge 같은 크롬 계열 브라우저에서 이용해 주세요" });
  await expect(heading).toBeVisible();
  await expect(page.getByText("Loft 는 크롬 계열 브라우저(Chrome, Edge, Whale, Opera 등)에서만 동작해요.")).toBeVisible();
  await expect(page.getByRole("button")).toHaveCount(0);
  await expect(page.getByRole("link")).toHaveCount(0);
  const bounds = await heading.boundingBox();
  expect(bounds).not.toBeNull();
  expect(bounds!.width).toBeGreaterThan(0);
  expect(bounds!.height).toBeGreaterThan(0);
  expect(bounds!.x).toBeGreaterThanOrEqual(0);
  expect(bounds!.x + bounds!.width).toBeLessThanOrEqual(390);
  expect(bounds!.y).toBeGreaterThanOrEqual(0);
  expect(bounds!.y + bounds!.height).toBeLessThanOrEqual(844);
  expect(await page.evaluate(() => {
    const globals = globalThis as unknown as BrowserSurface;
    return globals.document.documentElement.scrollWidth <= globals.innerWidth;
  })).toBe(true);
  expect(requests).toBe(0);
  expect(sockets).toBe(0);
});
