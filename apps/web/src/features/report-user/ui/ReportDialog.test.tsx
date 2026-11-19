// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http as mswHttp, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from "vitest";

import { createModerationMock, type ModerationMockOptions } from "@/shared/api/mocks";
import { t } from "@/shared/lib/i18n";
import { clearToasts, toastStore } from "@/shared/ui/toast";

import { ReportDialog, type ReportTarget } from "./ReportDialog";

const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => {
  cleanup();
  clearToasts();
  server.resetHandlers();
});
afterAll(() => server.close());

function setup(options: ModerationMockOptions = {}, target: ReportTarget = { userId: "sol", name: "솔" }) {
  const mock = createModerationMock({ selfUserId: "me", people: { sol: { name: "솔", tag: "1111" } }, ...options });
  server.use(...mock.handlers);
  const onClose = vi.fn();
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { mutations: { retry: false } } })}>
      <ReportDialog target={target} onClose={onClose} />
    </QueryClientProvider>,
  );
  return { mock, onClose };
}

const dialog = () => screen.getByRole("dialog", { name: t("report.title", { name: "솔" }) });
const submit = () => screen.getByRole("button", { name: t("report.submit") });
const reason = (key: "HARASSMENT" | "SEXUAL" | "SPAM" | "OTHER") => screen.getByRole("radio", { name: t(`report.reasons.${key}`) });

describe("ReportDialog", () => {
  it("offers the four reasons and an optional detail of at most 500 characters", () => {
    setup();
    expect(dialog()).toBeTruthy();
    expect(screen.getAllByRole("radio").map((r) => r.getAttribute("value"))).toEqual(["HARASSMENT", "SEXUAL", "SPAM", "OTHER"]);
    const detail = screen.getByRole("textbox", { name: t("report.detail") });
    expect(detail.getAttribute("maxlength")).toBe("500");
    expect(detail.hasAttribute("required")).toBe(false);
  });

  it("asks for a reason first", async () => {
    const { mock } = setup();
    await act(async () => fireEvent.click(submit()));
    expect(screen.getByRole("alert").textContent).toBe(t("report.needReason"));
    expect(mock.calls).toEqual([]);
  });

  it("기타 needs a detail", async () => {
    const { mock } = setup();
    fireEvent.click(reason("OTHER"));
    const detail = screen.getByRole("textbox", { name: t("report.detailRequired") });
    expect(detail.getAttribute("aria-required")).toBe("true");
    fireEvent.change(detail, { target: { value: "   " } });
    await act(async () => fireEvent.click(submit()));
    expect(screen.getByRole("alert").textContent).toBe(t("report.needDetail"));
    expect(mock.calls).toEqual([]);
  });

  it("files the report, closes and says so in a toast", async () => {
    const { mock, onClose } = setup();
    fireEvent.click(reason("SPAM"));
    fireEvent.change(screen.getByRole("textbox", { name: t("report.detail") }), { target: { value: " 광고만 해요 " } });
    expect(screen.getByText(t("report.counter", { count: 8, max: 500 }))).toBeTruthy();
    await act(async () => fireEvent.click(submit()));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(mock.reports).toEqual([{ targetUserId: "sol", reason: "SPAM", detail: "광고만 해요" }]);
    expect(toastStore.getState().toasts.map((x) => x.message)).toEqual([t("report.done")]);
  });

  it("shows 429 and a gone target inline and stays open", async () => {
    const { onClose } = setup({
      failures: { report: [{ status: 429, code: "COM-429", retryAfterSeconds: 60 }, { status: 404, code: "MOD-002" }] },
    });
    fireEvent.click(reason("HARASSMENT"));
    await act(async () => fireEvent.click(submit()));
    expect((await screen.findByRole("alert")).textContent).toBe(t("moderation.error.tooMany"));
    await act(async () => fireEvent.click(submit()));
    await waitFor(() => expect(screen.getByRole("alert").textContent).toBe(t("moderation.error.gone")));
    expect(onClose).not.toHaveBeenCalled();
  });
});

it("reports a photo through the same validated form without an owner or client version in the payload", async () => {
  const { mock, onClose } = setup({ doorPhotos: { room: { ownerId: "sol", photoVersion: 7 } } }, { kind: "DOOR_PHOTO", studioId: "room", photoVersion: 7, name: "새벽작업실", floor: 2, slot: 1 });
  expect(screen.getByRole("dialog", { name: "문 사진 신고" })).toBeTruthy();
  expect(screen.getByRole("img").getAttribute("src")).toBe("/api/studios/room/door-photo?v=7");
  const photo = screen.getByRole("img");
  Object.defineProperties(photo, { naturalWidth: { value: 20 }, naturalHeight: { value: 20 } });
  fireEvent.load(photo);
  expect(photo.style.imageRendering).toBe("pixelated");
  fireEvent.click(reason("OTHER"));
  await act(async () => fireEvent.click(submit()));
  expect(screen.getByRole("alert").textContent).toBe(t("report.needDetail"));
  expect(mock.reports).toHaveLength(0);
  fireEvent.change(screen.getByRole("textbox"), { target: { value: " 광고 사진 " } });
  await act(async () => fireEvent.click(submit()));
  await waitFor(() => expect(onClose).toHaveBeenCalled());
  expect(mock.reports).toEqual([{ subject: { kind: "DOOR_PHOTO", studioId: "room" }, reason: "OTHER", detail: "광고 사진" }]);
});
it("keeps a missing-photo error and the typed detail inside the photo dialog", async () => {
  const { onClose } = setup({}, { kind: "DOOR_PHOTO", studioId: "gone", photoVersion: 7, name: "새벽작업실" });
  fireEvent.click(reason("SPAM"));
  fireEvent.change(screen.getByRole("textbox"), { target: { value: "설명" } });
  await act(async () => fireEvent.click(submit()));
  expect((await screen.findByRole("alert")).textContent).toBe(t("report.photoGone"));
  expect((screen.getByRole("textbox") as HTMLTextAreaElement).value).toBe("설명");
  expect(onClose).not.toHaveBeenCalled();
});

it("keeps typed photo-report detail and persistently describes invalid controls when focus returns", async () => {
  const { mock } = setup({}, { kind: "DOOR_PHOTO", studioId: "room", photoVersion: 7, name: "새벽작업실" });
  const text = "문 사진에 광고가 있어요.";
  const field = screen.getByRole("textbox", { name: t("report.detail") }) as HTMLTextAreaElement;
  fireEvent.change(field, { target: { value: text } });
  await act(async () => fireEvent.click(submit()));

  const group = screen.getByRole("group", { name: t("report.reason"), description: t("report.needReason") });
  const errorId = screen.getByRole("alert").id;
  expect(errorId).not.toBe("");
  expect(group.getAttribute("aria-describedby")?.split(" ")).toContain(errorId);
  expect(group.getAttribute("aria-invalid")).toBe("true");
  expect(field.value).toBe(text);

  fireEvent.click(reason("OTHER"));
  const blankDetail = "  \n ";
  fireEvent.change(field, { target: { value: blankDetail } });
  await act(async () => fireEvent.click(submit()));
  field.focus();

  const description = `${t("report.counter", { count: blankDetail.length, max: 500 })} ${t("report.needDetail")}`;
  expect(screen.getByRole("textbox", { name: t("report.detailRequired"), description })).toBe(field);
  expect(document.activeElement).toBe(field);
  expect(field.getAttribute("aria-invalid")).toBe("true");
  expect(field.getAttribute("aria-describedby")?.split(" ")).toContain(errorId);
  expect(screen.getByRole("alert").id).toBe(errorId);
  expect(group.getAttribute("aria-invalid")).toBe("false");
  expect(field.value).toBe(blankDetail);
  expect(mock.calls).toEqual([]);
});

describe("ReportDialog message mode (M22 R26, R36)", () => {
  const message: ReportTarget = { kind: "MESSAGE", messageId: "m-1", userId: "sol", name: "솔", body: "광고\n<b>사세요</b>" };

  function setupMessage(answers: Array<{ status: number; body: unknown }>) {
    const calls: Array<{ path: string; body: unknown }> = [];
    server.use(
      mswHttp.post("/api/me/messages/:id/report", async ({ request, params }) => {
        calls.push({ path: String(params.id), body: await request.json() });
        const next = answers.shift() ?? { status: 201, body: { id: "r-1" } };
        return HttpResponse.json(next.body as object, { status: next.status });
      }),
      mswHttp.post("/api/reports", () => HttpResponse.json({ code: "COM-500" }, { status: 500 })),
    );
    const onClose = vi.fn();
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { mutations: { retry: false } } })}>
        <ReportDialog target={message} onClose={onClose} />
      </QueryClientProvider>,
    );
    return { calls, onClose };
  }

  it("quotes the reported message as plain text and files it through the message endpoint", async () => {
    const { calls, onClose } = setupMessage([]);
    const quote = screen.getByTestId("report-message-quote");
    expect(dialog().contains(quote)).toBe(true);
    expect(quote.textContent).toBe("광고\n<b>사세요</b>");
    expect(quote.querySelector("b")).toBeNull();
    fireEvent.click(reason("SPAM"));
    fireEvent.change(screen.getByRole("textbox", { name: t("report.detail") }), { target: { value: " 광고 " } });
    await act(async () => fireEvent.click(submit()));
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(calls).toEqual([{ path: "m-1", body: { reason: "SPAM", detail: "광고" } }]);
    expect(toastStore.getState().toasts.map((x) => x.message)).toEqual([t("report.done")]);
  });

  it("keeps the dialog open with the gone, detail and rate copy", async () => {
    const { onClose } = setupMessage([
      { status: 404, body: { code: "MSG-011" } },
      { status: 404, body: { code: "MOD-002" } },
      { status: 429, body: { code: "COM-429" } },
    ]);
    fireEvent.click(reason("HARASSMENT"));
    await act(async () => fireEvent.click(submit()));
    expect((await screen.findByRole("alert")).textContent).toBe(t("report.messageGone"));
    await act(async () => fireEvent.click(submit()));
    await waitFor(() => expect(screen.getByRole("alert").textContent).toBe(t("moderation.error.gone")));
    await act(async () => fireEvent.click(submit()));
    await waitFor(() => expect(screen.getByRole("alert").textContent).toBe(t("moderation.error.tooMany")));
    expect(onClose).not.toHaveBeenCalled();
  });
});
