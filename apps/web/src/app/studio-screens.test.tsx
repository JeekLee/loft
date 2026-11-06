// @vitest-environment jsdom
import { QueryClient } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { createMemoryRouter, RouterProvider } from "react-router";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import {
  createIdentityMock,
  createAdminNoticeMock,
  createPlaybackMock,
  createStudioMock,
  mockErrorResponse,
  type MockViewer,
  mockViewers,
  type StudioMockOptions,
} from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { Providers } from "./providers";
import { routes } from "./router";


const server = setupServer();
const requests: string[] = [];

beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
  server.events.on("request:start", ({ request }) => {
    requests.push(`${request.method} ${new URL(request.url).pathname}`);
  });
});
beforeEach(() => {
  // jsdom has no 2d canvas; the avatar preview just draws nothing.
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
});
afterEach(() => {
  cleanup();
  server.resetHandlers();
  requests.length = 0;
  vi.restoreAllMocks();
});
afterAll(() => server.close());

function renderApp(path: string, { viewer = mockViewers.onboarded(), ...studio }: StudioMockOptions & { viewer?: MockViewer } = {}) {
  const identity = createIdentityMock({ viewer });
  const studioMock = createStudioMock({ isAdmin: () => viewer.role === "ADMIN", ...studio });
  server.use(...identity.handlers, ...studioMock.handlers, ...createAdminNoticeMock().handlers);
  const router = createMemoryRouter(routes, { initialEntries: [path] });
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <Providers queryClient={queryClient} createRealtimeClient={null}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return { router, studio: studioMock, queryClient };
}

const type = (element: HTMLElement, value: string) => fireEvent.change(element, { target: { value } });
const studioSection = () => screen.findByRole("region", { name: t("settings.studio.heading") });
const home = () => screen.findByRole("region", { name: t("world.map.region") });
const location = (floor: number, slot: number) => t("studio.location", { floor, slot });

describe("settings: 작업실", () => {
  it("without a studio shows the application form; checks name 1–20 and intro 0–200 before sending", async () => {
    renderApp("/settings?tab=studio");
    const section = await studioSection();
    const name = await within(section).findByRole("textbox", { name: t("studio.apply.name") });
    const intro = within(section).getByRole("textbox", { name: t("studio.apply.intro") });
    const submit = within(section).getByRole("button", { name: t("studio.apply.submit") });

    fireEvent.click(submit);
    expect(await within(section).findByText(t("studio.issue.name.empty"))).toBeTruthy();

    type(name, "가".repeat(21));
    expect(within(section).getByText(t("studio.issue.name.tooLong", { max: 20 }))).toBeTruthy();
    expect(within(section).getByText(t("studio.length.over", { count: 1 }))).toBeTruthy();
    fireEvent.click(submit);

    type(name, "가".repeat(20));
    expect(within(section).getByText(t("studio.length.remaining", { count: 0 }))).toBeTruthy();
    type(intro, "나".repeat(201));
    expect(within(section).getByText(t("studio.issue.intro.tooLong", { max: 200 }))).toBeTruthy();
    fireEvent.click(submit);

    await waitFor(() => expect(document.activeElement).toBe(intro));
    expect(requests).not.toContain("POST /api/studio-applications");
  });

  it.each([
    ["STU-008", 409, "studio.error.alreadyHas"],
    ["STU-009", 400, "studio.error.name"],
    ["STU-010", 400, "studio.error.intro"],
    ["COM-500", 500, "studio.error.failed"],
  ] as const)("shows the server's %s", async (code, status, key) => {
    renderApp("/settings?tab=studio");
    server.use(mockErrorResponse("post", "/api/studio-applications", status, code));
    const section = await studioSection();
    type(await within(section).findByRole("textbox", { name: t("studio.apply.name") }), "밤 작업실");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.apply.submit") }));

    expect((await within(section).findByRole("alert")).textContent).toBe(t(key));
  });

  it("applies, then shows 검토 중", async () => {
    renderApp("/settings?tab=studio");
    const section = await studioSection();
    type(await within(section).findByRole("textbox", { name: t("studio.apply.name") }), "  밤 작업실 ");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.apply.submit") }));

    expect(await within(section).findByText(t("studio.review.title"))).toBeTruthy();
    expect(within(section).getByText(t("studio.review.body", { name: "밤 작업실" }))).toBeTruthy();
    expect(within(section).queryByRole("button", { name: t("studio.apply.submit") })).toBeNull();
  });

  it("with a pending application shows 검토 중 and no form", async () => {
    renderApp("/settings?tab=studio", { application: { name: "새벽" } });
    const section = await studioSection();

    expect(await within(section).findByText(t("studio.review.body", { name: "새벽" }))).toBeTruthy();
    expect(within(section).queryByRole("textbox")).toBeNull();
  });

  it("owner: shows name and 위치, renames", async () => {
    renderApp("/settings?tab=studio", { studio: { name: "원래 이름", floor: 3, slot: 2 } });
    const section = await studioSection();

    expect(await within(section).findByText(location(3, 2))).toBeTruthy();
    expect(within(section).getByText("원래 이름")).toBeTruthy();
    expect(within(section).getByText(t("studio.owner.open"))).toBeTruthy();

    type(within(section).getByRole("textbox", { name: t("studio.owner.rename.label") }), "새 이름");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.rename.submit") }));

    expect(await within(section).findByText(t("studio.owner.rename.done", { name: "새 이름" }))).toBeTruthy();
    expect(within(section).getByText("새 이름")).toBeTruthy();
  });

  it("owner: locks with a 4–32 password, changes it, then unlocks", async () => {
    renderApp("/settings?tab=studio", { studio: { name: "방", floor: 2, slot: 1 } });
    const section = await studioSection();
    const password = await within(section).findByLabelText(t("studio.owner.lock.password"));
    expect(password.getAttribute("type")).toBe("password");

    type(password, "123");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.lock.set") }));
    expect(await within(section).findByText(t("studio.issue.password.tooShort", { min: 4 }))).toBeTruthy();
    expect(requests).not.toContain("PUT /api/me/studio/lock");

    type(password, "1234");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.lock.set") }));
    expect(await within(section).findByText(t("studio.owner.lock.lockedDone"))).toBeTruthy();
    expect(within(section).getByText(t("studio.owner.locked"))).toBeTruthy();
    // The password never stays in the field after saving.
    expect((within(section).getByLabelText(t("studio.owner.lock.newPassword")) as HTMLInputElement).value).toBe("");

    type(within(section).getByLabelText(t("studio.owner.lock.newPassword")), "56789");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.lock.change") }));
    expect(await within(section).findByText(t("studio.owner.lock.changedDone"))).toBeTruthy();

    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.lock.unlock") }));
    expect(await within(section).findByText(t("studio.owner.lock.unlockedDone"))).toBeTruthy();
    expect(within(section).getByText(t("studio.owner.open"))).toBeTruthy();
    expect(requests.filter((r) => r.endsWith("/api/me/studio/lock"))).toEqual([
      "PUT /api/me/studio/lock",
      "PUT /api/me/studio/lock",
      "DELETE /api/me/studio/lock",
    ]);
  });

  it("owner: the lock password does not stay in the mutation cache after it was saved", async () => {
    const { queryClient } = renderApp("/settings?tab=studio", { studio: { name: "방", floor: 2, slot: 1 } });
    const section = await studioSection();
    type(await within(section).findByLabelText(t("studio.owner.lock.password")), "쉿-비밀-7319");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.lock.set") }));
    expect(await within(section).findByText(t("studio.owner.lock.lockedDone"))).toBeTruthy();

    const variables = () => queryClient.getMutationCache().getAll().map((mutation) => mutation.state.variables);
    await waitFor(() => expect(variables()).not.toContain("쉿-비밀-7319"));
    expect(within(section).getByText(t("studio.owner.lock.lockedDone"))).toBeTruthy(); // the message stays
  });

  it("owner: return asks first; cancel keeps it, confirm returns it and shows the form again", async () => {
    renderApp("/settings?tab=studio", { studio: { name: "방", floor: 2, slot: 4 } });
    const section = await studioSection();
    fireEvent.click(await within(section).findByRole("button", { name: t("studio.owner.giveBack.button") }));

    let dialog = screen.getByRole("dialog", { name: t("studio.owner.giveBack.title") });
    expect(within(dialog).getByText(t("studio.owner.giveBack.body", { name: "방", location: location(2, 4) }))).toBeTruthy();
    fireEvent.click(within(dialog).getByRole("button", { name: t("common.close") }));
    expect(screen.queryByRole("dialog", { name: t("studio.owner.giveBack.title") })).toBeNull();
    expect(requests).not.toContain("POST /api/me/studio/return");

    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.giveBack.button") }));
    dialog = screen.getByRole("dialog", { name: t("studio.owner.giveBack.title") });
    fireEvent.click(within(dialog).getByRole("button", { name: t("studio.owner.giveBack.confirm") }));

    expect(await within(section).findByText(t("studio.owner.giveBack.done"))).toBeTruthy();
    expect(await within(section).findByRole("button", { name: t("studio.apply.submit") })).toBeTruthy();
    expect(screen.queryByRole("dialog", { name: t("studio.owner.giveBack.title") })).toBeNull();
  });

  it("owner: STU-012 (no studio any more) says so and refetches", async () => {
    renderApp("/settings?tab=studio", { studio: { name: "방", floor: 2, slot: 1 } });
    server.use(mockErrorResponse("put", "/api/me/studio/name", 403, "STU-012"));
    const section = await studioSection();
    type(await within(section).findByRole("textbox", { name: t("studio.owner.rename.label") }), "새 이름");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.rename.submit") }));

    expect((await within(section).findByRole("alert")).textContent).toBe(t("studio.error.notOwner"));
    await waitFor(() => expect(requests.filter((r) => r === "GET /api/me/studio").length).toBeGreaterThan(1));
  });
  it("owner: a stale-state message outlives the panel its refetch removes (the studio was revoked)", async () => {
    renderApp("/settings?tab=studio", { studio: { name: "방", floor: 2, slot: 1 } });
    const section = await studioSection();
    const rename = await within(section).findByRole("textbox", { name: t("studio.owner.rename.label") });
    server.use(
      mockErrorResponse("put", "/api/me/studio/name", 403, "STU-012"),
      http.get("*/api/me/studio", () => HttpResponse.json({ studio: null, application: null, notices: [] })),
    );
    type(rename, "새 이름");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.owner.rename.submit") }));

    // The refetch says "no studio": the owner panel goes, the form comes, and the reason stays.
    expect(await within(section).findByRole("button", { name: t("studio.apply.submit") })).toBeTruthy();
    expect(within(section).getByRole("alert").textContent).toBe(t("studio.error.notOwner"));
  });

  it("applicant: a stale-state message outlives the form its refetch removes (a studio arrived meanwhile)", async () => {
    renderApp("/settings?tab=studio");
    const section = await studioSection();
    const name = await within(section).findByRole("textbox", { name: t("studio.apply.name") });
    server.use(
      mockErrorResponse("post", "/api/studio-applications", 409, "STU-008"),
      http.get("*/api/me/studio", () =>
        HttpResponse.json({
          studio: { id: "s-1", name: "이미 받은 방", intro: "", floor: 2, slot: 3, locked: false },
          application: null,
          notices: [],
        }),
      ),
    );
    type(name, "밤 작업실");
    fireEvent.click(within(section).getByRole("button", { name: t("studio.apply.submit") }));

    expect(await within(section).findByText("이미 받은 방")).toBeTruthy();
    expect(within(section).getByRole("alert").textContent).toBe(t("studio.error.alreadyHas"));
  });
});

describe("home: studio notice cards", () => {
  const notices = [
    { id: "n1", kind: "APPROVED", studioName: "밤 작업실", reason: null, floor: 2, slot: 3, createdAt: "2026-11-05T00:00:00Z" },
    { id: "n2", kind: "REJECTED", studioName: "새벽", reason: "이름이 겹쳐요", floor: null, slot: null, createdAt: "2026-11-05T00:00:01Z" },
  ] as const;

  it("shows each unacknowledged result; 확인 acks it and the card goes away", async () => {
    const { studio } = renderApp("/", { notices: [...notices] });
    const region = await screen.findByRole("region", { name: t("studio.notice.region") });

    expect(await within(region).findByText(t("studio.notice.approved.title"))).toBeTruthy();
    expect(within(region).getByText(t("studio.notice.approved.body", { name: "밤 작업실", location: location(2, 3) }))).toBeTruthy();
    expect(within(region).getByText(t("studio.notice.rejected.title"))).toBeTruthy();
    expect(within(region).getByText(t("studio.notice.reason", { reason: "이름이 겹쳐요" }))).toBeTruthy();

    const first = within(region).getAllByRole("button", { name: t("studio.notice.ack") })[0]!;
    fireEvent.click(first);

    await waitFor(() => expect(within(region).queryByText(t("studio.notice.approved.title"))).toBeNull());
    expect(studio.calls).toEqual(["ack n1"]);
    expect(within(region).getByText(t("studio.notice.rejected.title"))).toBeTruthy();
  });

  it("shows a REVOKED notice with its reason", async () => {
    renderApp("/", {
      notices: [{ id: "n3", kind: "REVOKED", studioName: "방", reason: "규칙 위반", floor: 2, slot: 1, createdAt: "2026-11-05T00:00:00Z" }],
    });
    expect(await screen.findByText(t("studio.notice.revoked.title"))).toBeTruthy();
    expect(screen.getByText(t("studio.notice.revoked.body", { name: "방" }))).toBeTruthy();
    expect(screen.getByText(t("studio.notice.reason", { reason: "규칙 위반" }))).toBeTruthy();
  });

  it("no notices, no region", async () => {
    renderApp("/");
    await home();
    await waitFor(() => expect(requests).toContain("GET /api/me/studio"));
    expect(screen.queryByRole("region", { name: t("studio.notice.region") })).toBeNull();
  });
});

describe("/admin", () => {
  const admin = mockViewers.admin();

  it("sends a non-admin home, and home shows no admin link to them", async () => {
    const { router } = renderApp("/admin");
    await home();
    expect(router.state.location.pathname).toBe("/");
    expect(screen.queryByRole("link", { name: t("home.openAdmin") })).toBeNull();
  });

  it("home shows the admin link to an ADMIN", async () => {
    const { router } = renderApp("/settings?tab=account", { viewer: admin });
    fireEvent.click(await screen.findByRole("link", { name: t("home.openAdmin") }));
    await screen.findByRole("heading", { level: 1, name: t("admin.title") });
    expect(router.state.location.pathname).toBe("/admin");
  });

  it("approves an application: the list refreshes and says where it went", async () => {
    renderApp("/admin", { viewer: admin, pendingApplications: 2 });
    expect((await screen.findByRole("tab", { name: t("admin.tabs.applications") })).getAttribute("aria-selected")).toBe("true");
    const panel = await screen.findByRole("tabpanel");
    expect(await within(panel).findByText("작업실 1")).toBeTruthy();
    expect(within(panel).getByText(t("admin.applications.applicant", { display: "신청자1#1000" }))).toBeTruthy();

    fireEvent.click(within(panel).getByRole("button", { name: t("admin.applications.approveLabel", { name: "작업실 1" }) }));

    expect(await within(panel).findByText(t("admin.applications.approved", { name: "작업실 1", location: location(2, 1) }))).toBeTruthy();
    await waitFor(() => expect(within(panel).queryByText("작업실 1")).toBeNull());
    expect(within(panel).getByText("작업실 2")).toBeTruthy();
  });

  it("rejects only with a reason", async () => {
    renderApp("/admin", { viewer: admin, pendingApplications: 1 });
    const panel = await screen.findByRole("tabpanel");
    fireEvent.click(await within(panel).findByRole("button", { name: t("admin.applications.rejectLabel", { name: "작업실 1" }) }));

    const dialog = screen.getByRole("dialog", { name: t("admin.applications.rejectTitle", { name: "작업실 1" }) });
    fireEvent.click(within(dialog).getByRole("button", { name: t("admin.reason.submitReject") }));
    expect(await within(dialog).findByText(t("studio.issue.reason.empty"))).toBeTruthy();
    expect(requests.some((r) => r.endsWith("/reject"))).toBe(false);

    type(within(dialog).getByRole("textbox", { name: t("admin.reason.label") }), "이름이 부적절해요");
    fireEvent.click(within(dialog).getByRole("button", { name: t("admin.reason.submitReject") }));

    expect(await within(panel).findByText(t("admin.applications.rejected", { name: "작업실 1" }))).toBeTruthy();
    expect(screen.queryByRole("dialog")).toBeNull();
    expect(within(panel).getByText(t("admin.applications.empty"))).toBeTruthy();
  });

  it("STU-013 on approve (already handled) says so and refreshes the list", async () => {
    renderApp("/admin", { viewer: admin, pendingApplications: 1 });
    const panel = await screen.findByRole("tabpanel");
    const approve = await within(panel).findByRole("button", { name: t("admin.applications.approveLabel", { name: "작업실 1" }) });
    server.use(mockErrorResponse("post", "/api/admin/studio-applications/:id/approve", 409, "STU-013"));
    const before = requests.filter((r) => r === "GET /api/admin/studio-applications").length;
    fireEvent.click(approve);

    expect((await within(panel).findByRole("alert")).textContent).toBe(t("studio.error.stale"));
    await waitFor(() =>
      expect(requests.filter((r) => r === "GET /api/admin/studio-applications").length).toBeGreaterThan(before),
    );
  });

  it("revokes an allocated studio only with a reason; public studios are not listed there", async () => {
    renderApp("/admin", {
      viewer: admin,
      otherStudios: [{ name: "솔의 방", floor: 2, slot: 2, owner: { userId: "u2", name: "솔", tag: "1111" }, locked: true }],
    });
    fireEvent.click(await screen.findByRole("tab", { name: t("admin.tabs.studios") }));
    const panel = await screen.findByRole("tabpanel");
    expect(await within(panel).findByText("솔의 방")).toBeTruthy();
    expect(within(panel).getByText(location(2, 2))).toBeTruthy();
    expect(within(panel).getByText(t("admin.studios.owner", { display: "솔#1111" }))).toBeTruthy();
    expect(within(panel).getByText(t("studio.owner.locked"))).toBeTruthy();
    expect(within(panel).queryByText("공개 작업실 1")).toBeNull();

    fireEvent.click(within(panel).getByRole("button", { name: t("admin.studios.revokeLabel", { name: "솔의 방" }) }));
    const dialog = screen.getByRole("dialog", { name: t("admin.studios.revokeTitle", { name: "솔의 방" }) });
    fireEvent.click(within(dialog).getByRole("button", { name: t("admin.reason.submitRevoke") }));
    expect(await within(dialog).findByText(t("studio.issue.reason.empty"))).toBeTruthy();

    type(within(dialog).getByRole("textbox", { name: t("admin.reason.label") }), "규칙 위반");
    fireEvent.click(within(dialog).getByRole("button", { name: t("admin.reason.submitRevoke") }));

    expect(await within(panel).findByText(t("admin.studios.revoked", { name: "솔의 방" }))).toBeTruthy();
    expect(within(panel).getByText(t("admin.studios.empty"))).toBeTruthy();
  });

  it("an applicant or owner whose account was deleted (name/tag null) shows as 탈퇴한 사용자", async () => {
    const gone = { userId: "u9", name: null, tag: null };
    renderApp("/admin", { viewer: admin, otherStudios: [{ name: "빈 방", floor: 2, slot: 1, owner: gone }] });
    server.use(
      http.get("*/api/admin/studio-applications", () =>
        HttpResponse.json([{ id: "a9", applicant: gone, name: "남은 신청", intro: "", submittedAt: "2026-11-05T09:00:00Z" }]),
      ),
    );
    const applications = await screen.findByRole("tabpanel");
    expect(await within(applications).findByText("남은 신청")).toBeTruthy();
    expect(within(applications).getByText(t("admin.applications.applicant", { display: t("admin.deletedUser") }))).toBeTruthy();

    fireEvent.click(screen.getByRole("tab", { name: t("admin.tabs.studios") }));
    const studios = await screen.findByRole("tabpanel");
    expect(await within(studios).findByText("빈 방")).toBeTruthy();
    expect(within(studios).getByText(t("admin.studios.owner", { display: t("admin.deletedUser") }))).toBeTruthy();
  });

  it("public studios tab: with playback on (M5 P9) it manages public studios 1·2 (flag off: placeholder, playback-flag-off test)", async () => {
    renderApp("/admin", { viewer: admin });
    server.use(...createPlaybackMock({ isAdmin: () => true }).handlers);
    fireEvent.click(await screen.findByRole("tab", { name: t("admin.tabs.public") }));
    const panel = await screen.findByRole("tabpanel");
    expect(await within(panel).findByRole("region", { name: "공개 작업실 1" })).toBeTruthy();
    expect(within(panel).queryByText(t("admin.public.placeholder"))).toBeNull();
  });

  it("reports tab: placeholder only while the endpoint is 404 (moderation off)", async () => {
    renderApp("/admin", { viewer: admin });
    fireEvent.click(await screen.findByRole("tab", { name: t("admin.tabs.reports") }));
    const panel = await screen.findByRole("tabpanel");
    expect(await within(panel).findByText(t("admin.reports.placeholder"))).toBeTruthy();
  });

  it("reports tab: lists reports once the endpoint answers", async () => {
    renderApp("/admin", {
      viewer: admin,
      reports: [
        {
          id: "r1",
          reporterId: "a",
          reporterName: "솔#0001",
          targetId: "b",
          targetName: "별#0002",
          reason: "SPAM",
          detail: "도배해요",
          context: { capturedAt: "2026-11-05T00:00:00Z", floorId: "2", reporterPosition: null, targetNickname: "별#0002", targetPosition: null },
          createdAt: "2026-11-05T00:00:00Z",
        },
        {
          id: "r2",
          reporterId: "c",
          reporterName: null,
          targetId: "d",
          targetName: null,
          reason: "HARASSMENT",
          detail: null,
          context: { capturedAt: "2026-11-05T00:00:00Z", floorId: null, reporterPosition: null, targetNickname: "옛이름#0003", targetPosition: null },
          createdAt: "2026-11-05T00:00:00Z",
        },
      ],
    });
    fireEvent.click(await screen.findByRole("tab", { name: t("admin.tabs.reports") }));
    const panel = await screen.findByRole("tabpanel");
    expect(await within(panel).findByText(t("admin.reports.item", { reporter: "솔#0001", target: "별#0002" }))).toBeTruthy();
    expect(within(panel).getByText("도배해요")).toBeTruthy();
    expect(within(panel).getByText(t("admin.reports.reason", { reason: t("report.reasons.SPAM") }))).toBeTruthy();
    expect(within(panel).queryByText(t("admin.reports.placeholder"))).toBeNull();
    // Deleted accounts (generated type: names nullable): the target falls back to the nickname captured at report time.
    expect(
      within(panel).getByText(t("admin.reports.item", { reporter: t("admin.deletedUser"), target: `${t("admin.deletedUser")} (옛이름#0003)` })),
    ).toBeTruthy();
    expect(within(panel).getByText(t("admin.reports.reason", { reason: t("report.reasons.HARASSMENT") }))).toBeTruthy();
  });

  it("reports tab: a failed 더 보기 says so and can be tried again", async () => {
    const report = (id: string) => ({
      id,
      reporterId: "a",
      reporterName: "솔#0001",
      targetId: "b",
      targetName: `별${id}#0002`,
      reason: "SPAM" as const,
      detail: null,
      context: { capturedAt: "2026-11-05T00:00:00Z", floorId: "2", reporterPosition: null, targetNickname: null, targetPosition: null },
      createdAt: "2026-11-05T00:00:00Z",
    });
    renderApp("/admin", { viewer: admin, reports: [report("1")] });
    let failNext = true;
    server.use(
      http.get("*/api/admin/reports", ({ request }) => {
        if (new URL(request.url).searchParams.get("cursor") === null) {
          return HttpResponse.json({ items: [report("1")], nextCursor: "1" });
        }
        if (failNext) return HttpResponse.json({ code: "COM-500", message: "x", timestamp: "2026-11-05T00:00:00Z" }, { status: 500 });
        return HttpResponse.json({ items: [report("2")], nextCursor: null });
      }),
    );
    fireEvent.click(await screen.findByRole("tab", { name: t("admin.tabs.reports") }));
    const panel = await screen.findByRole("tabpanel");
    fireEvent.click(await within(panel).findByRole("button", { name: t("admin.reports.more") }));

    expect((await within(panel).findByRole("alert")).textContent).toBe(t("admin.loadFailed"));
    expect(within(panel).getByText(t("admin.reports.item", { reporter: "솔#0001", target: "별1#0002" }))).toBeTruthy();

    failNext = false;
    fireEvent.click(within(panel).getByRole("button", { name: t("admin.reports.more") }));
    expect(await within(panel).findByText(t("admin.reports.item", { reporter: "솔#0001", target: "별2#0002" }))).toBeTruthy();
    expect(within(panel).queryByRole("alert")).toBeNull();
  });

  it("only the selected tab points at the panel that exists (aria-controls)", async () => {
    renderApp("/admin", { viewer: admin });
    const tabs = await screen.findAllByRole("tab");
    const panel = screen.getByRole("tabpanel");
    for (const tab of tabs) {
      const controls = tab.getAttribute("aria-controls");
      if (tab.getAttribute("aria-selected") === "true") expect(controls).toBe(panel.id);
      else expect(controls).toBeNull();
    }
  });

  it("tabs move with the arrow keys", async () => {
    renderApp("/admin", { viewer: admin });
    const first = await screen.findByRole("tab", { name: t("admin.tabs.applications") });
    first.focus();
    fireEvent.keyDown(first, { key: "ArrowRight" });
    const second = screen.getByRole("tab", { name: t("admin.tabs.studios") });
    expect(second.getAttribute("aria-selected")).toBe("true");
    expect(document.activeElement).toBe(second);
    fireEvent.keyDown(second, { key: "ArrowLeft" });
    fireEvent.keyDown(first, { key: "ArrowLeft" });
    expect(screen.getByRole("tab", { name: t("admin.tabs.notices") }).getAttribute("aria-selected")).toBe("true");
  });
});
