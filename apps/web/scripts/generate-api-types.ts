/**
 * REST types for the web, generated from the server's OpenAPI document.
 *
 * Source: `apps/server/runnable/server/openapi/loft-api.json`, a committed copy of the dev profile's `/v3/api-docs`
 * (`cd apps/server && ./gradlew :runnable:server:openApiSpec` rewrites it; `OpenApiDevIT` fails when it is stale).
 * Output: `src/shared/api/http/schema.d.ts` (committed). `test/api-schema.test.ts` fails when it is stale.
 *
 * Run: `corepack pnpm --filter @loft/web gen:api` — no server needed.
 */
import { readFile, writeFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";

import openapiTS, { astToString } from "openapi-typescript";

export const specFile = fileURLToPath(new URL("../../server/runnable/server/openapi/loft-api.json", import.meta.url));
export const schemaFile = fileURLToPath(new URL("../src/shared/api/http/schema.d.ts", import.meta.url));

const header = `/**
 * Generated from apps/server/runnable/server/openapi/loft-api.json by \`corepack pnpm --filter @loft/web gen:api\`.
 * Do not edit. Import through \`@/shared/api/http\`.
 */

`;

/** The contents `schema.d.ts` must have for the current spec. */
export async function generateApiTypes(): Promise<string> {
  const spec: unknown = JSON.parse(await readFile(specFile, "utf8"));
  const ast = await openapiTS(spec as Parameters<typeof openapiTS>[0]);
  return header + astToString(ast);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  await writeFile(schemaFile, await generateApiTypes(), "utf8");
  console.log(`wrote ${schemaFile}`);
}
