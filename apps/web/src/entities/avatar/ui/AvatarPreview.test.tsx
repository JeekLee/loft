// @vitest-environment jsdom
import { act, cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { recordClientEvent } from "@/shared/lib/telemetry";
import { t } from "@/shared/lib/i18n";

import { parseAvatarManifest } from "../model/manifest";
import { AvatarPreview, PREVIEW_FRAME_MS } from "./AvatarPreview";

vi.mock("@/shared/lib/telemetry", () => ({ recordClientEvent: vi.fn() }));

const raw = import.meta.glob<string>("../../../../public/assets/art/avatar/avatar-manifest.json", {
  query: "?raw",
  import: "default",
  eager: true,
});
const manifest = parseAvatarManifest(JSON.parse(Object.values(raw)[0]!));
const LABEL = "preview";
const DOWN = "down" as const;
const withCap = { ...manifest.default, accessory: "cap" };

/** What reaches the visible canvas: the source frame of every draw. */
let blits: { sx: number; sy: number }[] = [];

beforeEach(() => {
  vi.useFakeTimers();
  blits = [];
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockImplementation(
    () =>
      ({
        imageSmoothingEnabled: true,
        clearRect: () => {},
        drawImage: (_image: unknown, sx: number, sy: number) => blits.push({ sx, sy }),
      }) as unknown as CanvasRenderingContext2D,
  );
});
afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.restoreAllMocks();
});

function setup(look: Record<string, string>, direction: "down" | "left" | "right" | "up" = "down") {
  const layers: string[][] = [];
  const compose = {
    createCanvas: () => {
      const drawn: string[] = [];
      layers.push(drawn);
      return { getContext: () => ({ imageSmoothingEnabled: true, drawImage: (i: unknown) => drawn.push(String((i as { src: string }).src)) }) };
    },
    loadImage: async (url: string) => ({ src: url }) as unknown as CanvasImageSource,
  };
  const view = render(<AvatarPreview manifest={manifest} look={look} direction={direction} label={LABEL} compose={compose} />);
  return { layers, view };
}

const settle = () => act(async () => {
  await vi.advanceTimersByTimeAsync(0);
});

describe("AvatarPreview", () => {
  it("composites the look's layers bottom first and falls back to the default per axis", async () => {
    const { layers } = setup({ skin: "tone-5", hairStyle: "gone", hairColor: "mint", outfit: "hoodie", accessory: "glasses" });
    await settle();

    expect(layers.at(-1)).toEqual([
      "/assets/art/avatar/body/tone-5.png",
      "/assets/art/avatar/outfit/hoodie.png",
      // `gone` is not a hair style: the manifest default style, in the chosen colour.
      `/assets/art/avatar/hair/${manifest.default.hairStyle}-mint.png`,
      "/assets/art/avatar/accessory/glasses.png",
    ]);
  });

  it("walks: the frame follows the manifest walk cycle in the chosen direction's row", async () => {
    setup(manifest.default, "left");
    await settle();
    const canvas = screen.getByRole("img", { name: LABEL });
    const frames: string[] = [];
    for (let i = 0; i < manifest.walkCycle.length; i++) {
      frames.push(canvas.getAttribute("data-frame") ?? "");
      await act(async () => {
        await vi.advanceTimersByTimeAsync(PREVIEW_FRAME_MS);
      });
    }

    expect(frames).toEqual(manifest.walkCycle);
    expect(canvas.getAttribute("data-direction")).toBe("left");
    const row = manifest.frame("left", "walk0").y;
    expect(blits.length).toBeGreaterThan(0);
    expect(blits.every((b) => b.sy === row)).toBe(true);
  });

  it("redraws when the look changes", async () => {
    const { layers, view } = setup(manifest.default);
    await settle();
    view.rerender(
      <AvatarPreview
        manifest={manifest}
        look={withCap}
        direction={DOWN}
        label={LABEL}
        compose={{
          createCanvas: () => {
            const drawn: string[] = [];
            layers.push(drawn);
            return { getContext: () => ({ imageSmoothingEnabled: true, drawImage: (i: unknown) => drawn.push(String((i as { src: string }).src)) }) };
          },
          loadImage: async (url: string) => ({ src: url }) as unknown as CanvasImageSource,
        }}
      />,
    );
    await settle();

    expect(layers.at(-1)?.at(-1)).toBe("/assets/art/avatar/accessory/cap.png");
  });

  it("a sheet that fails to load is recorded, says so, and can be retried", async () => {
    let failing = true;
    const loaded: string[] = [];
    const compose = {
      createCanvas: () => ({ getContext: () => ({ imageSmoothingEnabled: true, drawImage: () => {} }) }),
      loadImage: async (url: string) => {
        if (failing && url.includes("/outfit/")) throw new Error(`Could not load ${url}`);
        loaded.push(url);
        return { src: url } as unknown as CanvasImageSource;
      },
    };
    render(<AvatarPreview manifest={manifest} look={manifest.default} direction={DOWN} label={LABEL} compose={compose} />);
    await settle();

    expect(screen.queryByRole("img", { name: LABEL })).toBeNull();
    expect(screen.getByRole("alert").textContent).toContain(t("avatar.editor.previewFailed"));
    expect(recordClientEvent).toHaveBeenCalledWith(
      "avatar_preview_failed",
      expect.objectContaining({ look: expect.any(String), error: expect.stringContaining("/outfit/") }),
    );

    failing = false;
    act(() => screen.getByRole("button", { name: t("avatar.editor.retry") }).click());
    await settle();

    expect(screen.getByRole("img", { name: LABEL }).getAttribute("data-look")).not.toBe("");
    expect(screen.queryByRole("alert")).toBeNull();
    expect(loaded.some((u) => u.includes("/outfit/"))).toBe(true);
  });
});

const rowAvatarFailure = new Error("offline");
it("a compact row avatar failure leaves its row as the only button", async () => {
  render(<button type="button"><AvatarPreview compact manifest={manifest} look={manifest.default} direction={DOWN} label={LABEL} compose={{
    createCanvas: () => ({ getContext: () => ({ imageSmoothingEnabled: true, drawImage: () => {} }) }),
    loadImage: async () => { throw rowAvatarFailure; },
  }} /></button>);
  await settle();
  expect(screen.getAllByRole("button")).toHaveLength(1);
  expect(screen.queryByRole("alert")).toBeNull();
});
