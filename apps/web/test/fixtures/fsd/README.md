Import targets for `test/lint-boundaries.test.ts`. The boundaries rules only classify
imports that resolve to a real file, so the violating imports need these files to exist.
`src/utils/` is deliberately outside the FSD layers (target for the no-unknown cases).
