import { fileURLToPath } from "node:url";

import { ESLint } from "eslint";
import { describe, expect, it } from "vitest";

const configFile = fileURLToPath(new URL("../eslint.config.js", import.meta.url));
// The boundaries rules only see imports that resolve to real files, so the snippets are
// linted as if they lived in a small FSD tree whose import targets exist.
const fixtureRoot = fileURLToPath(new URL("./fixtures/fsd", import.meta.url));

const eslint = new ESLint({
  cwd: fixtureRoot,
  overrideConfigFile: configFile,
  overrideConfig: {
    settings: {
      "import/resolver": { typescript: { project: `${fixtureRoot}/tsconfig.json` } },
      "boundaries/root-path": fixtureRoot,
    },
  },
});

async function ruleIdsFor(relativePath: string, code: string): Promise<string[]> {
  const [result] = await eslint.lintText(code, { filePath: `${fixtureRoot}/${relativePath}` });
  if (!result) {
    throw new Error(`no lint result for ${relativePath}`);
  }
  const fatal = result.messages.filter((m) => m.fatal);
  if (fatal.length > 0) {
    throw new Error(`parse error in ${relativePath}: ${fatal.map((m) => m.message).join("; ")}`);
  }
  return result.messages.filter((m) => m.severity === 2).map((m) => m.ruleId ?? "");
}

describe("web lint boundaries", () => {
  it("forbids a lower layer importing a higher layer", async () => {
    const ids = await ruleIdsFor(
      "src/shared/x.ts",
      'import { a } from "@/features/foo";\nexport const b = a;\n',
    );
    expect(ids).toContain("boundaries/element-types");
  });

  it("forbids importing a slice past its index", async () => {
    const ids = await ruleIdsFor(
      "src/features/a/ui/A.tsx",
      'import { x } from "@/features/b/model/x";\nexport const A = () => x;\n',
    );
    expect(ids).toContain("boundaries/entry-point");
  });

  it("forbids tailwind arbitrary values", async () => {
    const ids = await ruleIdsFor(
      "src/pages/home/ui/H.tsx",
      'export const H = () => <div className="w-[360px]" />;\n',
    );
    expect(ids).toContain("tailwindcss/no-arbitrary-value");
  });

  it("forbids import.meta.env outside shared/config", async () => {
    const ids = await ruleIdsFor(
      "src/pages/home/ui/H.tsx",
      "export const x: unknown = import.meta.env.VITE_X;\n",
    );
    expect(ids).toContain("no-restricted-syntax");
  });

  it("forbids literal strings in JSX", async () => {
    const ids = await ruleIdsFor("src/pages/home/ui/H.tsx", "export const Hello = () => <p>안녕</p>;\n");
    expect(ids).toContain("i18next/no-literal-string");
  });

  it("forbids phaser outside the world-map widget", async () => {
    const ids = await ruleIdsFor(
      "src/pages/home/ui/H.tsx",
      'import Phaser from "phaser";\nexport const g = Phaser;\n',
    );
    expect(ids).toContain("no-restricted-imports");
  });

  it("allows a higher layer importing a slice through its index", async () => {
    const ids = await ruleIdsFor(
      "src/pages/home/ui/H.tsx",
      'import { x } from "@/features/b";\nimport { c } from "@/shared/config";\nexport const n = x + c;\n',
    );
    expect(ids).toEqual([]);
  });

  it("allows import.meta.env inside shared/config", async () => {
    const ids = await ruleIdsFor(
      "src/shared/config/y.ts",
      "export const x: unknown = import.meta.env.VITE_X;\n",
    );
    expect(ids).toEqual([]);
  });

  it("allows phaser inside the world-map widget", async () => {
    const ids = await ruleIdsFor(
      "src/widgets/world-map/ui/Map.ts",
      'import Phaser from "phaser";\nexport const g = Phaser;\n',
    );
    expect(ids).not.toContain("no-restricted-imports");
  });
});
