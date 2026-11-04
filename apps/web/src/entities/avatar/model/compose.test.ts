import { describe, expect, it } from "vitest";

import { composeAvatarSheet, type SheetCanvas } from "./compose";
import { parseAvatarManifest } from "./manifest";

const raw = import.meta.glob<string>("../../../../public/assets/art/avatar/avatar-manifest.json", {
  query: "?raw",
  import: "default",
  eager: true,
});
const manifest = parseAvatarManifest(JSON.parse(Object.values(raw)[0]!));

function fakeCanvas() {
  const drawn: string[] = [];
  const canvas: SheetCanvas & { drawn: string[]; size: [number, number] } = {
    drawn,
    size: [0, 0],
    getContext: () => ({
      imageSmoothingEnabled: true,
      drawImage: (image: unknown) => drawn.push(String((image as { src: string }).src)),
    }),
  };
  return canvas;
}

describe("composeAvatarSheet", () => {
  it("draws every layer sheet onto one canvas, bottom layer first, with default fallback", async () => {
    const created: ReturnType<typeof fakeCanvas>[] = [];
    const loaded: string[] = [];
    const sheet = await composeAvatarSheet(
      manifest,
      { skin: "tone-3", hairStyle: "unknown", hairColor: "rose", outfit: "track", accessory: "cap" },
      {
        createCanvas: (w, h) => {
          const c = fakeCanvas();
          c.size = [w, h];
          created.push(c);
          return c;
        },
        loadImage: async (url) => {
          loaded.push(url);
          return { src: url } as unknown as CanvasImageSource;
        },
        baseUrl: "/assets/art/",
      },
    );

    expect(created).toHaveLength(1);
    expect(sheet).toBe(created[0]);
    expect(created[0]!.size).toEqual([160, 128]);
    expect(created[0]!.drawn).toEqual([
      "/assets/art/avatar/body/tone-3.png",
      "/assets/art/avatar/outfit/track.png",
      "/assets/art/avatar/hair/short-rose.png",
      "/assets/art/avatar/accessory/cap.png",
    ]);
    expect(new Set(loaded).size).toBe(4);
  });
});
