// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import type { AdminReport } from "@/shared/api/studio";
import { formatStudioTime } from "@/shared/lib/studio";
import { ReportsTab } from "./ReportsTab";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());

const messageReport = (over: Partial<AdminReport> = {}): AdminReport => ({
  id: "r-1", reporterId: "sol", reporterName: "솔라#1111", targetId: "luna", targetName: "루나#2620", reason: "HARASSMENT", detail: "계속 보내요", createdAt: "2026-11-16T10:00:00Z",
  context: { capturedAt: "2026-11-16T10:00:00Z", targetNickname: "루나#2620", floorId: null, reporterPosition: null, targetPosition: null },
  subject: {
    kind: "MESSAGE", studioId: null, studioName: null, floor: null, slot: null, photoVersion: null, currentPhotoVersion: 0,
    message: { messageId: "m-1", conversationId: "0190f5a0-0000-7000-8000-000000000002", body: "첫 줄\n<b>둘째 줄</b>", sentAt: "2026-11-16T09:50:00Z" },
  },
  ...over,
});

function setup(items: AdminReport[]) {
  server.use(http.get("*/api/admin/reports", () => HttpResponse.json({ items, nextCursor: null })));
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}><ReportsTab /></QueryClientProvider>);
}

it("shows a message report as 쪽지 신고 with the snapshot as plain text, sender, sent time and conversation", async () => {
  setup([messageReport()]);
  const row = (await screen.findByText("쪽지 신고")).closest("li")!;
  const quote = within(row).getByTestId("admin-report-message");
  expect(quote.textContent).toBe("첫 줄\n<b>둘째 줄</b>");
  expect(quote.querySelector("b")).toBeNull();
  expect(quote.className).toContain("admin-report-message");
  expect(within(row).getByText(`보낸 사람 루나#2620 · ${formatStudioTime("2026-11-16T09:50:00Z")}`)).toBeTruthy();
  expect(within(row).getByText("대화 0190f5a0-0000-7000-8000-000000000002")).toBeTruthy();
  expect(within(row).getByText("솔라#1111 → 루나#2620")).toBeTruthy();
  expect(within(row).getByText("계속 보내요")).toBeTruthy();
  expect(within(row).queryByText("사용자")).toBeNull();
});

it("a deleted sender reads 탈퇴한 사용자 and the snapshot stays", async () => {
  setup([messageReport({ targetName: null })]);
  const row = (await screen.findByText("쪽지 신고")).closest("li")!;
  expect(within(row).getByText(`보낸 사람 탈퇴한 사용자 · ${formatStudioTime("2026-11-16T09:50:00Z")}`)).toBeTruthy();
  expect(within(row).getByTestId("admin-report-message").textContent).toBe("첫 줄\n<b>둘째 줄</b>");
});
