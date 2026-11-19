# World rendering

`ui/engine.ts` is the Phaser renderer; `model/` owns renderer-neutral layout and lifecycle policies. The map session owns input and world subscriptions. Sprites use map coordinates and object-relative depth; prompts and name tags use their established overlay bands.

## Notification badges

`model/notification-badge.ts` exports `attachNotificationBadge(target, options)`. Supply a target with sprite bounds/depth and destroy events, a screen-sized visual, a boolean or `() => boolean` visibility source, and a Phaser tween factory. `anchor` defaults to `top-left`; `top-right`, `bottom-left`, and `bottom-right` are also supported. The badge centre overlaps that corner, scales by `1 / zoom`, and follows `target.depth + 0.1`, below text/window overlays. Optional `bounds` supplies visible-content bounds for padded textures.

Call `update(zoom, reducedMotion)` from the renderer's existing update pass. The helper owns a stationary 1.4s opacity pulse, destroys its tween when hidden or reduced motion is enabled, and restores full brightness for reduced motion. `destroy()` is idempotent and removes the target listener, tween, and visual; target destruction calls it automatically. The map/scene owner also calls it during clear/disposal. Do not add another animation loop.

The only current attachment is the unread board badge. It uses the actual `bulletin-board` image, not the interaction rectangle; `visibleSpriteBounds` trims transparent texture margins once so the badge overlaps the visible frame at every zoom. Opening 공지 still clears the existing unread store. Interaction prompts have no notification badge or reserved slot.

## Studio neon signs

`WorldState.neons` mirrors the lit signs in the current floor snapshot and sequenced `StudioNeonChanged` broadcasts. `model/studio-neon.ts` resolves allocated studio ids through slots, public studio ids through the hall's two door targets, and places signs above the actual door props. The renderer uses `makeText` / the pixel glyph loader, `color.neon` (`#ffb02e`, also `--neon`) and an orange canvas shadow. OFF has no object or backing. Signs use map dimensions so they stay in proportion to doors at every camera zoom.

`createNeonFlicker` accepts a clock and random source, stores an independent 8–20s deadline per lit studio, and returns one dim frame at each deadline. The existing scene update drives it; no extra loop or timer is created. Reduced motion restores full brightness and clears the deadline; switching it off starts a fresh interval. Clear/disposal removes signs and flicker state. `MapEngineOptions.random` and `world.now` supply the dependencies. The whole path is behind `features.studioNeon`, enabled in development/test and disabled in the production Docker build until LAUNCH.
