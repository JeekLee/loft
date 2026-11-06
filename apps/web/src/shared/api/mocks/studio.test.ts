// @vitest-environment jsdom
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it } from "vitest";

import { isApiError } from "@/shared/api/http";
import { adminStudioApi, studioApi } from "@/shared/api/studio";

import { createStudioMock, type StudioMockOptions } from "./studio";

const server = setupServer();

beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

function use(options: StudioMockOptions = {}) {
  const mock = createStudioMock(options);
  server.use(...mock.handlers);
  return mock;
}

const codeOf = async (promise: Promise<unknown>) => {
  try {
    await promise;
    return "ok";
  } catch (error) {
    return isApiError(error) ? `${error.status} ${error.code}` : String(error);
  }
};

describe("studio MSW handlers (S3 contract)", () => {
  it("starts with no studio, no application, no notices", async () => {
    use();
    await expect(studioApi.me()).resolves.toEqual({ studio: null, application: null, notices: [] });
  });

  it("applies (201 {id}), then a second application is STU-008", async () => {
    use();
    const { id } = await studioApi.apply({ name: " 밤 작업실 ", intro: "" });
    expect(id).toBeTruthy();
    const me = await studioApi.me();
    expect(me.application).toMatchObject({ id, name: "밤 작업실", status: "PENDING" });
    expect(await codeOf(studioApi.apply({ name: "또", intro: "" }))).toBe("409 STU-008");
  });

  it("validates name (STU-009) and intro (STU-010)", async () => {
    use();
    expect(await codeOf(studioApi.apply({ name: " ", intro: "" }))).toBe("400 STU-009");
    expect(await codeOf(studioApi.apply({ name: "a", intro: "가".repeat(201) }))).toBe("400 STU-010");
  });

  it("approve allocates the lowest free slot (2층 1–4, then 3층), notifies the applicant", async () => {
    use({ pendingApplications: 5 });
    const apps = await adminStudioApi.applications();
    const results = [];
    for (const app of apps) results.push(await adminStudioApi.approve(app.id));
    expect(results.map((r) => `${r.floor}-${r.slot}`)).toEqual(["2-1", "2-2", "2-3", "2-4", "3-1"]);
    await expect(adminStudioApi.applications()).resolves.toEqual([]);
    expect(await codeOf(adminStudioApi.approve(apps[0]!.id))).toBe("409 STU-013");
  });

  it("the viewer's own application: approve → studio + APPROVED notice; ack hides it", async () => {
    use();
    const { id } = await studioApi.apply({ name: "루나룸", intro: "" });
    await adminStudioApi.approve(id);
    const me = await studioApi.me();
    expect(me.studio).toMatchObject({ name: "루나룸", floor: 2, slot: 1, locked: false });
    expect(me.application).toBeNull();
    expect(me.notices).toEqual([expect.objectContaining({ kind: "APPROVED", floor: 2, slot: 1 })]);
    await studioApi.ackNotice(me.notices[0]!.id);
    await expect(studioApi.me()).resolves.toMatchObject({ notices: [] });
  });

  it("reject needs a reason (STU-014) and leaves a REJECTED notice with it", async () => {
    use();
    const { id } = await studioApi.apply({ name: "루나룸", intro: "" });
    expect(await codeOf(adminStudioApi.reject(id, "  "))).toBe("400 STU-014");
    await adminStudioApi.reject(id, "이름이 부적절해요");
    expect((await studioApi.me()).notices).toEqual([
      expect.objectContaining({ kind: "REJECTED", studioName: "루나룸", reason: "이름이 부적절해요" }),
    ]);
  });

  it("owner: rename, lock (STU-011), unlock, return; without a studio STU-012", async () => {
    use({ studio: { name: "원래", floor: 2, slot: 3 } });
    await expect(studioApi.rename(" 새 이름 ")).resolves.toMatchObject({ name: "새 이름" });
    expect(await codeOf(studioApi.lock("123"))).toBe("400 STU-011");
    await studioApi.lock("1234");
    expect((await studioApi.me()).studio?.locked).toBe(true);
    await studioApi.unlock();
    expect((await studioApi.me()).studio?.locked).toBe(false);
    await studioApi.giveBack();
    expect((await studioApi.me()).studio).toBeNull();
    expect(await codeOf(studioApi.rename("x"))).toBe("403 STU-012");
  });

  it("revoke: reason required, the owner loses the studio and gets a REVOKED notice", async () => {
    use({ studio: { name: "원래", floor: 2, slot: 1 } });
    const studios = await adminStudioApi.studios();
    const mine = studios.find((s) => s.kind === "ALLOCATED")!;
    expect(studios.filter((s) => s.kind === "PUBLIC").map((s) => s.name)).toEqual(["공개 작업실 1", "공개 작업실 2"]);
    expect(await codeOf(adminStudioApi.revoke(mine.id, ""))).toBe("400 STU-014");
    await adminStudioApi.revoke(mine.id, "규칙 위반");
    const me = await studioApi.me();
    expect(me.studio).toBeNull();
    expect(me.notices).toEqual([expect.objectContaining({ kind: "REVOKED", reason: "규칙 위반" })]);
    expect(await codeOf(adminStudioApi.revoke(mine.id, "다시"))).toBe("409 STU-013");
  });

  it("unknown ids answer 404 COM-404 like the server; a public studio cannot be revoked (STU-013)", async () => {
    use();
    expect(await codeOf(adminStudioApi.approve("no-such-application"))).toBe("404 COM-404");
    expect(await codeOf(adminStudioApi.reject("no-such-application", "사유"))).toBe("404 COM-404");
    expect(await codeOf(adminStudioApi.revoke("no-such-studio", "사유"))).toBe("404 COM-404");
    expect(await codeOf(adminStudioApi.revoke("public-1", "사유"))).toBe("409 STU-013");
    expect(await codeOf(studioApi.ackNotice("no-such-notice"))).toBe("404 COM-404");
  });

  it("admin endpoints answer 403 COM-403 to a non-admin", async () => {
    use({ isAdmin: () => false });
    expect(await codeOf(adminStudioApi.applications())).toBe("403 COM-403");
    expect(await codeOf(adminStudioApi.studios())).toBe("403 COM-403");
  });

  it("reports: 404 (moderation off) reads as null; a page when given", async () => {
    use();
    await expect(adminStudioApi.reports()).resolves.toBeNull();
    server.resetHandlers();
    use({ reports: [{ id: "r1", reporterId: "a", reporterName: "솔", targetId: "b", subject: { kind: "MEMBER", studioId: null, studioName: null, floor: null, slot: null, photoVersion: null, currentPhotoVersion: 0 }, targetName: "별", reason: "SPAM", detail: null, context: { capturedAt: "2026-11-05T00:00:00Z", floorId: null, reporterPosition: null, targetNickname: null, targetPosition: null }, createdAt: "2026-11-05T00:00:00Z" }] });
    await expect(adminStudioApi.reports()).resolves.toMatchObject({ items: [{ id: "r1" }], nextCursor: null });
  });
});

it("studio info reads public/allocated/deleted identities and reflects rename/lock/return", async () => {
  use({ studio: { name: "달빛", floor: 2, slot: 3 }, self: { userId: "self", name: null, tag: null } });
  expect(await studioApi.info("public-1")).toMatchObject({ kind: "PUBLIC", owner: null });
  expect(await studioApi.info("studio-1")).toMatchObject({ kind: "ALLOCATED", owner: { name: null, tag: null }, floorNumber: 2, slot: 3 });
  await studioApi.rename("새 이름");
  await studioApi.lock("1234");
  expect(await studioApi.info("studio-1")).toMatchObject({ name: "새 이름", locked: true });
  await studioApi.giveBack();
  expect(await codeOf(studioApi.info("studio-1"))).toBe("404 COM-404");
});

it("rename preserves the complete owner door DTO", async () => {
  use({ studio: { name: "달빛", floor: 2, slot: 1 } });
  await studioApi.setDoorPlate("SKY"); await studioApi.setDoorIntro("함께 만들어요.");
  await expect(studioApi.rename("새 이름")).resolves.toMatchObject({ name: "새 이름", plateColor: "SKY", doorIntro: "함께 만들어요.", doorPhotoVersion: 0 });
});
