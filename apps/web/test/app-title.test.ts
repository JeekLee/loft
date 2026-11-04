import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

import { describe, expect, it } from "vitest";

import ko from "../src/shared/lib/i18n/ko.json" with { type: "json" };

const indexHtml = readFileSync(fileURLToPath(new URL("../index.html", import.meta.url)), "utf8");

describe("product title", () => {
  it("defines the product names in ko.json", () => {
    expect(ko.app.name).toBe("JeekLee's Loft");
    expect(ko.app.shortName).toBe("Loft");
  });

  it("uses app.name as the document title", () => {
    expect(indexHtml).toContain(`<title>${ko.app.name}</title>`);
  });
});
