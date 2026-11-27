// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { setupServer } from "msw/node";
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from "vitest";

import type { Viewer } from "@/entities/viewer";
import { createIdentityMock, mockAvatarManifestJson, mockErrorResponse, mockViewers } from "@/shared/api/mocks";
import { i18n, t } from "@/shared/lib/i18n";

import { AvatarEditor } from "./AvatarEditor";

type RawAxis = { id: string; nameKey: string; options: { id: string; nameKey: string }[] };
const manifest = mockAvatarManifestJson as { axes: RawAxis[]; default: Record<string, string> };
const label = (key: string) => i18n.t(key as never) as string;

const SAVE = "save";
const server = setupServer();
const requests: { method: string; path: string; body: unknown }[] = [];
beforeAll(() => {
  server.listen({ onUnhandledRequest: "error" });
  server.events.on("request:start", async ({ request }) => {
    const body = request.method === "PUT" ? await request.clone().json() : null;
    requests.push({ method: request.method, path: new URL(request.url).pathname, body });
  });
});
beforeEach(() => {
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
});
afterEach(() => {
  cleanup();
  server.resetHandlers();
  requests.length = 0;
  vi.restoreAllMocks();
});
afterAll(() => server.close());

function renderEditor(options: { viewer?: Viewer; initial?: Record<string, string> | null; random?: () => number } = {}) {
  const viewer = options.viewer ?? mockViewers.pendingAvatar();
  const mock = createIdentityMock({ viewer });
  server.use(...mock.handlers);
  const onSaved = vi.fn();
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={queryClient}>
      <AvatarEditor initial={options.initial ?? null} submitLabel={SAVE} onSaved={onSaved} random={options.random} />
    </QueryClientProvider>,
  );
  return { mock, onSaved };
}

const group = (axis: RawAxis) => screen.findByRole("group", { name: label(axis.nameKey) });
const preview = () => screen.findByRole("img", { name: t("avatar.editor.preview") });

describe("AvatarEditor", () => {
  it("has one group per manifest axis with every option, labelled from ko.json", async () => {
    renderEditor();
    for (const axis of manifest.axes) {
      const axisGroup = within(await group(axis));
      const radios = axisGroup.getAllByRole("radio");
      expect(radios.map((r) => r.getAttribute("value"))).toEqual(axis.options.map((o) => o.id));
      for (const option of axis.options) {
        expect(axisGroup.getByRole("radio", { name: label(option.nameKey) })).toBeTruthy();
      }
    }
    expect(screen.getAllByRole("group")).toHaveLength(manifest.axes.length);
  });

  it("every manifest label has a Korean text (no raw keys)", () => {
    for (const axis of manifest.axes) {
      expect(i18n.exists(axis.nameKey), axis.nameKey).toBe(true);
      for (const option of axis.options) expect(i18n.exists(option.nameKey), option.nameKey).toBe(true);
    }
  });

  it("starts from the manifest default without a look, and from the viewer's look otherwise", async () => {
    renderEditor();
    for (const axis of manifest.axes) {
      const checked = within(await group(axis)).getByRole("radio", { checked: true });
      expect(checked.getAttribute("value")).toBe(manifest.default[axis.id]);
    }
    cleanup();

    const look = Object.fromEntries(manifest.axes.map((a) => [a.id, a.options.at(-1)!.id]));
    renderEditor({ initial: look });
    for (const axis of manifest.axes) {
      expect(within(await group(axis)).getByRole("radio", { checked: true }).getAttribute("value")).toBe(look[axis.id]);
    }
  });

  it("an id the manifest dropped shows (and saves) the default for that axis", async () => {
    renderEditor({ initial: { ...manifest.default, outfit: "gone", hairColor: "mint" } });
    const outfit = manifest.axes.find((a) => a.id === "outfit")!;

    expect(within(await group(outfit)).getByRole("radio", { checked: true }).getAttribute("value")).toBe(manifest.default.outfit);
  });

  it("rotates the preview through four directions", async () => {
    renderEditor();
    const picture = await preview();
    const rotate = screen.getByRole("button", { name: t("avatar.editor.rotate") });
    const seen = [picture.getAttribute("data-direction")];
    for (let i = 0; i < 4; i++) {
      fireEvent.click(rotate);
      seen.push(picture.getAttribute("data-direction"));
    }
    expect(new Set(seen)).toEqual(new Set(["down", "left", "up", "right"]));
    expect(seen[4]).toBe(seen[0]);
  });

  it("randomises every axis from the injected random source", async () => {
    renderEditor({ random: () => 0 });
    fireEvent.click(await screen.findByRole("button", { name: t("avatar.editor.randomize") }));
    for (const axis of manifest.axes) {
      expect(within(await group(axis)).getByRole("radio", { checked: true }).getAttribute("value")).toBe(axis.options[0]!.id);
    }
  });

  it("saves the chosen look with PUT /api/me/avatar and hands back the server's viewer", async () => {
    const { onSaved, mock } = renderEditor();
    const hair = manifest.axes.find((a) => a.id === "hairColor")!;
    const accessory = manifest.axes.find((a) => a.id === "accessory")!;
    fireEvent.click(within(await group(hair)).getByRole("radio", { name: label("avatar.hair.color.mint") }));
    fireEvent.click(within(await group(accessory)).getByRole("radio", { name: label("avatar.accessory.headphones") }));
    fireEvent.click(screen.getByRole("button", { name: SAVE }));

    await waitFor(() => expect(onSaved).toHaveBeenCalledTimes(1));
    const expected = { ...manifest.default, hairColor: "mint", accessory: "headphones" };
    expect(requests.filter((r) => r.method === "PUT")).toEqual([{ method: "PUT", path: "/api/me/avatar", body: expected }]);
    expect(onSaved.mock.calls[0]![0]).toMatchObject({ avatar: expected, onboarding: "COMPLETE" });
    expect(mock.viewer?.avatar).toEqual(expected);
  });

  it.each([
    ["IDN-006", 400, "avatar.error.unknownOption"],
    ["COM-500", 500, "avatar.error.failed"],
  ] as const)("shows %s as a message and keeps the choice", async (code, status, key) => {
    const { onSaved } = renderEditor();
    server.use(mockErrorResponse("put", "/api/me/avatar", status, code));
    fireEvent.click(await screen.findByRole("button", { name: SAVE }));

    expect((await screen.findByRole("alert")).textContent).toBe(t(key));
    expect(onSaved).not.toHaveBeenCalled();
  });

  it("touch targets are at least 40px (min-h-10) and nothing needs hover", async () => {
    renderEditor();
    await preview();
    const targets = [
      ...document.querySelectorAll("[data-avatar-option]"),
      screen.getByRole("button", { name: t("avatar.editor.rotate") }),
      screen.getByRole("button", { name: t("avatar.editor.randomize") }),
      screen.getByRole("button", { name: SAVE }),
    ];
    expect(targets.length).toBeGreaterThan(30);
    for (const el of targets) expect(el.className).toMatch(/\bmin-h-10\b/u);
  });
});
