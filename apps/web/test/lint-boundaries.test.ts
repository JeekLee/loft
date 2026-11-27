import { fileURLToPath } from "node:url";

import { ESLint } from "eslint";
import { describe, expect, it } from "vitest";

const webRoot = fileURLToPath(new URL("..", import.meta.url));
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

// The first lint loads the TypeScript resolver and all ESLint plugins in-process.
describe("web lint boundaries", { timeout: 60_000 }, () => {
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

  it("forbids importing another slice of the same layer", async () => {
    const ids = await ruleIdsFor(
      "src/features/a/ui/A.tsx",
      'import { x } from "@/features/b";\nexport const A = () => x;\n',
    );
    expect(ids).toContain("boundaries/element-types");
  });

  it("forbids files outside the declared layers", async () => {
    const ids = await ruleIdsFor("src/utils/u.ts", "export const u = 1;\n");
    expect(ids).toContain("boundaries/no-unknown-files");
  });

  it("forbids importing a file outside the declared layers", async () => {
    const ids = await ruleIdsFor(
      "src/pages/home/ui/H.tsx",
      'import { u } from "@/utils/u";\nexport const n = u;\n',
    );
    expect(ids).toContain("boundaries/no-unknown");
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

  it("forbids tailwind arbitrary values in class helpers in .ts files", async () => {
    const ids = await ruleIdsFor(
      "src/shared/ui/cn.ts",
      'declare const clsx: (...c: string[]) => string;\nexport const c = clsx("w-[360px]");\n',
    );
    expect(ids).toContain("tailwindcss/no-arbitrary-value");
  });

  it.each([
    ["computed member", 'export const x: unknown = import.meta["env"];\n'],
    ["destructuring", "const { env } = import.meta;\nexport const x: unknown = env;\n"],
  ])("forbids import.meta env access by %s outside shared/config", async (_, code) => {
    const ids = await ruleIdsFor("src/pages/home/ui/R.ts", code);
    expect(ids).toContain("no-restricted-syntax");
  });

  it("forbids literal strings in JSX", async () => {
    const ids = await ruleIdsFor("src/pages/home/ui/H.tsx", "export const Hello = () => <p>안녕</p>;\n");
    expect(ids).toContain("i18next/no-literal-string");
  });

  it.each([
    ["a user-visible attribute", 'export const Hello = () => <input placeholder="안녕" />;\n'],
    ["an expression", 'export const Hello = () => <p>{"안녕"}</p>;\n'],
    ["alt", 'export const Hello = () => <img alt="안녕" src="/a.png" />;\n'],
    ["title", 'export const Hello = () => <p title="안녕" />;\n'],
    ["aria-label", 'export const Hello = () => <button aria-label="Close" />;\n'],
    ["an attribute expression", 'export const Hello = () => <p title={"안녕"} />;\n'],
    ["an attribute template literal", "export const Hello = () => <p title={`안녕`} />;\n"],
    ["a child template literal", "export const Hello = () => <p>{`안녕`}</p>;\n"],
    ["a conditional", 'declare const on: boolean;\nexport const Hello = () => <p>{on ? "켜짐" : "꺼짐"}</p>;\n'],
    ["a component text prop", 'declare const F: (p: { label: string }) => null;\nexport const Hello = () => <F label="이름" />;\n'],
  ])("forbids literal strings in JSX %s", async (_, code) => {
    const ids = await ruleIdsFor("src/pages/home/ui/H.tsx", code);
    expect(ids).toContain("i18next/no-literal-string");
  });

  it("allows non-text JSX attributes", async () => {
    const ids = await ruleIdsFor(
      "src/pages/home/ui/H.tsx",
      'declare const Button: (p: { variant: string; className: string }) => null;\n' +
        'export const Hello = () => (\n' +
        '  <div className="flex p-2" data-testid="home" role="main">\n' +
        '    <Button variant="primary" className="p-2" />\n' +
        "  </div>\n" +
        ");\n",
    );
    expect(ids).toEqual([]);
  });

  it("forbids phaser outside the world-map widget", async () => {
    const ids = await ruleIdsFor(
      "src/pages/home/ui/H.tsx",
      'import Phaser from "phaser";\nexport const g = Phaser;\n',
    );
    expect(ids).toContain("no-restricted-imports");
  });

  it.each([
    "src/pages/home/ui/H.tsx",
    "src/widgets/world-map/ui/Map.ts",
    "src/features/foo/model/x.ts",
    "src/app/x.test.ts",
  ])("forbids livekit-client outside the voice entity (%s)", async (file) => {
    const ids = await ruleIdsFor(file, 'import { Room } from "livekit-client";\nexport const r = Room;\n');
    expect(ids).toContain("no-restricted-imports");
  });

  it("allows livekit-client inside the voice entity and still forbids phaser and msw there", async () => {
    const livekit = 'import { Room } from "livekit-client";\nexport const r = Room;\n';
    expect(await ruleIdsFor("src/entities/voice/api/room.ts", livekit)).not.toContain("no-restricted-imports");
    expect(
      await ruleIdsFor("src/entities/voice/api/room.ts", 'import Phaser from "phaser";\nexport const g = Phaser;\n'),
    ).toContain("no-restricted-imports");
    expect(
      await ruleIdsFor("src/entities/voice/api/room.ts", 'import { http } from "msw";\nexport const h = http;\n'),
    ).toContain("no-restricted-imports");
    expect(
      await ruleIdsFor("src/entities/voice/model/x.test.ts", 'import { http } from "msw";\nexport const h = http;\n'),
    ).not.toContain("no-restricted-imports");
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

  it.each([
    ["src/app/x.ts", 'import { http } from "msw";\nexport const h = http;\n'],
    ["src/widgets/world-map/ui/Map.ts", 'import { setupServer } from "msw/node";\nexport const s = setupServer;\n'],
    ["src/pages/home/ui/H.tsx", 'import { mockViewers } from "@/shared/api/mocks";\nexport const m = mockViewers;\n'],
  ])("forbids msw and the mocks in app code (%s)", async (file, code) => {
    const ids = await ruleIdsFor(file, code);
    expect(ids).toContain("no-restricted-imports");
  });

  it("allows msw in test files and still forbids phaser there", async () => {
    expect(
      await ruleIdsFor("src/app/x.test.ts", 'import { http } from "msw";\nexport const h = http;\n'),
    ).not.toContain("no-restricted-imports");
    expect(
      await ruleIdsFor("src/app/x.test.ts", 'import Phaser from "phaser";\nexport const g = Phaser;\n'),
    ).toContain("no-restricted-imports");
  });

  it("passes every real source file", async () => {
    const results = await new ESLint({ cwd: webRoot }).lintFiles(["src"]);
    const errors = results.flatMap((r) =>
      r.messages.filter((m) => m.severity === 2).map((m) => `${r.filePath}: ${m.ruleId}`),
    );
    expect(results.length).toBeGreaterThan(0);
    expect(errors).toEqual([]);
  }, 120_000);
});
