// @ts-check
import path from "node:path";

import js from "@eslint/js";
import { defineConfig } from "eslint/config";
import boundaries from "eslint-plugin-boundaries";
import i18next from "eslint-plugin-i18next";
import tailwindcss from "eslint-plugin-tailwindcss";
import globals from "globals";
import tseslint from "typescript-eslint";

/** Anchor paths here so lint behaves the same from any cwd (pnpm, lint-staged, editors). */
const webRoot = import.meta.dirname;
const tailwindConfig = path.join(webRoot, "tailwind.config.ts");

/** FSD slice layers: each slice is public only through its `index.ts(x)`. */
const sliceLayers = ["pages", "widgets", "features", "entities"];

/**
 * Who may import whom (FSD: `app > pages > widgets > features > entities > shared`).
 * A slice may import itself, but not another slice of the same layer.
 */
const layerRules = [
  { from: ["app"], allow: ["app", ...sliceLayers, "shared"] },
  ...sliceLayers.map((layer, i) => ({
    from: [layer],
    allow: [
      [layer, { slice: "{{ from.captured.slice }}" }],
      ...sliceLayers.slice(i + 1),
      "shared",
    ],
  })),
  { from: ["shared"], allow: ["shared"] },
];

/**
 * Test files, the MSW mocks, and the dev-only mock bootstrap (`src/app/dev-mocks.ts`, loaded only behind
 * `__LOFT_DEV_MOCKS__`, a literal `false` in every build): the only code allowed to import `msw`.
 */
const testOnlyFiles = ["src/**/*.test.{ts,tsx}", "src/shared/api/mocks/**", "src/app/dev-mocks.ts"];

const phaserRestriction = {
  names: ["phaser"],
  message: "Import phaser only inside src/widgets/world-map.",
};
const livekitRestriction = {
  names: ["livekit-client"],
  message: "Import livekit-client only inside src/entities/voice (M3 V6: one thin adapter behind the VoiceRoom port).",
};
/** The voice entity: the only slice that may import livekit-client. */
const voiceSlice = "src/entities/voice/**";
const mswRestriction = {
  names: ["msw", "@/shared/api/mocks"],
  message: "MSW is test-only: import it (and @/shared/api/mocks) only from *.test.ts(x) so it stays out of the bundle.",
};

/**
 * `no-restricted-imports` options for the given restrictions (bare name and sub-paths).
 * @param {{ names: string[], message: string }[]} restrictions
 */
function restrictedImports(restrictions) {
  return {
    paths: restrictions.flatMap(({ names, message }) => names.map((name) => ({ name, message }))),
    patterns: restrictions.map(({ names, message }) => ({ group: names.map((name) => `${name}/*`), message })),
  };
}

export default defineConfig(
  { ignores: ["dist", "coverage", "playwright-report", "test-results", "test/fixtures"] },
  js.configs.recommended,
  tseslint.configs.recommended,
  {
    languageOptions: {
      ecmaVersion: 2023,
      globals: { ...globals.browser },
    },
  },
  {
    files: ["*.{js,ts}", "test/**", "e2e/**", "scripts/**"],
    languageOptions: { globals: { ...globals.node } },
  },

  // FSD layer and slice boundaries.
  {
    files: ["src/**/*.{ts,tsx}"],
    plugins: { boundaries },
    settings: {
      "import/resolver": {
        typescript: { project: path.join(webRoot, "tsconfig.app.json"), alwaysTryTypes: true },
      },
      "boundaries/root-path": webRoot,
      "boundaries/legacy-templates": false,
      "boundaries/include": ["src/**/*"],
      // Ambient type declarations, not code anyone imports.
      "boundaries/ignore": ["src/vite-env.d.ts"],
      "boundaries/elements": [
        { type: "app", pattern: "src/app", mode: "folder" },
        ...sliceLayers.map((layer) => ({
          type: layer,
          pattern: `src/${layer}/*`,
          mode: "folder",
          capture: ["slice"],
        })),
        { type: "shared", pattern: "src/shared", mode: "folder" },
      ],
    },
    rules: {
      // Files outside the declared layers would otherwise escape every rule below.
      "boundaries/no-unknown-files": "error",
      "boundaries/no-unknown": "error",
      "boundaries/element-types": ["error", { default: "disallow", rules: layerRules }],
      "boundaries/entry-point": [
        "error",
        {
          default: "disallow",
          rules: [
            { target: sliceLayers, allow: ["index.ts", "index.tsx"] },
            { target: ["shared", "app"], allow: "**" },
          ],
        },
      ],
    },
  },

  // Env access only through `shared/config/client-env.ts`.
  // Flat config replaces (not merges) a rule's options per block: to add a restriction,
  // extend this block's array instead of declaring `no-restricted-syntax` again.
  {
    files: ["src/**/*.{ts,tsx}"],
    ignores: ["src/shared/config/**"],
    rules: {
      "no-restricted-syntax": [
        "error",
        {
          selector: "MemberExpression[object.meta.name='import'][property.name='env']",
          message: "Read env through clientEnv (src/shared/config/client-env.ts).",
        },
        {
          // import.meta["env"], import.meta[key]
          selector: "MemberExpression[object.meta.name='import'][computed=true]",
          message: "Read env through clientEnv (src/shared/config/client-env.ts).",
        },
        {
          // const { env } = import.meta
          selector: "VariableDeclarator[init.meta.name='import'] > ObjectPattern",
          message: "Read env through clientEnv (src/shared/config/client-env.ts).",
        },
      ],
    },
  },

  // Phaser lives only in the world-map widget, livekit-client only in the voice entity; MSW only in tests and
  // `shared/api/mocks` (never bundled). Same as above: extend these lists, don't redeclare `no-restricted-imports`
  // in another block (flat config replaces a rule's options, so each file must match exactly one block).
  {
    files: ["src/**/*.{ts,tsx}"],
    ignores: ["src/widgets/world-map/**", voiceSlice, ...testOnlyFiles],
    rules: {
      "no-restricted-imports": ["error", restrictedImports([phaserRestriction, livekitRestriction, mswRestriction])],
    },
  },
  {
    files: ["src/widgets/world-map/**/*.{ts,tsx}"],
    ignores: testOnlyFiles,
    rules: { "no-restricted-imports": ["error", restrictedImports([livekitRestriction, mswRestriction])] },
  },
  {
    files: [`${voiceSlice}/*.{ts,tsx}`],
    ignores: testOnlyFiles,
    rules: { "no-restricted-imports": ["error", restrictedImports([phaserRestriction, mswRestriction])] },
  },
  {
    files: testOnlyFiles,
    ignores: ["src/widgets/world-map/**", voiceSlice],
    rules: { "no-restricted-imports": ["error", restrictedImports([phaserRestriction, livekitRestriction])] },
  },
  {
    files: [`${voiceSlice}/*.test.{ts,tsx}`],
    rules: { "no-restricted-imports": ["error", restrictedImports([phaserRestriction])] },
  },

  // Design tokens only: no Tailwind arbitrary values (className and clsx/cva-style calls).
  // No literal UI strings in JSX (text, expressions, user-visible attributes): i18n keys.
  {
    files: ["src/**/*.{ts,tsx}"],
    plugins: { tailwindcss, i18next },
    settings: {
      tailwindcss: { config: tailwindConfig },
    },
    rules: {
      "tailwindcss/no-arbitrary-value": "error",
      "i18next/no-literal-string": [
        "error",
        {
          mode: "jsx-only",
          // Template literals (`{`…`}`) are strings too.
          "should-validate-template": true,
          // Non-text props. Native tags still check placeholder/alt/aria-label/value/title.
          "jsx-attributes": {
            exclude: [
              "className",
              "style",
              "type",
              "key",
              "id",
              "width",
              "height",
              "name",
              "htmlFor",
              "role",
              "rel",
              "target",
              "href",
              "src",
              "to",
              "as",
              "variant",
              "size",
              "data-.*",
              "aria-(?!label$).*",
            ],
          },
        },
      ],
    },
  },
);
