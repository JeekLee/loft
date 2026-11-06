import { expect, test } from "@playwright/test";
import ko from "../../src/shared/lib/i18n/ko.json" with { type: "json" };
import { ApiSession, approveByName, revokeAllNamed } from "./live-client";
import { listener, closeOpened, runId } from "./playback-page";
import { clickDoor, clickMap, mapView, pageApi, rideTo } from "./world-page";
import { fetchViewer } from "./dev-login";
const prefix = "E2E K4 ";
test.afterEach(closeOpened);
test("owner management: regulars, queue policy, realtime kick and banned entry", async ({
  browser,
  baseURL,
}) => {
  test.setTimeout(180000);
  const run = runId(),
    admin = await ApiSession.admin();
  const { page: owner } = await listener(browser, baseURL, `주인${run}`, "k4-owner");
  const { page: guest, id: guestId } = await listener(browser, baseURL, `단골${run}`, "k4-guest");
  const guestName = `단골${run}#${(await fetchViewer(guest)).nickname!.tag}`;
  const name = `${prefix}${run}`;
  await pageApi(owner, "POST", "/api/studio-applications", { name, intro: "" });
  const studio = await approveByName(admin, name);
  try {
    for (const page of [owner, guest]) {
      await rideTo(page, studio.floor);
      await clickDoor(page, { slot: studio.slot });
      await expect.poll(async () => (await mapView(page))?.mapId, { timeout: 15000 }).toBe("studio");
    }
    await clickMap(owner, 128, 71);
    await expect(owner.getByRole("dialog", { name: ko.computer.manageTitle })).toBeVisible({
      timeout: 15000,
    });
    await owner.getByRole("tab", { name: ko.management.tabs.regulars }).click();
    await owner.getByRole("button", { name: ko.management.regulars.inside }).click();
    await owner
      .getByRole("dialog", { name: ko.management.regulars.inside })
      .getByRole("button", { name: ko.management.regulars.add, exact: true })
      .click();
    await expect(owner.getByText(ko.management.regulars.added)).toBeVisible();
    const regulars = await owner.request.get("/api/me/studio/regulars");
    expect((await regulars.json()).regulars.map((r: { userId: string }) => r.userId)).toEqual([guestId]);
    await owner.getByRole("tab", { name: ko.management.tabs.queue }).click();
    await owner.getByRole("radio", { name: ko.management.queue.OWNER_AND_REGULARS }).click();
    await owner.getByRole("button", { name: ko.management.queue.save }).click();
    await expect(owner.getByRole("radio", { name: ko.management.queue.OWNER_AND_REGULARS })).toBeChecked();
    await expect
      .poll(
        async () =>
          (await (await owner.request.get(`/api/studios/${studio.studioId}/playback`)).json()).queuePolicy,
      )
      .toBe("OWNER_AND_REGULARS");
    await owner.getByRole("tab", { name: ko.management.tabs.kick }).click();
    await owner.getByRole("radio", { name: guestName, exact: true }).check();
    await owner.getByRole("combobox", { name: ko.management.kick.when }).selectOption("10");
    await owner.getByRole("button", { name: ko.management.kick.continue }).click();
    await owner
      .getByRole("dialog", { name: /내보낼까요/u })
      .getByRole("button", { name: ko.management.kick.immediate, exact: true })
      .click();
    await expect(guest.getByText(ko.management.notice.kicked, { exact: true })).toBeVisible();
    await expect.poll(async () => (await mapView(guest))?.mapId).toBe("floor-template");
    await clickDoor(guest, { slot: studio.slot });
    await expect(
      guest.getByText(ko.management.notice.banned.replace("{{minutes}}", "10"), { exact: true }),
    ).toBeVisible();
    await owner.getByRole("tab", { name: ko.management.tabs.regulars }).click();
    await owner.getByRole("button", { name: ko.management.regulars.remove, exact: true }).click();
    await expect(owner.getByText(ko.management.regulars.removed)).toBeVisible();
    expect((await (await owner.request.get("/api/me/studio/regulars")).json()).regulars).toEqual([]);
  } finally {
    await revokeAllNamed(admin, prefix);
  }
});
