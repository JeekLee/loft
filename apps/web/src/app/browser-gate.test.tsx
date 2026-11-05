// @vitest-environment jsdom
import { cleanup, render, screen } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, expect, it, vi } from "vitest";

import { t } from "@/shared/lib/i18n";

import { App } from "./App";

const server = setupServer();
const request = vi.fn();
beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
  server.events.on("request:start", request);
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  request.mockClear();
});
afterAll(() => server.close());

it("blocks before login, API requests, sockets and audio initialization", async () => {
  const socket = vi.fn();
  const audio = vi.fn();
  vi.stubGlobal("WebSocket", socket);
  vi.stubGlobal("AudioContext", audio);
  render(<App browserGlobals={{}} />);
  expect(screen.getByRole("heading", { name: t("browserSupport.title") })).toBeTruthy();
  expect(screen.getByText(t("browserSupport.description"))).toBeTruthy();
  expect(screen.queryByRole("link")).toBeNull();
  expect(screen.queryByRole("button")).toBeNull();
  await new Promise((resolve) => setTimeout(resolve, 0));
  expect(request).not.toHaveBeenCalled();
  expect(socket).not.toHaveBeenCalled();
  expect(audio).not.toHaveBeenCalled();
});
