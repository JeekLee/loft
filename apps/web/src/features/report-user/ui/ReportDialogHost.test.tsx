// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, expect, it } from "vitest";
import { closeReport, openReport } from "../model/report-store";
import { ReportDialogHost } from "./ReportDialogHost";

afterEach(() => { cleanup(); closeReport(); });
it("keeps the M3 member report available alongside door photo reports", () => {
  openReport({ userId: "member", name: "솔" });
  render(<QueryClientProvider client={new QueryClient()}><ReportDialogHost /></QueryClientProvider>);
  expect(screen.getByRole("dialog", { name: "솔 신고" })).toBeTruthy();
});
