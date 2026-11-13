import { expect, test } from "./hermetic-fixtures";
import { FIRST_BOOT_MS } from "./support";

// Real installed Phaser renderers, comparing the production helpers to the original
// unmasked ADD images / rectangle tint over the actual map art and a probe card.
for (const renderer of ["canvas", "webgl"]) for (const map of ["probe", "hall-1f", "studio", "floor-template"]) {
  test(`${renderer} preserves base lamp/night pixels outside plates on ${map}`, async ({ page }, info) => {
    await page.setViewportSize({ width: 2300, height: 800 });
    await page.goto(`/e2e/harness/lighting.html?renderer=${renderer}&map=${map}&zoom=2`);
    // Cold boot of the harness (Phaser chunk + map art for both canvases): the one first-boot budget (support/world.ts).
    await expect.poll(() => page.evaluate(() => (window as unknown as { lightingHarness?: { ready: number } }).lightingHarness?.ready), { timeout: FIRST_BOOT_MS }).toBe(2);
    const base = await page.locator("canvas").nth(0).screenshot({ path: info.outputPath(`${renderer}-${map}-base.png`) });
    const fixed = await page.locator("canvas").nth(1).screenshot({ path: info.outputPath(`${renderer}-${map}-fixed.png`) });
    const result = await page.evaluate(async ({ a, b }) => {
      const read = async (bytes: number[]) => {
        const bitmap = await createImageBitmap(new Blob([Uint8Array.from(bytes)], { type: "image/png" }));
        const canvas = document.createElement("canvas");canvas.width=bitmap.width;canvas.height=bitmap.height;
        const ctx=canvas.getContext("2d")!;ctx.drawImage(bitmap,0,0);bitmap.close();
        return ctx.getImageData(0,0,canvas.width,canvas.height);
      };
      const before=await read(a),after=await read(b);
      const h=(window as unknown as { lightingHarness: { cutouts: {x:number;y:number;width:number;height:number}[];zoom:number } }).lightingHarness;
      let differences=0,insideDifferences=0;
      for(let y=0;y<before.height;y++)for(let x=0;x<before.width;x++) {
        const i=(y*before.width+x)*4;
        const changed=[0,1,2,3].some(c=>before.data[i+c]!==after.data[i+c]);
        const inside=h.cutouts.some(r=>x>=r.x*h.zoom&&x<(r.x+r.width)*h.zoom&&y>=r.y*h.zoom&&y<(r.y+r.height)*h.zoom);
        if(changed){if(inside)insideDifferences++;else differences++;}
      }
      const centre=(32*h.zoom*before.width+32*h.zoom)*4;
      return {differences,insideDifferences,centre:[...before.data.slice(centre,centre+4)]};
    }, { a: [...base], b: [...fixed] });
    expect(result.differences).toBe(0);
    if (map === "probe") {
      expect(result.centre).toEqual([96, 96, 128, 255]);
      expect(result.insideDifferences).toBeGreaterThan(0);
    }
  });
}
