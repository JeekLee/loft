import { expect, test } from "./hermetic-fixtures";

test("raw MP3 and Opus decoder offsets are measured and normalized at runtime", async ({ page }, info) => {
  await page.route("**/decoder-probe", route => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
  await page.goto("/decoder-probe");
  const results = await page.evaluate(async () => {
    const mp3Path = "/src/features/playback-player/lib/mp3-delay.ts";
    const codecPath = "/src/shared/lib/codec-delay/index.ts";
    const { mp3DecoderDelay } = await import(mp3Path);
    const { opusDecoderAdjustment } = await import(codecPath);
    const pathModule = "/src/entities/voice/model/receiver-path.ts";
    const { receiverPath } = await import(pathModule);
    return { receiverPath: receiverPath(), mp3_48000: await mp3DecoderDelay(48000), mp3_44100: await mp3DecoderDelay(44100), opusAdjustment: await opusDecoderAdjustment(),
      scriptTransform: typeof (globalThis as { RTCRtpScriptTransform?: unknown }).RTCRtpScriptTransform === "function" };
  });
  console.log("M13 decoder delays", info.project.name, JSON.stringify(results));
  expect(results.mp3_48000).toBe(529);
  expect(results.mp3_44100).toBe(529);
  expect(results.opusAdjustment).toBe(0);
  if (info.project.name === "webkit") {
    expect(results.scriptTransform).toBe(false);
    expect(results.receiverPath).toBeNull();
  }
});
