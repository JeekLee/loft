// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { MemoryRouter } from "react-router";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";

import { createAdminNoticeMock } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";

import { AdminPage } from "./AdminPage";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
});
afterAll(() => server.close());
const notice = (id: string, pinned = false, createdAt = "2026-11-06T12:00:00Z") => ({
  id,
  title: id,
  body: "<b>안녕</b>\nhttps://example.com",
  pinned,
  createdAt,
  updatedAt: createdAt,
  author: null,
});
function setup(items = [notice("new"), notice("old", true, "2026-11-05T12:00:00Z")], loadFails = false) {
  const mock = createAdminNoticeMock({ notices: items });
  server.use(...mock.handlers);
  if (loadFails) server.use(http.get("*/api/admin/notices", () => HttpResponse.json({}, { status: 500 })));
  server.use(http.get("*/api/admin/studio-applications", () => HttpResponse.json([])));
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <AdminPage />
      </QueryClientProvider>
    </MemoryRouter>,
  );
  fireEvent.click(screen.getByRole("tab", { name: "공지" }));
  return mock;
}
const click = (name: string) => fireEvent.click(screen.getByRole("button", { name }));
const fill = (name: string, value: string) =>
  fireEvent.change(screen.getByRole("textbox", { name }), {
    target: { value },
  });
it("lists pinned first with dates and deleted author; bodies remain plain text", async () => {
  setup();
  const rows = await screen.findAllByRole("listitem");
  expect(rows[0]?.textContent).toContain("old");
  expect(rows[1]?.textContent).toContain("new");
  expect(within(rows[0]!).getByText("고정")).toBeTruthy();
  expect(screen.getAllByText("탈퇴한 사용자")).toHaveLength(2);
  expect(rows[0]?.textContent).toContain("2026");
  expect(screen.getAllByText(/<b>안녕<\/b>/)).toHaveLength(2);
  expect(document.querySelector("b")).toBeNull();
  expect(document.querySelector('a[href="https://example.com"]')).toBeNull();
});
it("creates, edits with populated fields and deletes only after confirmation", async () => {
  const mock = setup([]);
  await screen.findByText(t("admin.notices.empty"));
  click("공지 작성");
  expect(screen.getByText("0 / 60")).toBeTruthy();
  expect(screen.getByText("0 / 2000")).toBeTruthy();
  fill("제목 (필수)", " 새 공지😀 ");
  fill("본문 (필수)", " 첫 줄\n둘째 줄 ");
  click("저장하기");
  await screen.findByText("새 공지😀");
  expect(mock.items()[0]).toMatchObject({
    title: "새 공지😀",
    body: "첫 줄\n둘째 줄",
    pinned: true,
  });
  click("수정");
  expect((screen.getByRole("textbox", { name: "제목 (필수)" }) as HTMLInputElement).value).toBe("새 공지😀");
  fill("제목 (필수)", "수정한 공지");
  fireEvent.click(screen.getByRole("checkbox"));
  click("저장하기");
  await screen.findByText("수정한 공지");
  expect(mock.items()[0]?.pinned).toBe(false);
  click("삭제");
  const dialog = screen.getByRole("dialog", { name: "공지를 삭제할까요?" });
  expect(mock.items()).toHaveLength(1);
  expect(document.activeElement).toBe(within(dialog).getByRole("button", { name: "취소" }));
  fireEvent.click(within(dialog).getByRole("button", { name: "취소" }));
  expect(mock.items()).toHaveLength(1);
  click("삭제");
  click("삭제하기");
  await screen.findByText(t("admin.notices.empty"));
  expect(mock.items()).toHaveLength(0);
});
it("counts trimmed code points, accepts emoji/Korean at limits, prevents empty/over-limit writes", async () => {
  const mock = setup([]);
  await screen.findByText(t("admin.notices.empty"));
  click("공지 작성");
  click("저장하기");
  expect(document.activeElement).toBe(screen.getByRole("textbox", { name: "제목 (필수)" }));
  fill("제목 (필수)", "😀".repeat(61));
  fill("본문 (필수)", "한".repeat(2001));
  expect(screen.getByText("61 / 60")).toBeTruthy();
  expect(screen.getByText("2001 / 2000")).toBeTruthy();
  click("저장하기");
  expect(mock.items()).toHaveLength(0);
  fill("제목 (필수)", ` ${"😀".repeat(60)} `);
  fill("본문 (필수)", ` ${"한".repeat(2000)} `);
  expect(screen.getByText("60 / 60")).toBeTruthy();
  expect(screen.getByText("2000 / 2000")).toBeTruthy();
  click("저장하기");
  await waitFor(() => expect(mock.items()).toHaveLength(1));
});
it.each([
  [400, "BLT-001", "admin.notices.error.title"],
  [400, "BLT-002", "admin.notices.error.body"],
  [403, "COM-403", "studio.error.forbidden"],
  [429, "COM-429", "studio.error.failed"],
  [404, "COM-404", "admin.notices.error.missing"],
  [409, "COM-409", "admin.notices.error.stale"],
  [500, "COM-500", "studio.error.failed"],
] as const)("maps server error %s %s and preserves the draft", async (status, code, key) => {
  setup([]);
  await screen.findByText(t("admin.notices.empty"));
  server.use(http.post("*/api/admin/notices", () => HttpResponse.json({ code }, { status })));
  click("공지 작성");
  fill("제목 (필수)", "초안");
  fill("본문 (필수)", "본문");
  click("저장하기");
  await screen.findByText(t(key));
  expect((screen.getByRole("textbox", { name: "제목 (필수)" }) as HTMLInputElement).value).toBe("초안");
});
it("shows loading then failed list state", async () => {
  setup([], true);
  expect(screen.getByText(t("admin.loading"))).toBeTruthy();
  await screen.findByText(t("studio.error.failed"));
});

it("cancels a draft without writing and returns keyboard focus to create", async () => {
  const mock = setup([]);
  await screen.findByText(t("admin.notices.empty"));
  click("공지 작성");
  fill("제목 (필수)", "취소할 초안");
  click("취소");
  expect(mock.items()).toHaveLength(0);
  expect(document.activeElement).toBe(screen.getByRole("button", { name: "공지 작성" }));
});

it("keeps a failed delete confirmation open and retries without losing the list", async () => {
  const mock = setup();
  await screen.findAllByRole("listitem");
  const row = screen.getAllByRole("listitem")[0]!;
  fireEvent.click(within(row).getByRole("button", { name: "삭제" }));
  server.use(http.delete("*/api/admin/notices/:id", () => HttpResponse.json({ code: "COM-429" }, { status: 429 })));
  click("삭제하기");
  await within(screen.getByRole("dialog")).findByText(t("studio.error.failed"));
  expect(mock.items()).toHaveLength(2);
  server.resetHandlers();
  server.use(...mock.handlers);
  click("삭제하기");
  await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  expect(mock.items()).toHaveLength(1);
});


it("preserves the server order: pinned first, then createdAt descending in each group", async () => {
  setup([
    notice("normal-old", false, "2026-11-01T00:00:00Z"),
    notice("pinned-old", true, "2026-11-01T00:00:00Z"),
    notice("normal-new", false, "2026-11-06T00:00:00Z"),
    notice("pinned-new", true, "2026-11-06T00:00:00Z"),
  ]);
  const rows = await screen.findAllByRole("listitem");
  expect(rows.map((row) => within(row).getByRole("heading").textContent)).toEqual([
    "pinned-new", "pinned-old", "normal-new", "normal-old",
  ]);
});

it("has one dismiss action in notice deletion and Escape closes it", async () => {
  setup([notice("delete-me")]);
  const row = (await screen.findByText("delete-me")).closest("li")!;
  fireEvent.click(within(row).getByRole("button", { name: "삭제" }));
  expect(within(screen.getByRole("dialog")).getAllByRole("button", { name: /^(취소|닫기)$/ })).toHaveLength(1);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(screen.queryByRole("dialog")).toBeNull();
});
