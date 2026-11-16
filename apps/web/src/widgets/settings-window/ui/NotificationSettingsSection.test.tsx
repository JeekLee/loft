// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it } from "vitest";
import { createNotificationMock } from "@/shared/api/mocks";
import { NotificationSettingsSection } from "./NotificationSettingsSection";
const server = setupServer();
beforeAll(() => server.listen({ onUnhandledRequest: "error" }));
afterEach(() => { cleanup(); server.resetHandlers(); });
afterAll(() => server.close());
const mount = () => render(<QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })}><NotificationSettingsSection /></QueryClientProvider>);

it("shows the friend perform switch on by default with its help text and saves a change", async () => {
  const mock = createNotificationMock();
  server.use(...mock.handlers);
  mount();
  const toggle = await screen.findByRole("switch", { name: "친구 작업실 공연 알림" });
  await waitFor(() => expect((toggle as HTMLInputElement).disabled).toBe(false));
  expect((toggle as HTMLInputElement).checked).toBe(true);
  expect(screen.getByText("친구가 자기 작업실에서 공연을 시작하면 알려요. 같은 친구는 30분에 한 번만 알려요.")).toBeTruthy();
  fireEvent.click(toggle);
  await waitFor(() => expect(mock.preferences().friendPerform).toBe(false));
  expect((toggle as HTMLInputElement).checked).toBe(false);
});

it("optimistically flips the switch then rolls back a failed PUT with an inline error", async () => {
  let release!: () => void;
  const pending = new Promise<void>(resolve => { release = resolve; });
  server.use(http.put("*/api/me/notification-preferences", async () => { await pending; return HttpResponse.json({ code: "COM-500" }, { status: 500 }); }), ...createNotificationMock().handlers);
  mount();
  const toggle = await screen.findByRole("switch");
  await waitFor(() => expect((toggle as HTMLInputElement).disabled).toBe(false));
  fireEvent.click(toggle);
  await waitFor(() => expect((toggle as HTMLInputElement).checked).toBe(false));
  release();
  expect((await screen.findByRole("alert")).textContent).toBe("알림 설정을 바꾸지 못했어요. 다시 시도해 주세요.");
  await waitFor(() => expect((toggle as HTMLInputElement).checked).toBe(true));
});

it("a failed load says it could not load, not that a change failed, and offers a retry", async () => {
  server.use(http.get("*/api/me/notification-preferences", () => HttpResponse.json({ code: "COM-500" }, { status: 500 })));
  mount();
  expect((await screen.findByRole("alert")).textContent).toBe("알림 설정을 불러오지 못했어요.");
  expect(screen.getByRole("button", { name: "다시 시도" })).toBeTruthy();
});
