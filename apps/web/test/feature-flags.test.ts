import { readFileSync } from "node:fs";
import { expect, it } from "vitest";
it("the production image checks the built bundle", () => {
  expect(readFileSync(new URL("../Dockerfile", import.meta.url), "utf8")).toContain("--filter @loft/web run check:production-bundle");
});
