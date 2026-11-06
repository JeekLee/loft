// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";
import { closeReport, openReport, openReportDoorPhoto, reportStore } from "../model/report-store";
import { ReportDialogHost } from "./ReportDialogHost";

vi.mock("@/shared/config/features", () => ({ features: { studioManagement: false } }));
afterEach(() => { cleanup(); closeReport(); });
it("does not open a door photo report while the rollout flag is off", () => {
  openReportDoorPhoto("room", 7);
  expect(reportStore.getState().target).toBeNull();
  openReport({ kind: "DOOR_PHOTO", studioId: "room", photoVersion: 7, name: "새벽작업실" });
  render(<QueryClientProvider client={new QueryClient()}><ReportDialogHost /></QueryClientProvider>);
  expect(screen.queryByRole("dialog")).toBeNull();
});
it("keeps the M3 member report available while studio management is off", () => {
  openReport({ userId: "member", name: "솔" });
  render(<QueryClientProvider client={new QueryClient()}><ReportDialogHost /></QueryClientProvider>);
  expect(screen.getByRole("dialog", { name: "솔 신고" })).toBeTruthy();
});
