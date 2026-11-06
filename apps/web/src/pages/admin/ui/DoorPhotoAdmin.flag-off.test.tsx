// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";
import { createStudioMock } from "@/shared/api/mocks";
import type { AdminReport } from "@/shared/api/studio";
import { ReportsTab } from "./ReportsTab";
import { StudiosTab } from "./StudiosTab";

vi.mock("@/shared/config/features", () => ({ features: { studioManagement: false } }));
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());
const report: AdminReport = {
  id: "report", reporterId: "reporter", reporterName: "하늘", targetId: "owner", targetName: "루나", reason: "SPAM", detail: null, createdAt: "2026-11-06T10:00:00Z",
  context: { capturedAt: "2026-11-06T10:00:00Z", targetNickname: "루나", floorId: null, reporterPosition: null, targetPosition: null },
  subject: { kind: "DOOR_PHOTO", studioId: "studio-1", studioName: "새벽작업실", floor: 2, slot: 1, photoVersion: 3, currentPhotoVersion: 7 },
};
for (const tab of ["reports", "studios"] as const) {
  it(`keeps the existing ${tab} UI when studio management is off`, async () => {
    const mock = createStudioMock({ studio: { name: "새벽작업실", floor: 2, slot: 1, doorPhotoVersion: 7 }, reports: [report] });
    server.use(...mock.handlers);
    render(<QueryClientProvider client={new QueryClient()}>{tab === "reports" ? <ReportsTab /> : <StudiosTab />}</QueryClientProvider>);
    await screen.findByText(tab === "reports" ? "하늘 → 루나" : "새벽작업실");
    expect(screen.queryByRole("img")).toBeNull();
    expect(screen.queryByText("신고 뒤 바뀜")).toBeNull();
    expect(screen.queryByText("사진 내리기")).toBeNull();
    expect(screen.queryByRole("button", { name: "내리기" })).toBeNull();
    expect(screen.queryByText("문 사진 없음")).toBeNull();
  });
}
