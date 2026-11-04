import { readFile } from "node:fs/promises";

import { describe, expect, it } from "vitest";

import { generateApiTypes, schemaFile } from "../scripts/generate-api-types";

describe("generated REST types", () => {
  it("schema.d.ts matches the committed OpenAPI document (run `pnpm --filter @loft/web gen:api`)", async () => {
    expect(await readFile(schemaFile, "utf8")).toBe(await generateApiTypes());
  });
});
