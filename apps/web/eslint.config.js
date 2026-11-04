// @ts-check
import { existsSync } from "node:fs";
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
    files: ["*.{js,ts}", "test/**", "e2e/**"],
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
      ],
    },
  },

  // Phaser lives only in the world-map widget.
  {
    files: ["src/**/*.{ts,tsx}"],
    ignores: ["src/widgets/world-map/**"],
    rules: {
      "no-restricted-imports": [
        "error",
        {
          paths: [{ name: "phaser", message: "Import phaser only inside src/widgets/world-map." }],
          patterns: [{ group: ["phaser/*"], message: "Import phaser only inside src/widgets/world-map." }],
        },
      ],
    },
  },

  // Design tokens only: no Tailwind arbitrary values. No literal UI strings: i18n keys.
  {
    files: ["src/**/*.tsx"],
    plugins: { tailwindcss, i18next },
    settings: {
      // Inline empty config until tailwind.config.ts exists; arbitrary-value checks need no theme.
      tailwindcss: { config: existsSync(tailwindConfig) ? tailwindConfig : {} },
    },
    rules: {
      "tailwindcss/no-arbitrary-value": "error",
      "i18next/no-literal-string": ["error", { mode: "jsx-text-only" }],
    },
  },
);
