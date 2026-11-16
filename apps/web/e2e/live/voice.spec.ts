import { expect, test } from "./support/diagnostics";

import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };

import { avatarOf, mapView, pageApi, peopleList, rideTo, TILE, troubleOf } from "./world-page";
import {
  allowedOf,
  audioBytes,
  bytesStopped,
  cell,
  forceSubscribe,
  hears,
  joinWithVoice,
  notAllowed,
  publicationStatus,
  rmsOf,
  setMic,
  silent,
  voice,
  walkTo,
} from "./voice-page";

// Live voice (M3 V9): real browsers, the real server (it computes the symmetric hearing set and sends
// VoiceAudibleSet), and a real LiveKit (e2e-live.sh). Chromium's fake microphone plays a steady 440 Hz tone
// (playwright.live.config.ts). What a page hears is judged on the audio it actually receives, never on what it asked
// for (`subscribedIds()` reports desire, not delivery — V6 review):
//   - `window.__loftVoice.rms(id)`: RMS of the received track before the distance gain (null = no track);
//   - every RTCPeerConnection's inbound audio `bytesReceived`, sampled in the page every 100 ms and summed as growth
//     per (connection, stat id), so bytes of a receiver that went away still count (V1 spike E5r) and a counter
//     that restarts is never hidden behind its old maximum.
// The SFU enforces the speaker's allow list (ADR-0014): a far listener must get 0 bytes, not just silence. To prove
// that the allow list alone does it, every listener here behaves like a modified client: it force-subscribes to the
// speakers it is tested against (`__loftVoice.forceSubscribe`, ignoring its own session's unsubscribes), so only
// the speaker's publisher-side permission (ruling R18) can keep the bytes away. LiveKit then reports the
// publication `not_allowed` to that listener.
// Helpers (byte counter, hooks, map cells of hall-1f): voice-page.ts.

test("voice follows distance, blocks, floors and the mic; a far listener never receives a byte", async ({ browser, baseURL }) => {
  test.setTimeout(240_000);
  const run = Math.random().toString(36).slice(2, 6);
  const a = await joinWithVoice(browser, baseURL, `에이${run}`);
  const b = await joinWithVoice(browser, baseURL, `비${run}`);

  // Both stand in the west part of the hall, two tiles apart: they hear each other (the server's set reached both,
  // and each allows the other on the SFU).
  await walkTo(a.page, a.id, cell(3, 4));
  await walkTo(b.page, b.id, cell(5, 4));
  await expect.poll(() => allowedOf(a.page), { message: "A allows B" }).toContain(b.id);
  await expect.poll(() => allowedOf(b.page), { message: "B allows A" }).toContain(a.id);
  // From here on both are hostile listeners towards each other: their own sessions can no longer unsubscribe, so
  // every "no bytes" below is the speaker's allow list at work.
  await forceSubscribe(a.page, b.id);
  await forceSubscribe(b.page, a.id);

  // A turns the mic on: B receives A's tone.
  await setMic(a.page, true);
  await hears(b.page, a.id, "B hears A nearby");

  // B walks east, more than 6 tiles away: A's allow list drops B, B's received RMS for A falls to ~0 and B's inbound
  // audio stops (the SFU stops sending, not just a zero gain).
  await walkTo(b.page, b.id, cell(12, 5));
  expect(Math.hypot(12 - 3, 5 - 4)).toBeGreaterThan(6);
  await expect.poll(() => allowedOf(a.page), { message: "A's allow list excludes far B" }).not.toContain(b.id);
  await notAllowed(b.page, a.id, "LiveKit refuses far B A's track");
  await silent(b.page, a.id, "B no longer hears far A");
  await bytesStopped(b.page, "no audio bytes reach far B");

  // B comes back: hears A again.
  await walkTo(b.page, b.id, cell(5, 4));
  await expect.poll(() => allowedOf(a.page)).toContain(b.id);
  await hears(b.page, a.id, "B hears A again after coming back");

  // Privacy (R18): A and B move to the east end; C arrives at a spawn (4,4)/(5,4), more than 6 tiles from A, and
  // stays there while A talks and B keeps hearing A. C is hostile: it force-subscribes to A's track. LiveKit marks it
  // not_allowed and C receives no audio byte at all — the barrier is B's own received bytes growing by a few
  // seconds of audio meanwhile.
  await walkTo(a.page, a.id, cell(12, 5));
  await walkTo(b.page, b.id, cell(11, 5));
  await hears(b.page, a.id, "B hears A at the east end");
  const c = await joinWithVoice(browser, baseURL, `씨${run}`);
  const cAt = await avatarOf(c.page, c.id);
  expect(Math.hypot((cAt?.x ?? 0) - cell(12, 5).x, (cAt?.y ?? 0) - cell(12, 5).y) / TILE, "C stands > 6 tiles from A").toBeGreaterThan(6);
  await expect.poll(() => voice(c.page, "version"), { message: "C applied its first set" }).not.toBe("0");
  await expect.poll(async () => (await publicationStatus(c.page, a.id)) !== null, { message: "C sees A's track" }).toBe(true);
  await forceSubscribe(c.page, a.id);
  // LiveKit's own view (the session's store is bypassed): C wants the track ("desired") but never gets it.
  await expect.poll(async () => (await publicationStatus(c.page, a.id))?.subscription, { message: "C wants A's track" }).toBe("desired");
  await notAllowed(c.page, a.id, "LiveKit refuses hostile C A's track");
  const bBefore = await audioBytes(b.page);
  await expect.poll(() => audioBytes(b.page), { message: "B keeps receiving A", timeout: 15_000 }).toBeGreaterThan(bBefore + 20_000);
  expect(await audioBytes(c.page), "far C received no audio byte").toBe(0);
  expect(await rmsOf(c.page, a.id)).toBe(0);
  expect(await allowedOf(a.page), "A never allowed C").not.toContain(c.id);
  expect((await publicationStatus(c.page, a.id))?.subscription, "C never got A's track").not.toBe("subscribed");
  await c.page.context().close();

  // Block (mutual, R8): B turns the mic on too, they hear each other; A blocks B from the people tab. Neither hears
  // the other, and both allow lists drop the other.
  await setMic(b.page, true);
  await hears(a.page, b.id, "A hears B before the block");
  await hears(b.page, a.id, "B hears A before the block");
  const bName = `비${run}`;
  await peopleList(a.page).getByRole("button", { name: ko.world.people.menu.open.replace("{{name}}", bName) }).click();
  await a.page.getByRole("menuitem", { name: ko.world.people.menu.block }).click();
  await expect(peopleList(a.page).getByText(ko.world.people.blocked)).toBeVisible();
  await expect.poll(() => allowedOf(a.page), { message: "A's allow list drops blocked B" }).not.toContain(b.id);
  await expect.poll(() => allowedOf(b.page), { message: "B's allow list drops A who blocked B" }).not.toContain(a.id);
  await notAllowed(a.page, b.id, "LiveKit refuses A blocked B's track");
  await notAllowed(b.page, a.id, "LiveKit refuses B the track of A who blocked B");
  await silent(a.page, b.id, "A does not hear blocked B");
  await silent(b.page, a.id, "B does not hear A who blocked B");
  await bytesStopped(a.page, "no audio bytes reach A after the block");
  await bytesStopped(b.page, "no audio bytes reach B after the block");

  // Unblock (API) and they hear each other again.
  await pageApi(a.page, "DELETE", `/api/me/blocks/${b.id}`);
  await hears(a.page, b.id, "A hears B after the unblock");
  await hears(b.page, a.id, "B hears A after the unblock");

  // Mic off: B still has A in its set (still close) but receives silence.
  await setMic(a.page, false);
  await silent(b.page, a.id, "A's mic off: B hears silence");
  expect(await allowedOf(a.page)).toContain(b.id);

  // A floor apart: B takes the elevator to floor 2 — A and B drop each other and no audio reaches A from B.
  await setMic(a.page, true);
  await hears(b.page, a.id, "B hears A before the elevator");
  await rideTo(b.page, 2);
  await expect.poll(() => allowedOf(a.page), { message: "A's allow list drops B upstairs" }).not.toContain(b.id);
  await expect.poll(() => allowedOf(b.page), { message: "B allows nobody upstairs" }).toEqual([]);
  await notAllowed(b.page, a.id, "LiveKit refuses B upstairs A's track");
  await notAllowed(a.page, b.id, "LiveKit refuses A the track of B upstairs");
  await silent(b.page, a.id, "B upstairs does not hear A");
  await silent(a.page, b.id, "A does not hear B upstairs");
  await bytesStopped(a.page, "no audio bytes reach A from B upstairs");
  await bytesStopped(b.page, "no audio bytes reach B upstairs");
  expect((await mapView(b.page))?.avatars.some((v) => v.userId === a.id)).toBe(false);

  expect(await troubleOf(a.page)).toEqual([]);
  expect(await troubleOf(b.page)).toEqual([]);
  await a.page.context().close();
  await b.page.context().close();
});
