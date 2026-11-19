// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { createStudioMock } from "@/shared/api/mocks";
import type { AdminReport } from "@/shared/api/studio";
import { ReportsTab } from "./ReportsTab";
import { StudiosTab } from "./StudiosTab";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());
const report: AdminReport = {
  id: "report", reporterId: "reporter", reporterName: "하늘#1234", targetId: "owner", targetName: "루나#1234", reason: "SPAM", detail: "광고 사진", createdAt: "2026-11-06T10:00:00Z",
  context: { capturedAt: "2026-11-06T10:00:00Z", targetNickname: "루나#1234", floorId: null, reporterPosition: null, targetPosition: null },
  subject: { kind: "DOOR_PHOTO", studioId: "studio-1", studioName: "새벽작업실", floor: 2, slot: 1, photoVersion: 3, currentPhotoVersion: 7, message: null },
};
function setup(tab: "reports" | "studios") {
  const mock = createStudioMock({ studio: { name: "새벽작업실", floor: 2, slot: 1, doorPhotoVersion: 7 }, reports: [structuredClone(report)] });
  server.use(...mock.handlers);
  render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>{tab === "reports" ? <ReportsTab /> : <StudiosTab />}</QueryClientProvider>);
  return mock;
}
it("shows current report photo, replacement flag, confirms and refreshes after removal", async () => {
  const mock = setup("reports");
  await screen.findByText("신고 뒤 바뀜");
  const img = screen.getByRole("img");
  expect(img.getAttribute("src")).toContain("?v=7");
  Object.defineProperties(img, { naturalWidth: { value: 20 }, naturalHeight: { value: 20 } });
  fireEvent.load(img);
  expect(img.style.imageRendering).toBe("pixelated");
  fireEvent.click(screen.getByRole("button", { name: "사진 내리기" }));
  expect(screen.getByRole("dialog").textContent).toContain("지금 보이는 사진을 내려요");
  expect(mock.calls.filter(c => c.startsWith("remove-photo"))).toEqual([]);
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "취소" }));
  expect(screen.queryByRole("dialog")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "사진 내리기" }));
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "내리기" }));
  await screen.findByText("문 사진 없음");
  await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  expect(mock.calls.filter(c => c.startsWith("remove-photo"))).toEqual(["remove-photo studio-1"]);
});
it("studio rows show photo and refresh only after the confirmed deletion", async () => {
  const mock = setup("studios");
  await screen.findByRole("img");
  fireEvent.click(screen.getByRole("button", { name: "내리기" }));
  expect(mock.calls.filter(c => c.startsWith("remove-photo"))).toHaveLength(0);
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "내리기" }));
  await screen.findByText("문 사진을 내렸어요.");
  await waitFor(() => expect(screen.queryByRole("img")).toBeNull());
  expect(mock.calls.filter(c => c.startsWith("remove-photo"))).toHaveLength(1);
});

it("keeps a failed removal inline and preserves the current photo", async () => {
  const mock = setup("reports");
  server.use(http.delete("*/api/admin/studios/:id/door-photo", () => HttpResponse.json({ code: "COM-429" }, { status: 429 })));
  fireEvent.click(await screen.findByRole("button", { name: "사진 내리기" }));
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "내리기" }));
  expect((await screen.findByRole("alert")).textContent).toContain("사진을 내리지 못했어요");
  expect(screen.getByRole("dialog")).toBeTruthy();
  expect(mock.calls.filter(c => c.startsWith("remove-photo"))).toHaveLength(0);
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "취소" }));
  expect(screen.getByRole("img").getAttribute("src")).toContain("?v=7");
});

it("ended allocation shows removed/changed history without a remove action", async () => {
  const archived = structuredClone(report);
  archived.subject!.currentPhotoVersion = 0;
  const mock = createStudioMock({ reports: [archived] });
  server.use(...mock.handlers);
  render(<QueryClientProvider client={new QueryClient()}><ReportsTab /></QueryClientProvider>);
  await screen.findByText("문 사진 없음");
  expect(screen.getByText("신고 뒤 바뀜")).toBeTruthy();
  expect(screen.queryByRole("img")).toBeNull();
  expect(screen.queryByRole("button", { name: "사진 내리기" })).toBeNull();
});
