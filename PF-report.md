# PF — phone queue upload-link overlap

Status: DONE. Branch: `jeeklee/m17-pf` (base `4e2e3f55`).

## Change and cause

Phone multi-select uses `.queue-bag-layout` as its scroll container and makes the songs list overflow visible. Both the flex column containing the list and the list itself could shrink below their content height; rows continued painting outside the list while the following upload link occupied their space. Phone-only `flex-shrink: 0` on layout children and the list keeps the link in normal flow after all rows, before the existing bottom selection bar. Desktop and flag-off selectors are unchanged.

The playlist owner and admin dialogs share this layout; both were checked with long bags and normal pointer clicks. Neither renders an upload link (R17). The existing 48px row labels, upload-link minimum height, and bottom-bar buttons remain intact.

## Files

- `apps/web/src/features/queue-add/ui/queue-add.css`: prevent phone flex shrinking.
- `apps/web/src/app/multi-select-add.fixture.tsx`: allow admin-mode fixture.
- `apps/web/e2e/multi-select-add.spec.ts`: three 412×915 touch-context regressions, scroll all 43 rows and click all 42 selectable checkboxes without force; compare the upload-link rectangle with every row rectangle at every scroll position; verify the upload target is at least 44px, above the bar, and the bar remains reachable.
- `PF-evidence/`: screenshots and verification logs.

## RED → GREEN

`CHOKIDAR_USEPOLLING=true LOFT_E2E_PORT=5187 LOFT_PF_EVIDENCE=$PWD/PF-evidence corepack pnpm --filter @loft/web e2e multi-select-add.spec.ts --workers=1 --grep 'every queue'`

RED: intersection assertion failed (expected true, received false) before CSS change; `red.log`, `before-queue-412.png`. An initial test setup run corrected the fixture row count from 42 to 43 before this recorded RED.

GREEN: same fixture and regression after CSS change; full `multi-select-add.spec.ts`: **11 passed** (`green.log`). Screenshots: `queue-412.png`, `queue-scrolled-412.png`, playlist/admin equivalents. Visually inspected before and after: link overlapped Long 13 before; after scrolling it sits below the final mp3 row and above the selection bar.

## Required gates

Install: `corepack pnpm install` — passed.

`heavy.sh bash -c 'corepack pnpm lint && corepack pnpm typecheck && corepack pnpm test && corepack pnpm build'` — **rc=0**, lint/typecheck/build passed, **2225 web + 67 protocol tests passed** (`root-gates.log`).

`heavy.sh bash -c 'CHOKIDAR_USEPOLLING=true LOFT_E2E_PORT=5187 corepack pnpm --filter @loft/web e2e multi-select-add queue-library phone-shell capability-phone-smoke --workers=1'` — **32 passed, rc=0** (`scoped-gates.log`), including desktop geometry and flag-off perform behavior.

Self-review: `git diff --check` passed; only phone multi-select CSS changes production behavior. Playwright-managed Vite servers stopped when each run finished. No remaining implementation work or concerns; coordinator review and launch integration remain.
