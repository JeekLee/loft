/// <reference lib="dom" />
import { type Page } from "@playwright/test";
import { expect, test } from "./support/diagnostics";
import avatar from "../../public/assets/art/avatar/avatar-manifest.json" with { type: "json" };
type CoexistHarness = {
  join(): Promise<void>; leave(): void; enableMic(): Promise<string>; disableMic(): Promise<void>;
  silenceVoice(id: string, silent: boolean): void; replaceMusic(source: "UPLOAD" | "SOUNDCLOUD"): void; dispose(): void;
  probe(): { id: string | null; voice: string; mic: string; music: string; source: string; position: number | null;
    outputRms: number; receivedRms: number; context: string; unexpectedPauses: string[]; subscribed: string[] };
};
import { devLogin, uniqueEmail } from "./dev-login";
import { pageApi } from "./world-page";
import { silentMp3 } from "./mp3";

type FixtureWindow = { __coexist: CoexistHarness };
const probe = (page: Page) => page.evaluate(() => (window as unknown as FixtureWindow).__coexist.probe());
const remoteAudible = (page: Page) => expect.poll(async () => (await probe(page)).outputRms, { timeout: 15000 }).toBeGreaterThan(.02);
const advancing = async (page: Page) => {
  await expect.poll(async () => (await probe(page)).music).toBe("playing");
  const before = (await probe(page)).position!;
  await expect.poll(async () => (await probe(page)).position).toBeGreaterThan(before + 250);
  expect((await probe(page)).unexpectedPauses).toEqual([]);
};

test("real voice join, mic publish, leave/rejoin and mic toggles coexist with mp3 and fake-SC replacements", async ({ browser, baseURL }, info) => {
  test.setTimeout(120000);
  const contexts = await Promise.all([browser.newContext({ baseURL, permissions: ["microphone"] }), browser.newContext({ baseURL, permissions: ["microphone"] })]);
  try {
    const pages = await Promise.all(contexts.map(context => context.newPage()));
    const mp3 = silentMp3(120);
    for (const [i, page] of pages.entries()) {
      await devLogin(page, uniqueEmail(`coexist-${i}`));
      await pageApi(page, "PUT", "/api/me/nickname", { name: `공존${i}` });
      await pageApi(page, "PUT", "/api/me/avatar", avatar.default);
      await page.route(/\/coexist\.mp3(?:\?.*)?$/, route => route.fulfill({ contentType: "audio/mpeg", body: mp3 }));
      await page.route("https://w.soundcloud.com/**", route => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
      await page.goto("/e2e/fixtures/voice-coexist.html");
      await expect.poll(async () => (await probe(page)).id).not.toBeNull();
    }
    const [listener, speaker] = pages as [Page, Page];
    const measurements: Record<string, unknown>[] = [];
    const record = async (phase: string) => { measurements.push({ phase, ...await probe(listener) }); };
    const listenerId = (await probe(listener)).id!, speakerId = (await probe(speaker)).id!;
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.replaceMusic("UPLOAD"));
    await advancing(listener);
    expect((await probe(listener)).outputRms).toBeLessThan(.005); // no remote signal before joining
    await record("native music before voice join");
    await speaker.evaluate(() => (window as unknown as FixtureWindow).__coexist.join());
    await expect.poll(async () => (await probe(speaker)).voice, { timeout: 15000 }).toBe("connected");
    await speaker.evaluate(() => (window as unknown as FixtureWindow).__coexist.enableMic());
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.join());
    await expect.poll(async () => (await probe(listener)).voice, { timeout: 15000 }).toBe("connected");
    await remoteAudible(listener); await advancing(listener);
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.enableMic());
    await expect.poll(async () => (await probe(listener)).mic).toBe("on");
    await remoteAudible(speaker);
    // A negative control distinguishes a received-track analyser from audible post-gain output.
    await listener.evaluate(id => (window as unknown as FixtureWindow).__coexist.silenceVoice(id, true), speakerId);
    await expect.poll(async () => (await probe(listener)).receivedRms).toBeGreaterThan(.02);
    await expect.poll(async () => (await probe(listener)).outputRms).toBeLessThan(.005);
    await record("zero participant gain, received RTP remains audible before gain");
    await advancing(listener); // music itself cannot satisfy the remote-voice measurement
    await listener.evaluate(id => (window as unknown as FixtureWindow).__coexist.silenceVoice(id, false), speakerId);
    await remoteAudible(listener);
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.leave());
    await expect.poll(async () => (await probe(listener)).voice).toBe("off");
    await expect.poll(async () => (await probe(speaker)).outputRms).toBeLessThan(.005);
    await expect.poll(async () => (await probe(listener)).outputRms).toBeLessThan(.005);
    await advancing(listener); await record("voice left, native mp3 still advances");
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.join());
    await expect.poll(async () => (await probe(listener)).voice, { timeout: 15000 }).toBe("connected");
    await remoteAudible(listener); await advancing(listener);
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.enableMic());
    await remoteAudible(speaker);
    for (const source of ["UPLOAD", "SOUNDCLOUD", "SOUNDCLOUD", "UPLOAD"] as const) {
      await listener.evaluate(source => (window as unknown as FixtureWindow).__coexist.replaceMusic(source), source);
      await advancing(listener); await remoteAudible(listener); await remoteAudible(speaker);
      await record(`replacement ${source}`);
      await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.disableMic());
      await expect.poll(async () => (await probe(listener)).mic).toBe("off");
      await expect.poll(async () => (await probe(speaker)).outputRms).toBeLessThan(.005);
      await remoteAudible(listener); await advancing(listener);
      await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.enableMic());
      await expect.poll(async () => (await probe(listener)).mic).toBe("on");
      await remoteAudible(speaker);
    }
    // Leave while SC is playing, verify native/widget progress, then reconnect the same real voice session.
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.replaceMusic("SOUNDCLOUD"));
    await advancing(listener);
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.leave());
    await expect.poll(async () => (await probe(listener)).voice).toBe("off");
    await expect.poll(async () => (await probe(speaker)).outputRms).toBeLessThan(.005);
    await expect.poll(async () => (await probe(listener)).outputRms).toBeLessThan(.005);
    await advancing(listener);
    expect((await probe(listener)).context).toBe("running");
    await record("voice left, fake SC still advances");
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.join());
    await expect.poll(async () => (await probe(listener)).voice, { timeout: 15000 }).toBe("connected");
    await remoteAudible(listener); await advancing(listener);
    await listener.evaluate(() => (window as unknown as FixtureWindow).__coexist.enableMic());
    await remoteAudible(speaker);
    expect((await probe(listener)).subscribed).toContain(speakerId);
    expect((await probe(speaker)).subscribed).toContain(listenerId);
    await record("voice rejoined and mic republished");
    console.log("post-gain voice/music lifecycle", JSON.stringify(measurements));
    await info.attach("post-gain-coexistence", { body: JSON.stringify(await Promise.all(pages.map(probe))), contentType: "application/json" });
    for (const page of pages) await page.evaluate(() => (window as unknown as FixtureWindow).__coexist.dispose());
  } finally { await Promise.all(contexts.map(context => context.close())); }
});
