const quote = (files) => files.map((f) => JSON.stringify(f)).join(" ");

export default {
  // Only staged web files; eslint runs from apps/web so its flat config applies.
  "apps/web/**/*.{ts,tsx,js}": (files) =>
    `corepack pnpm --filter @loft/web exec eslint --max-warnings=0 --no-warn-ignored ${quote(files)}`,
  // buf lints the whole module, so file names are not passed.
  "packages/protocol/**/*.proto": () => "corepack pnpm --filter @loft/protocol lint",
};
